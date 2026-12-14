#!/usr/bin/env bash
# Sets up a server beside a working one, running a COPY of a world that somebody has played in, so that a
# companion can be tried where people have built. Since 2026-12-05 this is how the test server is made.
# Run from Git Bash:  bash make-town-server.sh <existing server folder> <saved world folder> <port>
# The result is <existing server folder>-town, with the world in its town/ folder. It is not in git.
# The saved world is only read. The server runs the copy and never the save.
# Close the game or server that owns the save first: a world copied while it is being written can be
# inconsistent, and nothing here can tell.
# A link to a world folder is refused: copying a link would leave the new server running the save itself.
# Left behind from the existing server: its worlds, logs, old results and the lists of players.
# Never marked as a check server (.hallonia-check-server): a full run of the checks refuses this folder, by that and
# by its town/ folder (check_server.py). installPlugin, which redeploy.sh uses, still installs into it.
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
WORLD=${WORLD%/}
if [ -L "$WORLD" ]; then
  echo "$WORLD is a link. Give the world folder itself, so that it is copied and not linked." >&2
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
    demo*|world*|town|logs|spike-results*|test-world-*|usercache.json|ops.json|whitelist.json|banned-*.json|.hallonia-check-server) continue ;;
  esac
  cp -r "$item" "$TARGET/"
done
# The copy is made as a folder of its own, following any links inside the save, never as a link to it.
cp -rL "$WORLD" "$TARGET/town"
if [ -L "$TARGET/town" ] || [ ! -f "$TARGET/town/level.dat" ]; then
  echo "the copy in $TARGET/town is not a world folder of its own: stopping before anything is changed in it" >&2
  exit 1
fi
rm -f "$TARGET/town/session.lock"
# The glob above skips dot-files and the name is skipped as well; this holds even if either ever changes.
rm -f "$TARGET/.hallonia-check-server"
# A played world should stand still while nobody is in it, so this server pauses when it is empty.
sed -i -e "s/^server-port=.*/server-port=$PORT/" -e "s/^level-name=.*/level-name=town/" \
  -e "s/^pause-when-empty-seconds=.*/pause-when-empty-seconds=60/" \
  -e "/^management-server-secret=/d" "$TARGET/server.properties"
# The management-server secret is removed above, never blanked: this server generates its own on first start.
echo "copied to $TARGET, port $PORT"
echo "install the plugin into it before the first start, and after every rebuild: ./gradlew jar installPlugin -PserverDir=$TARGET"
echo "start it in that folder with --world town, as the README's visual demo does with --world demo"
