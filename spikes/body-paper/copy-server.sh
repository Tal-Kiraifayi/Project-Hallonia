#!/usr/bin/env bash
# Gives a second checkout of this repository (a git worktree) a server folder of its own, copied from one
# that already works. Builds and headless runs there then never touch the first folder, or a demo server
# running from it. Run from Git Bash:  bash copy-server.sh <existing server folder> <port>
# Give every copy its own port. Left behind: the demo world, the reload check's world, a test server's played world (town), logs, old
# results and the lists of players.
# The settings file is never copied as it is: it is written filtered (no management secret, this port, level
# world), and the copy is built in a temporary folder that is moved into place only when it is complete.
# Keys are read as the game reads them: escapes (\uXXXX and the rest), leading spaces, "=", ":" or a space between key and value, and true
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
  [ -f server/.hallonia-copy-unfinished ] && echo "note: server/ is unfinished: cut off, or just being finished by another copy;" \
         "look again when no copy is running, and remove it only if the marker is still there" >&2
  exit 1
fi
# A copy cut off hard (kill, power loss) cannot clean up. Its folder is said to be unfinished only when it holds this
# script's own marker, written first and removed last; it is never deleted here, and a folder without the marker is
# not mentioned, as it cannot be shown to be ours.
for old in ./.server-partial.*; do
  if [ -d "$old" ] && [ ! -L "$old" ] && [ -f "$old/.hallonia-copy-unfinished" ]; then
    echo "note: $old is unfinished: cut off, or still being made by another copy;" \
         "it is not used and not deleted: remove it only when no copy is running" >&2
  fi
done
STAGE=$(mktemp -d ./.server-partial.XXXXXX)
trap 'rm -rf "$STAGE"' EXIT
: > "$STAGE/.hallonia-copy-unfinished"
# Names are compared in lower case, so a folder or file is left out whatever its case (Windows treats them alike).
for item in "$SOURCE"/*; do
  case "$(basename "$item" | tr 'A-Z' 'a-z')" in
    demo*|town|reload-check|logs|spike-results*|usercache.json|ops.json|whitelist.json|banned-*.json|"$SETTINGS") continue ;;
    "$SETTINGS"*) echo "left out: $(basename "$item") (a copy of the settings file is never copied)" >&2; continue ;;
  esac
  cp -r "$item" "$STAGE"/
done
# The management-server secret is removed, never blanked: the copy then generates its own on first start.
awk -v port="$PORT" '
  function stop(why) {
    print "refused: line " NR " of the source settings " why > "/dev/stderr"
    failed = 1
    exit 1
  }
  # Java Properties escapes: \uXXXX, \t \n \r \f, and a backslash before any other character is that character.
  function unescape(t,   out, i, n, c, d, h, v) {
    out = ""
    n = length(t)
    for (i = 1; i <= n; i++) {
      c = substr(t, i, 1)
      if (c != "\\") { out = out c; continue }
      i++
      if (i > n) stop("has a backslash this script cannot read")
      d = substr(t, i, 1)
      if (d == "u") {
        h = substr(t, i + 1, 4)
        if (length(h) != 4 || h !~ /^[0-9A-Fa-f]+$/) stop("has a \\u escape that is not four hex digits")
        v = hex(h)
        out = out ((v >= 32 && v < 127) ? sprintf("%c", v) : "?")
        i += 4
      } else if (d == "t") out = out "\t"
      else if (d == "n") out = out "\n"
      else if (d == "r") out = out "\r"
      else if (d == "f") out = out "\f"
      else out = out d
    }
    return out
  }
  function hex(h,   i, v) {
    v = 0
    for (i = 1; i <= 4; i++) v = v * 16 + index("0123456789abcdef", tolower(substr(h, i, 1))) - 1
    return v
  }
  # Splits a line the way the game does: the key ends at the first space, tab, form feed, "=" or ":" that is not
  # escaped; key and value are returned unescaped (the value only to be compared, never printed).
  function parse(line,   s, i, n, c, rest) {
    s = line
    sub(/\r$/, "", s)
    sub(/^[ \t\f]+/, "", s)
    if (s == "" || s ~ /^[#!]/) return 0
    n = length(s)
    for (i = 1; i <= n; i++) {
      c = substr(s, i, 1)
      if (c == "\\") { i++; continue }
      if (c == " " || c == "\t" || c == "\f" || c == "=" || c == ":") break
    }
    rest = substr(s, i)
    sub(/^[ \t\f]*[=:]?[ \t\f]*/, "", rest)
    key = unescape(substr(s, 1, i - 1))
    value = unescape(rest)
    sub(/[ \t\f\r]+$/, "", value)
    return 1
  }
  function warn(k) { print "warning: " k " is set in the source settings; the copy carries it" > "/dev/stderr" }
  {
    # The game joins a line ending in an odd number of backslashes to the next, which would hide a key from this
    # filter; an even number is a backslash of the value and joins nothing.
    line = $0
    sub(/\r$/, "", line)
    if (index(line, "\r")) stop("has a carriage return inside it, which the game reads as a line break; fix it there first")
    if (line !~ /^[ \t\f]*[#!]/ && match(line, /\\+$/) && RLENGTH % 2 == 1) stop("ends in a backslash that joins the next line; join it there first")
    # A commented-out secret is dropped too, whichever secret it names.
    if (line ~ /^[ \t\f]*[#!].*(management-server-secret|rcon\.password|management-server-tls-keystore-password)/) next
    if (!parse($0)) { print; next }
    if (key == "management-server-secret") next
    if (key == "server-port") { if (!has_port) print "server-port=" port; has_port = 1; next }
    if (key == "level-name") { if (!has_level) print "level-name=world"; has_level = 1; next }
    if ((key == "enable-rcon" || key == "enable-query" || key == "management-server-enabled") && tolower(value) == "true") warn(key)
    if ((key == "rcon.password" || key == "management-server-tls-keystore-password") && value != "") warn(key)
    print
  }
  END { if (failed) exit 1; if (!has_port) print "server-port=" port; if (!has_level) print "level-name=world" }
' "$SOURCE/$SETTINGS" > "$STAGE/$SETTINGS"
# Marks the copy as a check server, the only kind a full run of the checks writes in (check_server.py). Written last,
# so only a complete copy is marked; empty, because only its name counts.
: > "$STAGE/.hallonia-check-server"
# Published without nesting: it fails, leaving the target alone, if another copy got there first with anything in
# its folder; an EMPTY folder made meanwhile is replaced. -T is GNU mv (Git Bash, Linux).
mv -T "$STAGE" server
trap - EXIT
[ ! -e "$STAGE" ] && [ ! -e "server/$(basename "$STAGE")" ] || { echo "the copy was not published cleanly" >&2; exit 1; }
rm server/.hallonia-copy-unfinished
echo "copied to $(pwd)/server, port $PORT"
