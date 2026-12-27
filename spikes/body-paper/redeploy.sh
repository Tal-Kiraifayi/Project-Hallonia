#!/usr/bin/env bash
# Puts this worktree's build into a server folder for testing, only when the checks passed on it.
# Run from Git Bash, with that server stopped:  bash redeploy.sh <the test server's folder>
# Decision record 3 (docs/decisions/0003-server-checks-stay-out-of-ci.md): "no build is deployed for testing unless
# that command said AS EXPECTED on its commit"; its amendment of 2026-12-08 has this script enforce it.
# The rule is ../deploy_gate.py, asked about this worktree's head; it refuses when the worktree has uncommitted
# changes. In order:
#   1. ask the rule; on a refusal print its line and stop, having built and changed nothing;
#   2. build the jar and pin its SHA-256: those are the tested bytes, whatever happens to the build folder later;
#   3. ask the rule again;
#   4. only if the second answer is a deploy for the same commit as the first, copy the built jar under a temporary
#      name in the plugins folder (TD-10: not through Gradle's installPlugin, which can rebuild the jar after the
#      rule was asked), check that copy against the pinned hash and `deploy_gate.py verify-jar` (hash, and a stamp that
#      is the commit of the first answer, clean), and only then rename it over the installed jar;
#   5. check the installed jar against the pinned hash again, the same way.
# Before the rename the jar already installed is kept aside (absent, or a copy). If the copy, a check or the rename
# fails, or the script is interrupted (INT, TERM) after the rename and before the last check, that state is put back
# and the script stops; the installed jar is only ever replaced by a rename of a checked file, so an interruption
# during the copy leaves it untouched. A kill that cannot be trapped (KILL) is the one case not covered.
# The folder needs no check server's mark: the copy is not guarded, and the test server is never marked
# (check_server.py, which guards only the run of the checks).
# Each answer's line names the commit and the run it relied on. It never stops or starts a server: those steps stay
# the operator's (README, "Deploying a build for testing").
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

# Asks the rule and prints its answer. Fail closed: only an exit status of 0 together with a "deploying" first line is
# a deploy. On a deploy, sets DEPLOYED to the commit the line names; on anything else, the script stops.
ask_the_rule() {
  local status=0 answer first
  answer=$("$PYTHON" "$SPIKE/../deploy_gate.py" HEAD "$SPIKE") || status=$?
  printf '%s\n' "$answer"
  first=${answer%%$'\n'*}
  case "$status:$first" in
    "0:deploying "*:*) ;;
    *) exit 1 ;;
  esac
  DEPLOYED=${first#deploying }
  DEPLOYED=${DEPLOYED%%:*}
}

# Puts the installed jar back as it was before the install: the kept copy, or no jar when there was none. If the copy
# back fails, the kept copy stays where it is (the exit trap leaves it) and its path is printed.
restore_prior_jar() {
  local status=0
  if [ "$HAD_PRIOR_JAR" = yes ]; then
    cp "$PRIOR_JAR" "$INSTALLED_JAR" || status=$?
    if [ "$status" -ne 0 ]; then
      KEEP_PRIOR_JAR=yes
      echo "restore failed (status $status); the jar installed before is kept at $PRIOR_JAR" >&2
      exit 1
    fi
    echo "the jar installed before was restored in $TARGET/plugins" >&2
  else
    rm -f "$INSTALLED_JAR"
    echo "no jar was installed before; none is left in $TARGET/plugins" >&2
  fi
}

sha_of() {
  "$PYTHON" -c 'import hashlib, sys; print(hashlib.sha256(open(sys.argv[1], "rb").read()).hexdigest())' "$1"
}

# Asks whether the given file is the pinned (tested) bytes and is stamped with the approved commit. Fail closed: only
# a matching hash, an exit status of 0 and a "verified" first line pass. Returns 1 when it does not pass.
file_is_the_tested_jar() {
  local file=$1 status=0 answer first actual
  actual=$(sha_of "$file") || return 1
  [ "$actual" = "$PINNED" ] || { echo "refused: $file differs from the jar that was built and tested (SHA-256)" >&2; return 1; }
  answer=$("$PYTHON" "$SPIKE/../deploy_gate.py" verify-jar "$file" "sha256:$PINNED" "$FIRST") || status=$?
  printf '%s\n' "$answer"
  first=${answer%%$'\n'*}
  case "$status:$first" in
    "0:verified: "*) return 0 ;;
    *) return 1 ;;
  esac
}

# On every exit: the temporary copy goes; a jar renamed in but not yet verified is put back as it was; the kept copy
# goes, except after a restore that failed.
cleanup() {
  rm -f "${STAGED_JAR:-}"
  if [ "${RENAMED:-no}" = yes ] && [ "${VERIFIED:-no}" != yes ]; then
    RENAMED=no
    restore_prior_jar || true
  fi
  if [ "${KEEP_PRIOR_JAR:-no}" != yes ]; then rm -f "${PRIOR_JAR:-}"; fi
}

ask_the_rule
FIRST=$DEPLOYED
BUILT_JAR="$SPIKE/build/libs/hallonia-body-spike.jar"
INSTALLED_JAR="$TARGET/plugins/hallonia-body-spike.jar"
cd "$SPIKE"
./gradlew jar
PINNED=$(sha_of "$BUILT_JAR") || { echo "refused: the built jar cannot be read" >&2; exit 1; }
ask_the_rule
if [ "$DEPLOYED" != "$FIRST" ]; then
  echo "refused: the commit changed while the jar was built, from $FIRST to $DEPLOYED; nothing was installed" >&2
  exit 1
fi
PRIOR_JAR=$(mktemp)
KEEP_PRIOR_JAR=no
STAGED_JAR=""
RENAMED=no
VERIFIED=no
trap cleanup EXIT
trap 'exit 130' INT
trap 'exit 143' TERM
if [ -f "$INSTALLED_JAR" ]; then
  cp "$INSTALLED_JAR" "$PRIOR_JAR"
  HAD_PRIOR_JAR=yes
else
  HAD_PRIOR_JAR=no
fi
# Copy beside the installed jar (same folder, so the rename is one step), check the copy, then rename it over.
STAGED_JAR="$TARGET/plugins/.hallonia-body-spike.jar.new.$$"
STATUS=0
{ mkdir -p "$TARGET/plugins" && cp "$BUILT_JAR" "$STAGED_JAR"; } || STATUS=$?
if [ "$STATUS" -ne 0 ]; then
  echo "refused: copying the built jar failed (status $STATUS); nothing is deployed" >&2
  exit 1
fi
if ! file_is_the_tested_jar "$STAGED_JAR"; then
  echo "refused: the copy of the built jar was not verified; nothing is deployed" >&2
  exit 1
fi
RENAMED=yes
mv -f "$STAGED_JAR" "$INSTALLED_JAR" || { echo "refused: the rename failed; nothing is deployed" >&2; exit 1; }
if ! file_is_the_tested_jar "$INSTALLED_JAR"; then
  echo "refused: the installed jar was not verified; nothing is deployed" >&2
  exit 1
fi
VERIFIED=yes
echo "installed into $TARGET; start the server there"
