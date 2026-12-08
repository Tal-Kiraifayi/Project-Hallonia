#!/usr/bin/env bash
# Gives a second checkout of this repository (a git worktree) a NeoForge run folder of its own, copied from one
# that already works, the same way ../body-paper/copy-server.sh does for Paper. Headless checks there then never
# touch the first folder. Run from Git Bash:  bash copy-run.sh <existing run folder> <port>
# Give every copy its own port. Left behind: the world, logs, old results and the lists of players.
# The settings are copied, never read into this script's output; the EULA file comes from the source folder as
# it is, so this script accepts nothing on anyone's behalf.
set -euo pipefail
cd "$(dirname "$0")"
SOURCE=${1:?the path of a NeoForge run folder that already works}
PORT=${2:?a port no other copy uses}
if [ -e run ]; then
  echo "run/ already exists here" >&2
  exit 1
fi
if [ ! -f "$SOURCE/eula.txt" ]; then
  echo "$SOURCE has no eula.txt: make the first run folder by hand (README, How to run)" >&2
  exit 1
fi
mkdir run
for item in "$SOURCE"/*; do
  case "$(basename "$item")" in
    world*|logs|spike-results*|usercache.json|ops.json|whitelist.json|banned-*.json|crash-reports) continue ;;
  esac
  cp -r "$item" run/
done
# The management-server secret is removed, never blanked: the copy then generates its own on first start.
sed -i -e "s/^server-port=.*/server-port=$PORT/" -e "/^management-server-secret=/d" run/server.properties
echo "copied to $(pwd)/run, port $PORT"
