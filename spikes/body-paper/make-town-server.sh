#!/usr/bin/env bash
# Sets up a second server beside a working one, running a COPY of a world that somebody has played in, so
# that a companion can be tried where people have built. The flat test world stays for repeatable cases.
# Run from Git Bash:  bash make-town-server.sh <existing server folder> <saved world folder> <port>
# The result is <existing server folder>-town, with the world in its town/ folder. It is not in git.
# The saved world is only read. The server runs the copy and never the save.
# Left behind from the existing server: its worlds, logs, old results and the lists of players.
set -euo pipefail
SOURCE=${1:?the path of a server folder that already works}
WORLD=${2:?the path of a saved world folder, the one that holds level.dat}
PORT=${3:?a port no other server here uses}
SOURCE=${SOURCE%/}
TARGET="$SOURCE-town"
if [ ! -f "$SOURCE/server.properties" ]; then
  echo "no server.properties in $SOURCE" >&2
  exit 1
fi
if [ ! -f "$WORLD/level.dat" ]; then
  echo "no level.dat in $WORLD" >&2
  exit 1
fi
if [ -e "$TARGET" ]; then
  echo "$TARGET already exists" >&2
  exit 1
fi
mkdir "$TARGET"
for item in "$SOURCE"/*; do
  case "$(basename "$item")" in
    demo*|world*|logs|spike-results*|test-world-*|usercache.json|ops.json|whitelist.json|banned-*.json) continue ;;
  esac
  cp -r "$item" "$TARGET/"
done
cp -r "$WORLD" "$TARGET/town"
rm -f "$TARGET/town/session.lock"
# A played world should stand still while nobody is in it, so this server pauses when it is empty.
sed -i -e "s/^server-port=.*/server-port=$PORT/" -e "s/^level-name=.*/level-name=town/" \
  -e "s/^pause-when-empty-seconds=.*/pause-when-empty-seconds=60/" "$TARGET/server.properties"
echo "copied to $TARGET, port $PORT"
echo "start it in that folder with --world town, as the README's visual demo does with --world demo"
