#!/usr/bin/env bash
# Puts this worktree's build into a server folder for testing, only when the checks passed on it.
# Run from Git Bash, with that server stopped:  bash redeploy.sh <the test server's folder>
# Decision record 3 (docs/decisions/0003-server-checks-stay-out-of-ci.md): "no build is deployed for testing unless
# that command said AS EXPECTED on its commit"; its amendment of 2026-12-08 has this script enforce it.
# The rule is ../deploy_gate.py, asked about this worktree's head; it refuses when the worktree has uncommitted
# changes. In order:
#   1. ask the rule; on a refusal print its line and stop, having built and changed nothing;
#   2. make a private, detached worktree of that commit in a temporary folder (TD-10, window 1: a file of this
#      working folder changed after the rule answered cannot get into the build), build the jar there and pin its
#      SHA-256: this run's build, whatever happens to the build folder later. The worktree is removed when the script
#      ends, whatever the end; when it cannot be made, nothing is built or installed and the line says so;
#   3. ask the rule again; it must be a deploy for the same commit as the first answer;
#   4. keep the jar installed now aside as a sibling file in the plugins folder, copy the built jar to another
#      sibling (TD-10: not through Gradle's installPlugin, which can rebuild the jar after the rule was asked), and
#      check that staged file against the pinned hash and `deploy_gate.py verify-jar` (hash, and a stamp that is
#      the commit of the first answer, clean);
#   5. replace the installed jar by renaming the staged file over it;
#   6. check the installed jar against the pinned hash the same way.
# What stands where, step by step (jar installed / left over / said):
#   copy to the kept sibling or the staged file fails or is interrupted | old jar, untouched | nothing (exit trap
#     removes both siblings) | "refused: ..."
#   staged file differs from the pin or fails verify-jar   | old jar, untouched | nothing | "refused: ... not verified"
#   a folder has the jar's name                            | the folder, untouched | nothing | "refused: ... is a folder"
#   rename reports failure, staged file still there        | old jar, untouched, not rewritten | nothing |
#     "the rename reported failure"
#   rename reports failure, staged file gone               | old jar put back by rename (or none, removal
#     checked) | nothing | "the rename reported failure", then "put back" / "none is left"
#   interrupted before the rename took effect              | old jar, untouched | nothing (staged file still there
#     means no restore) | none
#   interrupted right after the rename, or installed jar refused | old jar put back by rename (or no jar, removal
#     checked) | nothing | "put back" / "none is left"
#   the put-back itself fails                              | the NEW jar | the old jar whole at a named sibling path |
#     "restore failed: ... kept whole at <path>"
#   all checks pass                                        | the new jar | nothing | "installed into ..."
# What stands where: the installed jar is only ever replaced by a
# rename, never rewritten in place, and an original that was not replaced is never touched. Armed from just before the
# rename, the exit trap (EXIT, INT, TERM) asks whether the staged file is still there: if it is, nothing was
# replaced and nothing is restored; if it is gone and step 6 has not passed, the kept sibling is renamed back (or,
# when no jar was installed before, the new jar is removed and the removal checked). If even that fails, the kept
# jar stays where it is, its path is printed, and the new jar is left in place. A kill that cannot be trapped (KILL)
# is not covered.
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

sha_of() {
  "$PYTHON" -c 'import hashlib, sys; sys.stdout.write(hashlib.sha256(open(sys.argv[1], "rb").read()).hexdigest())' "$1"
}

# Asks whether the given file is the pinned build and is stamped with the approved commit. Fail closed: only a
# matching hash, an exit status of 0 and a "verified" first line pass. Returns 1 when it does not pass.
file_is_this_runs_jar() {
  local file=$1 status=0 answer first actual
  actual=$(sha_of "$file") || return 1
  [ "$actual" = "$PINNED" ] || { echo "refused: $file differs from the jar this run built (SHA-256)" >&2; return 1; }
  answer=$("$PYTHON" "$SPIKE/../deploy_gate.py" verify-jar "$file" "sha256:$PINNED" "$FIRST") || status=$?
  printf '%s\n' "$answer"
  first=${answer%%$'\n'*}
  case "$status:$first" in
    "0:verified: "*) return 0 ;;
    *) return 1 ;;
  esac
}

