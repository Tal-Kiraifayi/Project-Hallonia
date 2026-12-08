#!/usr/bin/env bash
# Gives a second checkout of this repository (a git worktree) a NeoForge run folder of its own, copied from one
# that already works, the way ../body-paper/copy-server.sh does for Paper. Headless checks there then never
# touch the first folder. Run from Git Bash:  bash copy-run.sh <existing run folder> <port>
# Give every copy its own port.
# Copied: the EULA file as it is (this script accepts nothing on anyone's behalf), config and defaultconfigs.
# The settings file is written filtered: no management secret, this port, level world. Not copied: the world,
# mods (the spike's mod is loaded from the build), logs, results and the lists of players.
# Refused, naming the key and never its value: a remote console, query or management server switched on, or a
# remote-console or keystore password set. Their ports would collide and their secrets must not be copied.
# The copy is built in a temporary folder and moved into place only when it is complete.
set -euo pipefail
SOURCE_ARG=${1:?the path of a NeoForge run folder that already works}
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
for needed in eula.txt "$SETTINGS"; do
  if [ ! -f "$SOURCE/$needed" ]; then
    echo "$SOURCE has no $needed: make the first run folder by hand (README, How to run)" >&2
    exit 1
  fi
done
cd "$(dirname "$0")"
if [ -e run ]; then
  echo "run/ already exists here" >&2
  exit 1
fi
STAGE=$(mktemp -d ./.run-partial.XXXXXX)
trap 'rm -rf "$STAGE"' EXIT
cp "$SOURCE/eula.txt" "$STAGE"/
for folder in config defaultconfigs; do
  if [ -d "$SOURCE/$folder" ]; then
    cp -r "$SOURCE/$folder" "$STAGE"/
  fi
done
awk -v port="$PORT" '
  function refuse(key) {
    print "refused: " key " is set in the source settings; switch it off there first" > "/dev/stderr"
    failed = 1
    exit 1
  }
  /^(enable-rcon|enable-query|management-server-enabled)=true[[:space:]]*$/ { split($0, kv, "="); refuse(kv[1]) }
  /^(rcon\.password|management-server-tls-keystore-password)=./ { split($0, kv, "="); refuse(kv[1]) }
  /^management-server-secret=/ { next }
  /^server-port=/ { print "server-port=" port; has_port = 1; next }
  /^level-name=/ { print "level-name=world"; has_level = 1; next }
  { print }
  END { if (failed) exit 1; if (!has_port) print "server-port=" port; if (!has_level) print "level-name=world" }
' "$SOURCE/$SETTINGS" > "$STAGE/$SETTINGS"
mv "$STAGE" run
trap - EXIT
echo "copied to $(pwd)/run, port $PORT"
