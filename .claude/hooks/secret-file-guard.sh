#!/bin/sh
# Starts secret_file_guard.py, which sits beside this file, with the first Python that actually runs,
# passing the hook input through on standard input. Run as: sh <path to this file>
#
# A guard that cannot run must not let the command through: if no Python runs or the guard is
# missing, this refuses with exit code 2 (Claude Code blocks a PreToolUse call on exit code 2).
# Python is probed by running it, not by finding it: on Windows `python3` can be a Store alias
# that is on PATH but does not run. Only shell built-ins are used before exec, so this works
# with any PATH.

case $0 in
  */*) here=${0%/*} ;;
  *\\*) here=${0%\\*} ;;
  *) here=. ;;
esac
guard="$here/secret_file_guard.py"

if [ ! -f "$guard" ]; then
  echo "Refused: the secret file guard is missing beside its launcher, so no shell command is allowed." >&2
  exit 2
fi

for interpreter in python3 python; do
  if "$interpreter" -c "" </dev/null >/dev/null 2>&1; then
    # Not exec: a guard that dies on import, or any exit other than 0 or 2, must still refuse.
    "$interpreter" "$guard"
    status=$?
    if [ "$status" -eq 0 ] || [ "$status" -eq 2 ]; then
      exit "$status"
    fi
    echo "Refused: the secret file guard failed (exit $status), so no shell command is allowed." >&2
    exit 2
  fi
done

echo "Refused: no Python runs here, so the secret file guard cannot check this command." >&2
exit 2
