#!/usr/bin/env bash
# Gives a second checkout of this repository (a git worktree) a server folder of its own, copied from one
# that already works. Builds and headless runs there then never touch the first folder, or a demo server
# running from it. Run from Git Bash:  bash copy-server.sh <existing server folder> <port>
# Give every copy its own port. Left behind: the demo world, logs, old results and the lists of players.
set -euo pipefail
cd "$(dirname "$0")"
SOURCE=${1:?the path of a server folder that already works}
PORT=${2:?a port no other copy uses}
if [ -e server ]; then
  echo "server/ already exists here" >&2
  exit 1
fi
mkdir server
for item in "$SOURCE"/*; do
  case "$(basename "$item")" in
    demo*|logs|spike-results*|usercache.json|ops.json|whitelist.json|banned-*.json) continue ;;
  esac
  cp -r "$item" server/
done
# The management-server secret is removed, never blanked: the copy then generates its own on first start.
sed -i -e "s/^server-port=.*/server-port=$PORT/" -e "s/^level-name=.*/level-name=world/" \
  -e "/^management-server-secret=/d" server/server.properties
echo "copied to $(pwd)/server, port $PORT"
