#!/usr/bin/env bash
# Puts this worktree's build into a server folder for testing, only when the checks passed on it.
# Run from Git Bash, with that server stopped:  bash redeploy.sh <the test server's folder>
# Decision record 3 (docs/decisions/0003-server-checks-stay-out-of-ci.md): "no build is deployed for testing unless
# that command said AS EXPECTED on its commit"; its amendment of 2026-12-08 has this script enforce it.
# The rule is ../deploy_gate.py: it answers for this worktree's commit, and refuses when the worktree has uncommitted
# changes. On a refusal its one line is printed and the script stops, having built and changed nothing. On a deploy
# its line names the commit and the run it relied on, and the plugin is built and installed into the folder given.
# It never stops or starts a server: those steps stay the operator's (README, "Deploying a build for testing").
set -euo pipefail
if [ "$#" -ne 1 ] || [ -z "$1" ]; then
  echo "usage: bash redeploy.sh <the test server's folder>" >&2
  exit 2
fi
SPIKE=$(cd "$(dirname "$0")" && pwd)
# Gradle reads the folder as a Windows path under Git Bash (pwd -W), and as it is elsewhere.
TARGET=$(cd "$1" 2>/dev/null && { pwd -W 2>/dev/null || pwd; }) || { echo "refused: no such folder: $1" >&2; exit 1; }
# The first Python that runs. On Windows "python3" can be a stand-in that only offers to install Python.
PYTHON=""
for candidate in python3 python; do
  if command -v "$candidate" >/dev/null 2>&1 && "$candidate" -c "" >/dev/null 2>&1; then
    PYTHON=$candidate
    break
  fi
done
if [ -z "$PYTHON" ]; then
  echo "refused: no Python to ask the deploy rule with" >&2
  exit 1
fi
# Fail closed: only an exit status of 0 together with a "deploying" line is a deploy. Anything else refuses.
STATUS=0
ANSWER=$("$PYTHON" "$SPIKE/../deploy_gate.py" HEAD "$SPIKE") || STATUS=$?
printf '%s\n' "$ANSWER"
case "$STATUS:$ANSWER" in
  "0:deploying "*) ;;
  *) exit 1 ;;
esac
cd "$SPIKE"
./gradlew jar installPlugin "-PserverDir=$TARGET"
echo "installed into $TARGET; start the server there"
