"""Answers whether a commit may be deployed to the test server: "deploy" or "refuse", with one line saying why.

    python spikes/deploy_gate.py <commit> <a folder in the worktree>

Exit status 0 to deploy, 1 to refuse, 2 when the arguments are wrong. Asked by hand it takes any commit name;
spikes/body-paper/redeploy.sh always asks about its worktree's head.

    python spikes/deploy_gate.py verify-jar <the installed jar> <the jar that was built> <the approved commit>

Asked by redeploy.sh after the install (TD-10): "verified" only when the installed jar is byte for byte the built one
(SHA-256) and the stamp inside it is the approved commit, clean. The stamp is the version line of the jar's plugin.yml,
`version: 0.0.1+<first 7 characters of the commit>`, with "-dirty" after them when files were changed, and
`+unknown` when git gave no commit (spikes/body-paper/build.gradle.kts, buildCommit; src/main/resources/plugin.yml).
Anything else refuses, with one line saying why: a missing or unreadable file, a jar that is not a zip, a missing or
unreadable stamp, a dirty one, a different commit, different bytes, a commit that is not a full commit name.
Same exit statuses. It does not read git and does not change the table below.

Decision record 3 (docs/decisions/0003-server-checks-stay-out-of-ci.md): "no build is deployed for testing unless
that command said AS EXPECTED on its commit". Its amendment of 2026-12-08 has the rule enforced, not only stated.
The table, hit policy First; C is the commit to deploy:

| #  | Condition                                                                | Answer |
|----|--------------------------------------------------------------------------|--------|
| 1  | The worktree has uncommitted changes                                     | Refuse |
| 2  | C cannot be resolved, or git fails                                       | Refuse |
| 2a | The newest clean Paper line in the local run record for C itself FAILED  | Refuse |
| 3  | The newest clean Paper line for C itself is AS EXPECTED                  | Deploy |
| 4  | The newest clean Paper line for a commit R is AS EXPECTED, and every     | Deploy |
|    | file that differs between R and C is a document or an issue form         |        |
| 5  | verified-versions.json at C names a commit R under paper.checks.commit,  | Deploy |
|    | full_runs equal to as_expected and at least 1, every file that differs   |        |
|    | between R and C is a document or an issue form, and, while the local     |        |
|    | record counts, the newest clean Paper line for R is not FAILED           |        |
| 6  | Anything else                                                            | Refuse |

- A clean Paper line is a line of the Paper spike's runs whose build had no uncommitted change. For one commit the
  newest such line decides: a FAILED one means that commit's earlier runs do not count until a newer AS EXPECTED one.
  Lines of other spikes, and of builds with uncommitted changes, are passed over.
- A document is a file under docs/; a file whose name ends .md, unless it is under ai/ or under a folder named src;
  or verified-versions.json at the repository's root.
- An issue form is a file under .github/ISSUE_TEMPLATE/, the folder's name exactly so written. GitHub reads it;
  nothing in the build or the checks does. Nothing else, under .github/ or elsewhere, differs without a run.
- Differs is `git diff --name-only R C`: the two trees compared, whatever the history between them. Renames are not
  followed, so a file moved into docs/ counts by its old name too.
- Full: the judge prints AS EXPECTED only when every expected check ran, so an AS EXPECTED line is a full run.
- Row 4 looks at the commits in the order of their newest line, newest first, and stops at the first that fits.
- A line the rule cannot read is as if absent, and so is a line whose commit no longer exists in the clone or cannot
  be compared with C (its files missing, as in a partial clone, or any git failure on it); how many there were is
  printed after the answer. A declared commit like that means row 5 is not met. Row 2 is only for C itself, and for
  git failing before any record is looked at.
- Row 5 not met only because the newest clean Paper line for R FAILED refuses with a line that says so.
- Fail closed: an error this rule does not expect refuses, with a line naming the error's kind.
"""

import hashlib
import json
import re
import sys
import zipfile
from dataclasses import dataclass
from pathlib import Path

import run_record

# Rows 2a, 3 and 4 read the local run record; with this False only the committed declaration (row 5) can deploy.
# Not yet decided; see decision record 3's amendment.
LOCAL_RECORD_COUNTS = True

PAPER_SPIKE = "spikes/body-paper"
DECLARATION = "verified-versions.json"
DOCUMENT_FOLDER = "docs/"
DOCUMENT_ENDING = ".md"
# Where a file ending .md is not a document: under ai/, or under any folder named src.
NOT_DOCUMENTS_FOLDER = "ai"
SOURCE_FOLDER = "src"
# Where the build puts its stamp in the jar: the version line of plugin.yml, `version: 0.0.1+<stamp>`.
STAMP_ENTRY = "plugin.yml"
STAMP_LINE = re.compile(r"version:[ \t]*['\"]?[^+\s'\"]*\+([^\s'\"]+)['\"]?[ \t]*")
STAMP_COMMIT_LENGTH = 7
DIRTY_MARK = "-dirty"
VERIFY_COMMAND = "verify-jar"
# The one folder whose files are no documents and still cannot reach the build or the checks.
ISSUE_FORMS_FOLDER = ".github/ISSUE_TEMPLATE/"


