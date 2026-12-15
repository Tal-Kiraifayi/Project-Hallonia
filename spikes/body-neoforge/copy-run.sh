#!/usr/bin/env bash
# Gives a second checkout of this repository (a git worktree) a NeoForge run folder of its own, copied from one
# that already works, the way ../body-paper/copy-server.sh does for Paper. Headless checks there then never
# touch the first folder. Run from Git Bash:  bash copy-run.sh <existing run folder> <port> [folder name]
# Give every copy its own port. The copy is made beside this script as run/, or under the folder name given third:
# a plain name, as the start from the built mod jar (runServerWithBuiltJar in build.gradle.kts) gives for its own.
# Copied: the EULA file as it is (this script accepts nothing on anyone's behalf), config and defaultconfigs.
# The copy is marked as a check server with an empty file, as the Paper copy script marks its copies.
# The settings file is written filtered: no management secret, this port, level world. Not copied: the world,
# mods (the spike's mod is loaded from the build), logs, results and the lists of players.
# Keys are read as the game reads them: leading spaces, "=", ":" or a space between key and value, and true
# in any case. Refused, naming the key and never its value: a remote console, query or management server
# switched on, or a remote-console password, keystore or keystore password set. Their ports would collide
# and their secrets must not be copied.
# The copy is built in a temporary folder and moved into place only when it is complete.
set -euo pipefail
SOURCE_ARG=${1:?the path of a NeoForge run folder that already works}
PORT=${2:?a port no other copy uses}
TARGET=${3:-run}
case "$TARGET" in
  ''|.|..|-*|*[!A-Za-z0-9._-]*) echo "the folder name must be a plain name of letters, digits, '.', '_' or '-'" >&2; exit 1 ;;
esac
case "$PORT" in
  ''|*[!0-9]*|0*) echo "the port must be a number from 1024 to 65535" >&2; exit 1 ;;
esac
if [ "${#PORT}" -gt 5 ] || [ "$PORT" -lt 1024 ] || [ "$PORT" -gt 65535 ]; then
  echo "the port must be a number from 1024 to 65535" >&2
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
if [ -e "$TARGET" ]; then
  echo "$TARGET/ already exists here" >&2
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
  function parse(line,   s) {
    s = line
    sub(/^[ \t\f]+/, "", s)
    if (s == "" || s ~ /^[#!]/) return 0
    if (!match(s, /[ \t\f=:]/)) { key = s; value = ""; return 1 }
    key = substr(s, 1, RSTART - 1)
    value = substr(s, RSTART)
    sub(/^[ \t\f]*[=:]?[ \t\f]*/, "", value)
    sub(/[ \t\f\r]+$/, "", value)
    return 1
  }
  function refuse(k) {
    print "refused: " k " is set in the source settings; switch it off there first" > "/dev/stderr"
    failed = 1
    exit 1
  }
  {
    # The game joins a line ending in a backslash to the next, which would hide a key from this filter.
    if ($0 ~ /\\\r?$/) {
      print "refused: line " NR " of the source settings ends in a backslash; join it there first" > "/dev/stderr"
      failed = 1
      exit 1
    }
    if ($0 ~ /^[ \t\f]*[#!].*management-server-secret/) next
    if (!parse($0)) { print; next }
    if (key == "management-server-secret") next
    if (key == "server-port") { print "server-port=" port; has_port = 1; next }
    if (key == "level-name") { print "level-name=world"; has_level = 1; next }
    if ((key == "enable-rcon" || key == "enable-query" || key == "management-server-enabled") && tolower(value) == "true") refuse(key)
    if ((key == "rcon.password" || key == "management-server-tls-keystore" || key == "management-server-tls-keystore-password") && value != "") refuse(key)
    print
  }
  END { if (failed) exit 1; if (!has_port) print "server-port=" port; if (!has_level) print "level-name=world" }
' "$SOURCE/$SETTINGS" > "$STAGE/$SETTINGS"
# Marks the copy as a check server, as ../body-paper/copy-server.sh does (check_server.py). Written last, so only a
# complete copy is marked; empty, because only its name counts.
: > "$STAGE/.hallonia-check-server"
mv "$STAGE" "$TARGET"
trap - EXIT
echo "copied to $(pwd)/$TARGET, port $PORT"
