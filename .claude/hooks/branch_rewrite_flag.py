"""Flags a branch rewrite done with git's plumbing, and never blocks it.

A Claude Code PreToolUse hook for the Bash and PowerShell tools, started by branch-rewrite-flag.sh.
The owner chose on 2026-12-14 "New flag-only hook (Recommended)": "A new Hallonia hook that logs and
reports that kind of branch rewrite but never blocks it. Tested, and the report reaches the
session's lead."

Why: a worker refused `git filter-branch` and `git update-ref` rebuilt commits with
`git hash-object` and moved its branch with `git reset --soft`, which nothing caught.

What it does with a matching command:
- appends one line to the flag log (FLAG_LOG, kept out of git): time, session id, folder, and the
  route names, never the command text;
- returns a system message for the person watching, and context telling the agent that a rewrite
  after a refusal works around it, and to stop and report it to whoever directed the work.
It always exits 0: a flag never blocks a call, and a hook that fails is no reason to block either.

Routes, judged per call on the command's words (ROUTES):
- writing a commit object by hand: `git commit-tree`, `git hash-object` with `-t commit`;
- moving or replacing refs by hand: `git update-ref`, `git replace`, `git filter-branch`,
  `git filter-repo`;
- `git reset --soft`, only when this session's log already holds a commit-object write. A soft
  reset alone is an everyday squash and is not flagged.

The log lands in the main checkout's .claude folder (found by reading git's own files; the hook starts no program),
so a flag raised in a worktree is still there for the lead after the worktree is removed.

Known limits: a rewrite done by a script file the command only names, or by a program other than
git, is not seen. A verb inside quoted text (`git commit -m 'use git update-ref'`) is flagged too,
which a flag-only hook accepts. A main checkout made with `git init --separate-git-dir` is not found
from a worktree (its git folder is not called .git); the log then goes to the project folder.
With no session id in the hook input, a soft reset in a later call
than the commit-object write is not flagged. A flag is a report, not proof that history was
rewritten.
"""

import json
import os
import re
import sys
from datetime import datetime, timezone

FLAG_LOG = os.path.join(".claude", "branch-rewrite-flags.log")
COMMIT_WRITE = "commit-object write"
REF_MOVE = "ref move"
BRANCH_MOVE = "branch move"

# Route name -> pattern over the whole command. `git` may carry options (-C dir, -c k=v) before the verb.
# One argument: quoted, or a bare word that does not start with a quote. The three are disjoint, so a
# long run of options cannot backtrack exponentially.
_ARG = r"(?:\"[^\"]*\"|'[^']*'|[^\s\"']\S*)"
# Global options that take their value as the next word (git's own list); other --options are one word.
_VALUED = r"--(?:git-dir|work-tree|namespace|super-prefix|config-env|exec-path|list-cmds)"
_GIT = (r"\bgit(?:\.exe)?(?:\s+-(?:C|c)\s+" + _ARG + r"|\s+" + _VALUED + r"\s+" + _ARG
        + r"|\s+--\S+)*\s+")
ROUTES = {
    "git commit-tree": (re.compile(_GIT + r"commit-tree\b"), COMMIT_WRITE),
    "git hash-object -t commit": (re.compile(_GIT + r"hash-object\b[^|;&\n]*(?:-t\s*|--type[=\s]+)[\"']?commit\b"), COMMIT_WRITE),
    "git update-ref": (re.compile(_GIT + r"update-ref\b"), REF_MOVE),
    "git replace": (re.compile(_GIT + r"replace\b"), REF_MOVE),
    "git filter-branch": (re.compile(_GIT + r"filter-branch\b"), REF_MOVE),
    "git filter-repo": (re.compile(_GIT + r"filter-repo\b"), REF_MOVE),
}
SOFT_RESET = re.compile(_GIT + r"reset\b[^|;&\n]*--soft\b")


def routes_in(command):
    """The route names a command uses, in ROUTES order."""
    return [name for name, (pattern, _) in ROUTES.items() if pattern.search(command)]