@dataclass(frozen=True)
class Answer:
    deploy: bool
    line: str
    skipped: int = 0


def is_document(name):
    folders = name.split("/")[:-1]
    if name.startswith(DOCUMENT_FOLDER) or name == DECLARATION:
        return True
    return (name.endswith(DOCUMENT_ENDING) and folders[:1] != [NOT_DOCUMENTS_FOLDER]
            and SOURCE_FOLDER not in folders)


def is_issue_form(name):
    return name.startswith(ISSUE_FORMS_FOLDER)


def cannot_reach_the_build(name):
    return is_document(name) or is_issue_form(name)


def refuse_uncommitted(worktree):
    return Answer(False, f"refused: uncommitted changes in {worktree}; commit or discard them")


def refuse_unreadable(asked):
    return Answer(False, f"refused: cannot read commit {asked}")


def refuse_newest_failed(commit, line):
    return Answer(False, f"refused: the newest run recorded on {commit} FAILED ({line['time']}); "
                         f"run gradlew headlessChecks on {commit}")


def refuse_declared_failed(commit, tested, line):
    return Answer(False, f"refused: declared verified at {tested}, but the newest run recorded on {tested} FAILED "
                         f"({line['time']}); run gradlew headlessChecks on {commit}")


def refuse_no_match(commit):
    return Answer(False, f"refused: no AS EXPECTED full run recorded for {commit} or for a commit that differs from "
                         f"it only in documents or issue forms; run gradlew headlessChecks on {commit}")


def refuse_unexpected(error):
    return Answer(False, f"refused: the deploy rule could not be applied ({type(error).__name__}); "
                         f"nothing was deployed")


def field(data, path):
    """The value at a dotted path such as 'paper.checks.commit', or None when any part of it is not there."""
    for key in path.split("."):
        if not isinstance(data, dict) or key not in data:
            return None
        data = data[key]
    return data


def resolve(git, name):
    """The full commit a name stands for. GitFailed when it names no commit (a tree or a file's hash included), or
    when git fails."""
    return git(["rev-parse", "--verify", "--quiet", "--end-of-options", f"{name}^{{commit}}"]).strip()


def changed_files(git, older, newer):
    """Every file that differs between the two commits' trees, by every name it has on either side."""
    out = git(["diff", "--name-only", "--no-renames", "--no-relative", "-z", older, newer, "--"])
    return [name for name in out.split("\0") if name]


def harmless_difference(git, older, newer):
    """What differs, in words, when none of it can reach the build; None when a file can."""
    names = changed_files(git, older, newer)
    if not all(cannot_reach_the_build(name) for name in names):
        return None
    kinds = "documents and issue forms" if any(is_issue_form(name) for name in names) else "documents"
    return f"{kinds} ({len(names)} files)"


def compared_with(git, tested, commit):
    """(usable, difference) for a commit a record line or the declaration names. Not usable when the commit no longer
    exists, or git cannot compare it with this one (its files missing, as in a partial clone, or git failing on it).
    Difference is what differs, in words, when none of it can reach the build, None when a file can."""
    try:
        resolve(git, tested)
        return True, harmless_difference(git, tested, commit)
    except run_record.GitFailed:
        return False, None


def newest_per_commit(lines):
    """Each commit's newest clean Paper line, newest first: the line that decides for that commit."""
    newest = {}
    for line in reversed(lines):
        if line["spike"] == PAPER_SPIKE and line["clean"] is True and line["commit"] not in newest:
            newest[line["commit"]] = line
    return list(newest.values())


def on_this_commit(deciding, commit):
    """Rows 2a and 3: the newest clean Paper line for the commit itself, if there is one."""
    for line in deciding:
        if line["commit"] == commit:
            if line["verdict"] == run_record.AS_EXPECTED:
                return Answer(True, f"deploying {commit}: checks AS EXPECTED on this commit, {line['time']}, "
                                    f"{line['summary']}")
            return refuse_newest_failed(commit, line)
    return None


def on_a_commit_with_the_same_build(git, deciding, commit):
    """Row 4: the first other commit, newest first, whose deciding line is AS EXPECTED and that differs from this
    one in nothing that can reach the build. Also the count of commits skipped on the way because they could not be
    used."""
    unusable = 0
    for line in deciding:
        tested = line["commit"]
        if tested == commit or line["verdict"] != run_record.AS_EXPECTED:
            continue
        usable, difference = compared_with(git, tested, commit)
        if not usable:
            unusable += 1
            continue
        if difference is not None:
            return Answer(True, f"deploying {commit}: checks AS EXPECTED on {tested}, which differs only in "
                                f"{difference}"), unusable
    return None, unusable


