#!/bin/sh
# Starts branch_rewrite_flag.py, which sits beside this file, with the first Python that actually
# runs, passing the hook input through on standard input. Run as: sh <path to this file>
#
# This hook only flags: it never blocks a call. If no Python runs or the flag script is missing,
# it says so on standard error and exits 0, so the call goes on.

case $0 in
  */*) here=${0%/*} ;;
  *\\*) here=${0%\\*} ;;
  *) here=. ;;
esac
flag="$here/branch_rewrite_flag.py"

if [ ! -f "$flag" ]; then
  echo "branch rewrite flag is missing beside its launcher; nothing was checked." >&2
  exit 0
fi

for interpreter in python3 python; do
  if "$interpreter" -c "" </dev/null >/dev/null 2>&1; then
    "$interpreter" "$flag"
    exit 0
  fi
done

echo "no Python runs here, so the branch rewrite flag checked nothing." >&2
exit 0