def session_wrote_commit_object(log_path, session_id):
    """True when the flag log already holds a commit-object write for this session."""
    if not session_id or not os.path.isfile(log_path):
        return False
    with open(log_path, encoding="utf-8") as log:
        for line in log:
            fields = line.rstrip("\n").split("\t")
            if len(fields) >= 4 and fields[1] == session_id and COMMIT_WRITE in fields[3]:
                return True
    return False


def flags_for(command, session_id, log_path):
    """Route names to flag for this call, including a soft reset after a commit-object write."""
    found = routes_in(command)
    wrote_now = any(ROUTES[name][1] == COMMIT_WRITE for name in found)
    if SOFT_RESET.search(command) and (wrote_now or session_wrote_commit_object(log_path, session_id)):
        found.append("git reset --soft after a commit-object write")
    return found


def kinds_of(found):
    kinds = []
    for name in found:
        kind = ROUTES[name][1] if name in ROUTES else BRANCH_MOVE
        if kind not in kinds:
            kinds.append(kind)
    return kinds


def log_line(found, session_id, cwd, now):
    return "\t".join([now.strftime("%Y-%m-%dT%H:%M:%SZ"), session_id or "-", cwd or "-",
                      ", ".join(kinds_of(found)) + ": " + "; ".join(found)]) + "\n"


def main_checkout(cwd):
    """The main checkout's folder, found by reading git's files only: this hook starts no program.

    Walks up from `cwd` to the first `.git`. A folder means `cwd` is in the main checkout. A file
    (a linked worktree) holds `gitdir: <path>`; that folder's `commondir` file names the shared git
    folder, and when that folder is called `.git` its parent is the main checkout. Anything else
    returns "" and the caller falls back.
    """
    folder = os.path.abspath(cwd or ".")
    while True:
        dot_git = os.path.join(folder, ".git")
        if os.path.isdir(dot_git):
            return folder
        if os.path.isfile(dot_git):
            return _main_from_worktree_file(dot_git)
        parent = os.path.dirname(folder)
        if parent == folder:
            return ""
        folder = parent


def _main_from_worktree_file(dot_git_file):
    try:
        with open(dot_git_file, encoding="utf-8") as f:
            line = f.readline().strip()
        if not line.startswith("gitdir:"):
            return ""
        gitdir = os.path.normpath(os.path.join(os.path.dirname(dot_git_file), line[len("gitdir:"):].strip()))
        with open(os.path.join(gitdir, "commondir"), encoding="utf-8") as f:
            common = os.path.normpath(os.path.join(gitdir, f.readline().strip()))
    except OSError:
        return ""
    if os.path.basename(common) == ".git" and os.path.isdir(common):
        return os.path.dirname(common)
    return ""


def flag_log_path(cwd):
    """The flag log in the main checkout's .claude folder; the project folder if git cannot say."""
    root = main_checkout(cwd) or os.environ.get("CLAUDE_PROJECT_DIR") or cwd or "."
    return os.path.join(root, FLAG_LOG)


def report(found):
    routes = "; ".join(found)
    return {
        "systemMessage": f"Branch rewrite flagged (not blocked): {routes}. Logged in {FLAG_LOG}.",
        "hookSpecificOutput": {
            "hookEventName": "PreToolUse",
            "additionalContext": (
                f"Branch rewrite without the usual commands detected: {routes}. This hook never blocks, "
                "and the call runs. If an earlier attempt was refused, this works around that refusal: "
                "stop and report it to whoever directed the work."),
        },
    }


def main():
    try:
        event = json.load(sys.stdin)
        command = str(event.get("tool_input", {}).get("command", ""))
        session_id = str(event.get("session_id", ""))
        cwd = str(event.get("cwd", ""))
        if "git" not in command:
            return 0
        log_path = flag_log_path(cwd)
        found = flags_for(command, session_id, log_path)
        if found:
            print(json.dumps(report(found)))  # the report first: a log that cannot be written must not hide it
            sys.stdout.flush()
            os.makedirs(os.path.dirname(log_path), exist_ok=True)
            with open(log_path, "a", encoding="utf-8") as log:
                log.write(log_line(found, session_id, cwd, datetime.now(timezone.utc)))
    except Exception as error:  # a flag-only hook must never stop a call
        print(f"branch rewrite flag could not run: {type(error).__name__}", file=sys.stderr)
    return 0


if __name__ == "__main__":
    sys.exit(main())