def declared_run(git, commit, deciding):
    """Row 5: the commit verified-versions.json at this commit declares, when its runs were all as expected.
    `deciding` is each commit's newest clean Paper line while the local record counts, None when it does not."""
    # --full-tree: the path is from the repository's root, whatever folder git is asked from (the redeploy script
    # asks from the spike's folder). `git show <commit>:<path>` below is from the root already.
    if not git(["ls-tree", "-z", "--name-only", "--full-tree", commit, "--", DECLARATION]):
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
    usable, difference = compared_with(git, tested, commit)
    if not usable or difference is None:
        return None
    failed = [line for line in deciding or ()
              if line["commit"] == tested and line["verdict"] != run_record.AS_EXPECTED]
    if failed:
        return refuse_declared_failed(commit, tested, failed[0])
    return Answer(True, f"deploying {commit}: declared verified at {tested}, which differs only in "
                        f"{difference}")


def decide(asked, git, local_record_counts=LOCAL_RECORD_COUNTS):
    """The answer for the commit named `asked`. `git(args)` runs git in the worktree and returns what it wrote."""
    try:
        if git(["status", "--porcelain", "--untracked-files=all"]).strip():
            return refuse_uncommitted(git(["rev-parse", "--show-toplevel"]).strip())
        commit = resolve(git, asked)
        recorded, skipped, deciding = None, 0, None
        if local_record_counts:
            lines, skipped = run_record.read(git)
            deciding = newest_per_commit(lines)
            recorded = on_this_commit(deciding, commit)
            if recorded is None:
                recorded, unusable = on_a_commit_with_the_same_build(git, deciding, commit)
                skipped += unusable
        answer = recorded or declared_run(git, commit, deciding) or refuse_no_match(commit)
        return Answer(answer.deploy, answer.line, skipped)
    except run_record.GitFailed:
        return refuse_unreadable(asked)
    except Exception as error:  # Fail closed: whatever this rule did not expect refuses, never deploys.
        return refuse_unexpected(error)


PINNED_HASH = re.compile(r"sha256:([0-9a-f]{64})")


def refuse_jar(why):
    return Answer(False, f"refused: the installed jar is not verified: {why}; do not start the server with it")


def sha256_of(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def stamp_in(jar):
    """The stamp in the jar's plugin.yml, or None when the jar has none. BadZipFile when it is not a zip."""
    with zipfile.ZipFile(jar) as archive:
        try:
            # utf-8-sig: a byte order mark is dropped; splitlines: LF, CRLF and CR endings read the same.
            text = archive.read(STAMP_ENTRY).decode("utf-8-sig")
        except KeyError:
            return None
    for line in text.splitlines():
        found = STAMP_LINE.fullmatch(line)
        if found:
            return found.group(1)
    return None


def check_installed_jar(installed, built, commit):
    """Whether the installed jar is the built one and carries the approved commit's clean stamp. Fail closed."""
    try:
        if not run_record.FULL_COMMIT.fullmatch(commit):
            return refuse_jar("the approved commit is not a full commit name")
        installed = Path(installed)
        # The built jar is a path, or the hash pinned when it was built ("sha256:" and 64 hex digits): a path can
        # change after the checks answered, a pinned hash cannot.
        pinned = PINNED_HASH.fullmatch(str(built))
        labelled = [("installed", installed)] + ([] if pinned else [("built", Path(built))])
        for label, path in labelled:
            if not path.is_file():
                return refuse_jar(f"the {label} jar is missing")
        if sha256_of(installed) != (pinned.group(1) if pinned else sha256_of(Path(built))):
            return refuse_jar("it differs from the jar that was built (SHA-256)")
        try:
            stamp = stamp_in(installed)
        except zipfile.BadZipFile:
            return refuse_jar("it is not a readable jar")
        if stamp is None:
            return refuse_jar(f"it has no stamp ({STAMP_ENTRY} version)")
        if stamp.endswith(DIRTY_MARK):
            return refuse_jar(f"its stamp {stamp} says the build had uncommitted changes")
        if stamp != commit[:STAMP_COMMIT_LENGTH]:
            return refuse_jar(f"its stamp {stamp} is not the approved commit {commit[:STAMP_COMMIT_LENGTH]}")
        return Answer(True, f"verified: the installed jar is the built one and is stamped {stamp}, "
                            f"the approved commit {commit}")
    except Exception as error:  # Fail closed, naming only the kind of error.
        return refuse_jar(f"it could not be read ({type(error).__name__})")


def report(answer, out=print):
    """Prints the answer's one line, then the count of record lines that could not be read; returns the exit status."""
    out(answer.line)
    if answer.skipped:
        out(f"{answer.skipped} lines of the run record could not be read and were skipped")
    return 0 if answer.deploy else 1


def main(argv):
    if len(argv) == 5 and argv[1] == VERIFY_COMMAND:
        return report(check_installed_jar(*argv[2:]))
    if len(argv) != 3:
        print(__doc__.splitlines()[2], file=sys.stderr)
        return 2
    asked, folder = argv[1], argv[2]
    return report(decide(asked, lambda args: run_record.run_git(args, folder)))


if __name__ == "__main__":
    sys.exit(main(sys.argv))
