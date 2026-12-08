"""Answers whether a commit may be deployed to the test server: "deploy" or "refuse", with one line saying why.

    python spikes/deploy_gate.py <commit> <a folder in the worktree>

Exit status 0 to deploy, 1 to refuse, 2 when the arguments are wrong. spikes/body-paper/redeploy.sh asks it.

Decision record 3 (docs/decisions/0003-server-checks-stay-out-of-ci.md): "no build is deployed for testing unless
that command said AS EXPECTED on its commit". Its amendment of 2026-12-08 has the rule enforced, not only stated.
The table, hit policy First; C is the commit to deploy:

| # | Condition                                                                 | Answer |
|---|---------------------------------------------------------------------------|--------|
| 1 | The worktree has uncommitted changes                                      | Refuse |
| 2 | C cannot be resolved, or git fails                                        | Refuse |
| 3 | The local run record holds a line for C itself: clean, full, AS EXPECTED  | Deploy |
| 4 | It holds such a line for a commit R, and every file that differs between  | Deploy |
|   | R and C is a document                                                     |        |
| 5 | verified-versions.json at C names a commit R under paper.checks.commit,   | Deploy |
|   | full_runs equal to as_expected and at least 1, and every file that        |        |
|   | differs between R and C is a document                                     |        |
| 6 | Anything else                                                             | Refuse |

- A document is a file under docs/, a file whose name ends .md, or verified-versions.json. Nothing else.
- Differs is `git diff --name-only R C`: the two trees compared, whatever the history between them. Renames are not
  followed, so a file moved into docs/ counts by its old name too.
- Full: the judge prints AS EXPECTED only when every expected check ran, so an AS EXPECTED line is a full run.
- Only the Paper spike's lines count: a NeoForge run never lets the Paper test server be deployed.
- Row 4 looks at the newest line first and stops at the first that fits. A line it cannot read is as if absent; how
  many there were is printed after the answer.
- Fail closed: an error this rule does not expect refuses, with the "anything else" line.
"""

import json
import sys
from dataclasses import dataclass

import run_record
from verified_versions import DECLARATION, field

# Rows 3 and 4: whether a run recorded by the judge on this machine counts. False leaves the committed declaration
# (row 5) as the only way to deploy. Built as True, as written; the owner has not yet decided which.
LOCAL_RECORD_COUNTS = True

PAPER_SPIKE = "spikes/body-paper"
DOCUMENT_FOLDER = "docs/"
DOCUMENT_ENDING = ".md"


@dataclass(frozen=True)
class Answer:
    deploy: bool
    line: str
    skipped: int = 0


def is_document(name):
    return name.startswith(DOCUMENT_FOLDER) or name.endswith(DOCUMENT_ENDING) or name == DECLARATION


def refuse_uncommitted(worktree):
    return Answer(False, f"refused: uncommitted changes in {worktree}; commit or discard them")


def refuse_unreadable(asked):
    return Answer(False, f"refused: cannot read commit {asked}")


def refuse_no_match(commit):
    return Answer(False, f"refused: no AS EXPECTED full run recorded for {commit} or for a commit that differs from "
                         f"it only in documents; run gradlew headlessChecks on {commit}")


def resolve(git, name):
    """The full commit a name stands for. GitFailed when it is not one."""
    return git(["rev-parse", "--verify", "--end-of-options", f"{name}^{{commit}}"]).strip()


def changed_files(git, older, newer):
    """Every file that differs between the two commits' trees, by every name it has on either side."""
    out = git(["diff", "--name-only", "--no-renames", "--no-relative", "-z", older, newer])
    return [name for name in out.split("\0") if name]


def documents_only(git, older, newer):
    """The number of files that differ, when every one is a document; None when one is not."""
    names = changed_files(git, older, newer)
    return len(names) if all(is_document(name) for name in names) else None


def counts(line):
    """A record line rows 3 and 4 may rest on: the Paper spike, a clean worktree, AS EXPECTED."""
    return line["spike"] == PAPER_SPIKE and line["clean"] is True and line["verdict"] == run_record.AS_EXPECTED


def on_this_commit(lines, commit):
    """Row 3, from the newest line for the commit itself."""
    for line in reversed(lines):
        if line["commit"] == commit and counts(line):
            return Answer(True, f"deploying {commit}: checks AS EXPECTED on this commit, {line['time']}, "
                                f"{line['summary']}")
    return None


def on_a_documents_only_commit(git, lines, commit):
    """Row 4: the newest line for another commit that differs from this one in documents only."""
    tried = set()
    for line in reversed(lines):
        tested = line["commit"]
        if tested == commit or tested in tried or not counts(line):
            continue
        tried.add(tested)
        files = documents_only(git, tested, commit)
        if files is not None:
            return Answer(True, f"deploying {commit}: checks AS EXPECTED on {tested}, which differs only in "
                                f"documents ({files} files)")
    return None


def declared_run(git, commit):
    """Row 5: the commit verified-versions.json at this commit declares, when its runs were all as expected."""
    if not git(["ls-tree", "-z", "--name-only", commit, "--", DECLARATION]):
        return None
    try:
        declared = json.loads(git(["show", f"{commit}:{DECLARATION}"]))
    except ValueError:
        return None
    tested, runs, as_expected = (field(declared, f"paper.checks.{name}") for name in ("commit", "full_runs",
                                                                                    "as_expected"))
    if not isinstance(tested, str) or not run_record.FULL_COMMIT.fullmatch(tested):
        return None
    if not all(type(number) is int for number in (runs, as_expected)) or runs != as_expected or runs < 1:
        return None
    resolve(git, tested)
    files = documents_only(git, tested, commit)
    if files is None:
        return None
    return Answer(True, f"deploying {commit}: declared verified at {tested}, which differs only in documents "
                        f"({files} files)")


def decide(asked, git, local_record_counts=LOCAL_RECORD_COUNTS):
    """The answer for the commit named `asked`. `git(args)` runs git in the worktree and returns what it wrote."""
    commit = asked
    try:
        if git(["status", "--porcelain", "--untracked-files=all"]).strip():
            return refuse_uncommitted(git(["rev-parse", "--show-toplevel"]).strip())
        commit = resolve(git, asked)
        lines, skipped = run_record.read(git) if local_record_counts else ([], 0)
        recorded = (on_this_commit(lines, commit) or on_a_documents_only_commit(git, lines, commit)
                    if local_record_counts else None)
        answer = recorded or declared_run(git, commit) or refuse_no_match(commit)
        return Answer(answer.deploy, answer.line, skipped)
    except run_record.GitFailed:
        return refuse_unreadable(asked)
    except Exception:  # Fail closed: whatever this rule did not expect refuses, never deploys.
        return refuse_no_match(commit)


def report(answer, out=print):
    """Prints the answer's one line, then the count of record lines that could not be read; returns the exit status."""
    out(answer.line)
    if answer.skipped:
        out(f"{answer.skipped} lines of the run record could not be read and were skipped")
    return 0 if answer.deploy else 1


def main(argv):
    if len(argv) != 3:
        print(__doc__.splitlines()[2], file=sys.stderr)
        return 2
    asked, folder = argv[1], argv[2]
    return report(decide(asked, lambda args: run_record.run_git(args, folder)))


if __name__ == "__main__":
    sys.exit(main(sys.argv))