# Puts back what stood before, by rename; returns 1 (saying where things are) when it cannot. The rename's status does
# not prove what happened: the installed jar's hash and the kept file decide what is done and said.
restore_prior_jar() {
  if [ "$HAD_PRIOR_JAR" = yes ]; then
    mv -f "$BACKUP_JAR" "$INSTALLED_JAR" || echo "the rename that puts the old jar back reported failure" >&2
    if [ "$(sha_of "$INSTALLED_JAR")" = "$PRIOR_SHA" ]; then
      echo "the jar installed before was put back in $TARGET/plugins" >&2
      return 0
    fi
    if [ -f "$BACKUP_JAR" ] && [ "$(sha_of "$BACKUP_JAR")" = "$PRIOR_SHA" ]; then
      echo "restore failed: the jar installed before is kept whole at $BACKUP_JAR; it is not the one installed" >&2
    else
      echo "restore failed: neither $INSTALLED_JAR nor $BACKUP_JAR could be shown to be the jar installed before; check both by hand" >&2
    fi
    return 1
  fi
  if rm -f "$INSTALLED_JAR" && [ ! -e "$INSTALLED_JAR" ]; then
    echo "no jar was installed before; none is left in $TARGET/plugins" >&2
    return 0
  fi
  echo "restore failed: no jar was installed before, but the new jar could not be removed from $TARGET/plugins" >&2
  return 1
}

# After a failed or interrupted deploy: the earlier builds' jars go back to their paths, unless the new jar is installed
# and verified (then the old ones stay out: never both in the plugins folder). One that cannot be put back is named.
put_earlier_jars_back() {
  local kept original
  [ -s "$EARLIER_MOVES" ] || return 0
  if [ -f "$INSTALLED_JAR" ] && [ "$(sha_of "$INSTALLED_JAR")" = "$PINNED" ]; then
    echo "the earlier build's jars lie in $TARGET/earlier-plugins: the new jar is installed, so they stay out" >&2
    return 0
  fi
  while IFS=$'\t' read -r kept original; do
    if [ -e "$original" ] || ! mv "$kept" "$original"; then
      echo "the earlier build's jar lies in $kept; it could not be put back at $original" >&2
    else
      echo "the earlier build's jar was put back at $original" >&2
    fi
  done < "$EARLIER_MOVES"
}

# Takes the build's worktree and its temporary folder away, whatever state they are in. Each step may fail (a locked
# file on Windows) and says where the folder is left; the exit status of the script is never changed by it. Only this
# run's own worktree entry is removed, never a prune: that would drop other sessions' entries whose folder is missing.
remove_build_tree() {
  [ -n "$BUILD_TREE" ] || return 0
  # The script may stand in the tree it is removing.
  cd "$SPIKE" || echo "could not leave the build's folder; it may stay at $BUILD_TREE" >&2
  git -C "$SPIKE" worktree remove --force "$BUILD_TREE/tree" >/dev/null 2>&1 \
    || echo "the build's worktree was not removed by git; left at $BUILD_TREE" >&2
  rm -rf "$BUILD_TREE" || echo "the build's temporary folder could not be removed; left at $BUILD_TREE" >&2
  git -C "$SPIKE" worktree remove --force "$BUILD_TREE/tree" >/dev/null 2>&1 || true
}

# On every exit. The staged file goes if it is still there; if the rename was armed and the staged file is gone while
# the installed jar is not verified, the rename happened and is undone; the kept sibling goes unless it is the only
# whole copy of the jar installed before.
cleanup() {
  local status=$?
  # set -e holds inside this trap: one failing clean-up step must not end it, or change the exit status.
  set +e
  # A second signal must not end the put-back half way: the lines it prints say which jar is installed.
  trap '' INT TERM
  trap - EXIT
  if [ "$ARMED" = yes ] && [ -n "$STAGED_JAR" ] && [ ! -e "$STAGED_JAR" ]; then
    restore_prior_jar || { status=1; KEEP_BACKUP=yes; }
  fi
  [ -z "$STAGED_JAR" ] || rm -f "$STAGED_JAR"
  if [ "$KEEP_BACKUP" != yes ] && [ -n "$BACKUP_JAR" ]; then rm -f "$BACKUP_JAR"; fi
  if [ "$status" != 0 ] && [ -n "$EARLIER_MOVES" ]; then put_earlier_jars_back; fi
  [ -z "$EARLIER_MOVES" ] || rm -f "$EARLIER_MOVES"
  remove_build_tree
  exit "$status"
}

BUILD_TREE=""
ARMED=no
EARLIER_MOVES=""
STAGED_JAR=""
BACKUP_JAR=""
KEEP_BACKUP=no
HAD_PRIOR_JAR=no
PRIOR_SHA=""
trap cleanup EXIT
trap 'exit 130' INT
trap 'exit 143' TERM

