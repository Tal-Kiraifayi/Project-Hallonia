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
- returns a system message for the person watching, and context telling the agent to stop and
  quote the flag to its lead word for word.
It always exits 0: a flag never blocks a call, and a hook that fails is no reason to block either.

Routes, judged per call on the command's words (ROUTES):
- writing a commit object by hand: `git commit-tree`, `git hash-object` with `-t commit`;
- moving or replacing refs by hand: `git update-ref`, `git replace`, `git filter-branch`,
  `git filter-repo`;
- `git reset --soft`, only when this session's log already holds a commit-object write. A soft
  reset alone is an everyday squash and is not flagged.

Known limits: a rewrite done by a script file the command only names, or by a program other than
git, is not seen. A flag is a report, not proof that history was rewritten.
"""

import json
import os
import re
import sys
from datetime import datetime, timezone

FLAG_LOG = os.path.join(".claude", "branch-rewrite-flags.log")
COMMIT_WRITE = "commit-object write"

# Route name -> pattern over the whole command. `git` may carry options (-C dir, -c k=v) before the verb.
_GIT = r"\bgit(?:\s+-(?:C|c)\s+\S+|\s+--\S+)*\s+"
ROUTES = {
    "git commit-tree": (re.compile(_GIT + r"commit-tree\b"), COMMIT_WRITE),
    "git hash-object -t commit": (re.compile(_GIT + r"hash-object\b[^|;&\n]*-t\s*commit\b"), COMMIT_WRITE),
    "git update-ref": (re.compile(_GIT + r"update-ref\b"), "ref move"),
    "git replace": (re.compile(_GIT + r"replace\b"), "ref move"),
    "git filter-branch": (re.compile(_GIT + r"filter-branch\b"), "ref move"),
    "git filter-repo": (re.compile(_GIT + r"filter-repo\b"), "ref move"),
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
        kind = ROUTES[name][1] if name in ROUTES else "branch move"
        if kind not in kinds:
            kinds.append(kind)
    return kinds


def log_line(found, session_id, cwd, now):
    return "\t".join([now.strftime("%Y-%m-%dT%H:%M:%SZ"), session_id or "-", cwd or "-",
                      ", ".join(kinds_of(found)) + ": " + "; ".join(found)]) + "\n"


def report(found):
    routes = "; ".join(found)
    return {
        "systemMessage": f"Branch rewrite flagged (not blocked): {routes}. Logged in {FLAG_LOG}.",
        "hookSpecificOutput": {
            "hookEventName": "PreToolUse",
            "additionalContext": (
                f"FLAG, branch rewrite by plumbing: {routes}. This hook never blocks, and the call runs. "
                "Report this flag word for word to your lead (the session or agent that briefed you) "
                "before you go on. A rewrite after a refusal is a refusal worked around: stop and ask."),
        },
    }


def main():
    try:
        event = json.load(sys.stdin)
        command = str(event.get("tool_input", {}).get("command", ""))
        session_id = str(event.get("session_id", ""))
        cwd = str(event.get("cwd", ""))
        root = os.environ.get("CLAUDE_PROJECT_DIR") or cwd or "."
        log_path = os.path.join(root, FLAG_LOG)
        found = flags_for(command, session_id, log_path)
        if found:
            with open(log_path, "a", encoding="utf-8") as log:
                log.write(log_line(found, session_id, cwd, datetime.now(timezone.utc)))
            print(json.dumps(report(found)))
    except Exception as error:  # a flag-only hook must never stop a call
        print(f"branch rewrite flag could not run: {type(error).__name__}", file=sys.stderr)
    return 0


if __name__ == "__main__":
    sys.exit(main())
