#!/usr/bin/env bash
# Gives a second checkout of this repository (a git worktree) a server folder of its own, copied from one
# that already works. Builds and headless runs there then never touch the first folder, or a demo server
# running from it. Run from Git Bash:  bash copy-server.sh <existing server folder> <port>
# Give every copy its own port. Left behind: the demo world, a test server's played world (town), logs, old
# results and the lists of players.
# The settings file is never copied as it is: it is written filtered (no management secret, this port, level
# world), and the copy is built in a temporary folder that is moved into place only when it is complete.
# Keys are read as the game reads them: leading spaces, "=", ":" or a space between key and value, and true
# in any case. A remote console, query or management server switched on, or a password set, is copied but
# warned about by key, never by value (a demo copy may need them). No value from the settings file is printed.
# The copy is marked as a check server (.hallonia-check-server), so a full run of the checks may write in it.
# The NeoForge twin is ../body-neoforge/copy-run.sh.
set -euo pipefail
SOURCE_ARG=${1:?the path of a server folder that already works}
PORT=${2:?a port no other copy uses}
case "$PORT" in
  ''|*[!0-9]*|0*) echo "the port must be a number from 1024 to 65535" >&2; exit 1 ;;
esac
if [ "${#PORT}" -gt 5 ] || [ "$PORT" -lt 1024 ] || [ "$PORT" -gt 65535 ]; then
  echo "the port must be a number from 1024 to 65535" >&2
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
    demo*|town|logs|spike-results*|usercache.json|ops.json|whitelist.json|banned-*.json|"$SETTINGS") continue ;;
  esac
  cp -r "$item" "$STAGE"/
done
# The management-server secret is removed, never blanked: the copy then generates its own on first start.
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
  function warn(k) { print "warning: " k " is set in the source settings; the copy carries it" > "/dev/stderr" }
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
    if ((key == "enable-rcon" || key == "enable-query" || key == "management-server-enabled") && tolower(value) == "true") warn(key)
    if ((key == "rcon.password" || key == "management-server-tls-keystore-password") && value != "") warn(key)
    print
  }
  END { if (failed) exit 1; if (!has_port) print "server-port=" port; if (!has_level) print "level-name=world" }
' "$SOURCE/$SETTINGS" > "$STAGE/$SETTINGS"
# Marks the copy as a check server, the only kind a full run of the checks writes in (check_server.py). Written last,
# so only a complete copy is marked; empty, because only its name counts.
: > "$STAGE/.hallonia-check-server"
mv "$STAGE" server
trap - EXIT
echo "copied to $(pwd)/server, port $PORT"