ask_the_rule
FIRST=$DEPLOYED
PLUGINS="$TARGET/plugins"
INSTALLED_JAR="$PLUGINS/hallonia.jar"
# The folder of this spike inside the repository, as git knows it ("spikes/body-paper/").
SPIKE_IN_REPOSITORY=$(git -C "$SPIKE" rev-parse --show-prefix)
BUILD_TREE=$(mktemp -d) || { echo "refused: no temporary folder for the build; nothing was built or installed" >&2; exit 1; }
if ! git -C "$SPIKE" worktree add --detach "$BUILD_TREE/tree" "$FIRST" >/dev/null; then
  echo "refused: a clean copy of commit $FIRST could not be made in a temporary folder; nothing was built or installed" >&2
  exit 1
fi
BUILD_SPIKE="$BUILD_TREE/tree/$SPIKE_IN_REPOSITORY"
BUILT_JAR="$BUILD_SPIKE/build/libs/hallonia.jar"
cd "$BUILD_SPIKE"
./gradlew jar
PINNED=$(sha_of "$BUILT_JAR") || { echo "refused: the built jar cannot be read" >&2; exit 1; }
ask_the_rule
if [ "$DEPLOYED" != "$FIRST" ]; then
  echo "refused: the commit changed while the jar was built, from $FIRST to $DEPLOYED; nothing was installed" >&2
  exit 1
fi
mkdir -p "$PLUGINS" || { echo "refused: no plugins folder; nothing is deployed" >&2; exit 1; }
if [ -d "$INSTALLED_JAR" ]; then
  echo "refused: $INSTALLED_JAR is a folder, not a jar; nothing is deployed" >&2
  exit 1
fi
# A sibling copy of the jar installed now: whole, checked against the original, and put back by rename.
if [ -f "$INSTALLED_JAR" ]; then
  BACKUP_JAR=$(mktemp "$PLUGINS/.hallonia.jar.old.XXXXXX")
  if ! cp -p "$INSTALLED_JAR" "$BACKUP_JAR" || ! cmp -s "$INSTALLED_JAR" "$BACKUP_JAR"; then
    echo "refused: the jar installed now could not be kept aside; nothing is deployed" >&2
    exit 1
  fi
  PRIOR_SHA=$(sha_of "$BACKUP_JAR") || { echo "refused: the kept jar cannot be read; nothing is deployed" >&2; exit 1; }
  HAD_PRIOR_JAR=yes
fi
STAGED_JAR=$(mktemp "$PLUGINS/.hallonia.jar.new.XXXXXX")
# mktemp makes files owner-only; the installed jar must stay readable as it was (or by others, when it is new).
if [ "$HAD_PRIOR_JAR" = yes ]; then
  cp -p "$INSTALLED_JAR" "$STAGED_JAR" || { echo "refused: the staged file could not take the installed jar's mode; nothing is deployed" >&2; exit 1; }
else
  chmod 644 "$STAGED_JAR" || { echo "refused: the staged file could not be made readable; nothing is deployed" >&2; exit 1; }
fi
if ! cp "$BUILT_JAR" "$STAGED_JAR"; then
  echo "refused: copying the built jar failed; nothing is deployed" >&2
  exit 1
fi
if ! file_is_this_runs_jar "$STAGED_JAR"; then
  echo "refused: the staged copy of the built jar was not verified; nothing is deployed" >&2
  exit 1
fi
# The earlier test builds' jars, named for the spike, are taken out into a folder the server does not load, before the new
# one is put in place: beside it they would handle the same players twice. If one stays, nothing is deployed.
EARLIER_MOVES=$(mktemp) || { echo "refused: no scratch file; nothing is deployed" >&2; exit 1; }
if ! "$PYTHON" "$SPIKE/earlier_jars.py" "$PLUGINS" "$TARGET/earlier-plugins" "$EARLIER_MOVES"; then
  echo "refused: an earlier build's jar is still in $PLUGINS; nothing is deployed" >&2
  exit 1
fi
ARMED=yes
# A nonzero status does not prove the rename did not happen: ARMED stays set and the exit trap decides from the staged
# file whether anything was replaced, and says what it did.
if ! mv -f "$STAGED_JAR" "$INSTALLED_JAR"; then
  echo "refused: the rename reported failure; a put-back, if one is needed, is reported next" >&2
  exit 1
fi
if ! file_is_this_runs_jar "$INSTALLED_JAR"; then
  echo "refused: the installed jar was not verified; a put-back, if one is needed, is reported next" >&2
  exit 1
fi
ARMED=no
echo "installed into $TARGET; start the server there"
