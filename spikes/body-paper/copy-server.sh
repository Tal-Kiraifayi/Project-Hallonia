#!/usr/bin/env bash
# Gives a second checkout of this repository (a git worktree) a server folder of its own, copied from one
# that already works. Builds and headless runs there then never touch the first folder, or a demo server
# running from it. Run from Git Bash:  bash copy-server.sh <existing server folder> <port>
# Give every copy its own port. Left behind: the demo world, logs, old results and the lists of players.
# The settings file is never copied as it is: it is written filtered (no management secret, this port, level
# world), and the copy is built in a temporary folder that is moved into place only when it is complete.
# No value from the settings file is printed. The NeoForge twin is ../body-neoforge/copy-run.sh.
set -euo pipefail
SOURCE_ARG=${1:?the path of a server folder that already works}
PORT=${2:?a port no other copy uses}
case "$PORT" in
  ''|*[!0-9]*) echo "the port must be a number" >&2; exit 1 ;;
esac
if [ "$PORT" -lt 1024 ] || [ "$PORT" -gt 65535 ]; then
  echo "the port must be from 1024 to 65535" >&2
  exit 1
fi
SOURCE=$(cd "$SOURCE_ARG" 2>/dev/null && pwd) || { echo "no such folder: $SOURCE_ARG" >&2; exit 1; }
SETTINGS="server.properties"
if [ ! -f "$SOURCE/$SETTINGS" ]; then
  echo "$SOURCE has no $SETTINGS" >&2
  exit 1
fi
cd "$(dirname "$0")"
if [ -e server ]; then
  echo "server/ already exists here" >&2
  exit 1
fi
STAGE=$(mktemp -d ./.server-partial.XXXXXX)
trap 'rm -rf "$STAGE"' EXIT
for item in "$SOURCE"/*; do
  case "$(basename "$item")" in
    demo*|logs|spike-results*|usercache.json|ops.json|whitelist.json|banned-*.json|"$SETTINGS") continue ;;
  esac
  cp -r "$item" "$STAGE"/
done
# The management-server secret is removed, never blanked: the copy then generates its own on first start.
awk -v port="$PORT" '
  /^management-server-secret=/ { next }
  /^server-port=/ { print "server-port=" port; has_port = 1; next }
  /^level-name=/ { print "level-name=world"; has_level = 1; next }
  { print }
  END { if (!has_port) print "server-port=" port; if (!has_level) print "level-name=world" }
' "$SOURCE/$SETTINGS" > "$STAGE/$SETTINGS"
mv "$STAGE" server
trap - EXIT
echo "copied to $(pwd)/server, port $PORT"
