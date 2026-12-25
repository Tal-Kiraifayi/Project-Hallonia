"""Makes, in a new folder, a copy of a world a Paper 26.3 server has opened that the NeoForge 26.3 server starts on.

Paper keeps the world-level saved data of the overworld in that dimension's own data folder; the game and NeoForge read
it from the world's data folder. This copies the whole source world into a temporary folder beside the target, moves the
six files of MOVED from dimensions/minecraft/overworld/data/minecraft/ to data/minecraft/ in that copy, writes a marker
at its root, and moves it into place only when every step has gone through. A failure at any step removes the temporary
folder and leaves no target. The steps are Paper's administration guide's, "Migrating from Paper", "To Vanilla" and "To
Fabric/Forge" (five files moved in place), adapted: copied into a new folder, never moved in the source, and one file
more (world_clocks.dat, this project's addition; see MOVED).

It never writes where it reads, and shows that on every use: before the copy it lists the source (every folder and file:
relative path, size, SHA-256), and after the moves, before the final move into place, it lists the source again. If the
two differ it removes what it made and says how many entries differ, never their names. If they are equal it prints
"source unchanged" with the count. What that shows: names, sizes and contents, not times or attributes.

Refused before anything is written, each with one line: the source is not a folder; the target is the source, inside it,
or holds it (paths resolved, case folded on Windows); the target exists; the source carries this tool's marker (it was
made by this tool); the source has no level.dat; a symbolic link or junction anywhere in the source; a server holds the
source's session.lock; level.dat is not 26.3's data version (5023) or cannot be read; the source is not in Paper's
layout (no world generation settings in the overworld's data folder); a listed file other than world_clocks.dat at the
world level; a temporary folder left by an earlier run beside the target; on Windows, a path in the target that would
pass the Windows path limit. level.dat is only read, never edited.

It cannot know where its source came from. That the source is a copy made for it, and not a world a server uses, is the
operator's part. Tested on Minecraft 26.3 only. What it does not carry over is printed after each conversion (REPORT).

    python paper_world_to_vanilla.py <source world folder> <target world folder>
"""

import datetime
import functools
import gzip
import hashlib
import os
import shutil
import stat
import struct
import sys
import zlib
from pathlib import Path

USAGE = "usage: python paper_world_to_vanilla.py <source world folder> <target world folder>"
VERSION = "1"
# 26.3's data version, read from level.dat in a world the Paper 26.3 server made. Any other version is refused.
DATA_VERSION = 5023
OVERWORLD_DATA = Path("dimensions/minecraft/overworld/data/minecraft")
WORLD_DATA = Path("data/minecraft")
WORLD_GEN_SETTINGS = "world_gen_settings.dat"
MARKER = ".hallonia-converted"
# One fixed name beside the target, made with a call that fails if it exists, so a leftover one is seen and refused.
PARTIAL = ".paper-world-to-vanilla.partial"
LOCK = "session.lock"
# The Windows path limit (MAX_PATH, 260) less its closing null.
WINDOWS_PATH_LIMIT = 259
IS_WINDOWS = os.name == "nt"

# The files moved from the overworld's data folder to the world's: Paper's guide's five in the guide's order, then this
# project's one. Each: the file, where the entry comes from, and whether a file already at the world level is expected
# and replaced. Any other file already there is a refusal: not the layout this tool knows.
#
# @platform.paper world-data-layout: Paper keeps the overworld's world-level saved data in that dimension's data folder.
#     dimensions/minecraft/overworld/data/minecraft/ holds the game rules, weather, clocks, world generation settings
#     and scheduled events (Tested on 26.3 with worlds the Paper check server made; the guide names them).
# @platform.neoforge world-data-layout: The game and NeoForge read the world-level saved data from data/minecraft/.
#     That is the world's own data folder, so this tool moves the list there in its copy (Tested on 26.3 by runs made
#     by hand; see the README).
MOVED = (
    ("game_rules.dat", "Paper's guide", False),
    ("scheduled_events.dat", "Paper's guide", False),
    ("wandering_trader.dat", "Paper's guide", False),
    ("weather.dat", "Paper's guide", False),
    (WORLD_GEN_SETTINGS, "Paper's guide", False),
    # This project's addition; the guide does not list it. Paper keeps the overworld's clock (the day time and its
    # pause) here and writes a world-level file of its own beside it, all zero and not paused. Tested on 26.3: without
    # this move the overworld's clock starts from 0 on the NeoForge server and runs, not paused; with it, the clock
    # and its pause carry over.
    ("world_clocks.dat", "this project's addition", True),
)

OTHER_DIMENSIONS = ("the_nether", "the_end")


def dimension_data(dimension, name):
    return f"dimensions/minecraft/{dimension}/data/minecraft/{name}"


# What a conversion does not carry over, what stays where it is, and what the NeoForge server adds: printed after each
# conversion and mirrored in the README. Each entry: its text, its label, and the source paths it names, if any.
REPORT = (
    ("not carried", (
        ("the difficulty: the target server's own setting, which a dedicated server sets from its settings at every"
         " load", "Read; Tested", ()),
        ("the other dimensions' own game rules, weather and clocks: left in place and unchanged (Tested), not read"
         " from there (Read)", "Tested; Read",
         tuple(dimension_data(d, n) for d in OTHER_DIMENSIONS for n in ("game_rules.dat", "weather.dat",
                                                                           "world_clocks.dat"))),
        ("everything under each dimension's data/paper/ (the world's plugin data, Paper's own spawn, game time and"
         " difficulty): left untouched", "Tested",
         tuple(f"dimensions/minecraft/{d}/data/paper/" for d in ("overworld",) + OTHER_DIMENSIONS)),
        ("the \"paper\" data pack's entry: dropped on the first start, with one warning", "Tested", ()),
        ("Paper-only tags in chunks, entities and player files", "Read", ()),
        ("maps made on Paper", "Not examined", ()),
    )),
    ("stays where it is and is read from there", (
        ("each dimension's border (the overworld's came over unmoved)", "Tested",
         tuple(dimension_data(d, "world_border.dat") for d in ("overworld",) + OTHER_DIMENSIONS)),
        ("raids, chunk tickets and the dragon fight (the files are still there after a start: Tested)", "Read",
         tuple(dimension_data(d, n) for d in ("overworld",) + OTHER_DIMENSIONS for n in ("raids.dat",
                                                                                         "chunk_tickets.dat"))
         + (dimension_data("the_end", "ender_dragon_fight.dat"),)),
    )),
    ("what the NeoForge server adds and changes in the converted copy on its first start", (
        ("adds data/neoforge/session_attachments.dat, each dimension's data/neoforge/data_attachments.dat,"
         " syncedconfig/readme.txt, and a default data/minecraft/game_rules.dat when there is none", "Tested", ()),
        ("changes level.dat (and writes level.dat_old), data/minecraft/weather.dat and world_gen_settings.dat, and"
         " each dimension's chunk_tickets.dat and world_border.dat; removes nothing", "Tested", ()),
    )),
)


class Refused(Exception):
    """A one-line refusal, raised before anything is written."""


class SourceChanged(Exception):
    """The source listed differently after the conversion than before it; what was made is already removed."""


def resolved(path):
    """The absolute path with links resolved, case folded on Windows, for comparing places."""
    return os.path.normcase(os.path.realpath(path))


def overlaps(source, target):
    """True when the target is the source, inside it, or holds it."""
    s, t = resolved(source), resolved(target)
    return s == t or t.startswith(s.rstrip(os.sep) + os.sep) or s.startswith(t.rstrip(os.sep) + os.sep)


def is_link(path):
    """A symbolic link, or on Windows any reparse point, a junction included."""
    if os.path.islink(path):
        return True
    attributes = getattr(os.lstat(path), "st_file_attributes", 0)
    return bool(attributes & getattr(stat, "FILE_ATTRIBUTE_REPARSE_POINT", 0))


def holds_a_link(source):
    """True when the source folder, or anything under it, is a link."""
    if is_link(source):
        return True
    for folder, dirs, files in os.walk(source):
        for name in dirs + files:
            if is_link(os.path.join(folder, name)):
                return True
    return False


def lock_is_held(world):
    """True when another process holds the world's session.lock, as a running server does.

    The game takes it with FileChannel.tryLock on session.lock and keeps it while the world is open. This asks for a
    lock that conflicts with that one on a read-only handle and lets it go at once: on Windows a byte-range lock
    (msvcrt), elsewhere a shared POSIX record lock (fcntl), which another process's exclusive lock refuses. Only a
    refused lock counts as held: an error while letting go of the lock it got does not. A file that exists and cannot
    be opened for reading raises PermissionError, a permissions problem the caller words as such. On Linux the lock is
    advisory: a process that does not lock is not seen."""
    path = Path(world) / LOCK
    try:
        handle = open(path, "rb")
    except FileNotFoundError:
        return False
    with handle:
        if IS_WINDOWS:
            import msvcrt
            lock = lambda: msvcrt.locking(handle.fileno(), msvcrt.LK_NBLCK, 1)  # noqa: E731
            unlock = lambda: msvcrt.locking(handle.fileno(), msvcrt.LK_UNLCK, 1)  # noqa: E731
        else:
            import fcntl
            lock = lambda: fcntl.lockf(handle, fcntl.LOCK_SH | fcntl.LOCK_NB)  # noqa: E731
            unlock = lambda: fcntl.lockf(handle, fcntl.LOCK_UN)  # noqa: E731
        try:
            lock()
        except OSError:
            return True
        try:
            unlock()
        except OSError:
            pass  # the lock was got, so no other process holds it; closing the handle lets it go
    return False


def _read_payload(stream, tag, want=None):
    """Reads one NBT payload. In a compound it returns only the value at the path want (or None); everything else is
    read past. Each step on the path is taken only into a compound, and the last only to an int: anything else on the
    path reads None. Enough for level.dat's Data.DataVersion; nothing is kept but that."""
    sizes = {1: 1, 2: 2, 3: 4, 4: 8, 5: 4, 6: 8}
    if tag in sizes:
        raw = stream.read(sizes[tag])
        return struct.unpack(">i", raw)[0] if tag == 3 else None
    if tag in (7, 11, 12):
        count = struct.unpack(">i", stream.read(4))[0]
        stream.read(count * {7: 1, 11: 4, 12: 8}[tag])
        return None
    if tag == 8:
        stream.read(struct.unpack(">H", stream.read(2))[0])
        return None
    if tag == 9:
        inner = stream.read(1)[0]
        for _ in range(struct.unpack(">i", stream.read(4))[0]):
            _read_payload(stream, inner)
        return None
    if tag == 10:
        found = None
        while True:
            inner = stream.read(1)[0]
            if inner == 0:
                return found
            name = stream.read(struct.unpack(">H", stream.read(2))[0]).decode("utf-8", "replace")
            step, _, rest = (want or "").partition("/")
            on_path = bool(want) and name == step and inner == (10 if rest else 3)
            value = _read_payload(stream, inner, rest if on_path and rest else None)
            if on_path:
                found = value
    raise ValueError(f"unknown NBT tag {tag}")


def data_version(level_dat):
    """level.dat's Data.DataVersion, read from the gzip NBT file without changing it; None if it is not there, or if
    the root or Data is not a compound or DataVersion is not an int."""
    with gzip.open(level_dat, "rb") as stream:
        tag = stream.read(1)[0]
        stream.read(struct.unpack(">H", stream.read(2))[0])
        return _read_payload(stream, tag, "Data/DataVersion") if tag == 10 else None


LINK = "link"  # listing() row for a link or junction: recorded, never followed


def listing(world):
    """Every folder and file under the world: relative path to (size, SHA-256); folders, empty ones included, with
    (None, None)."""
    rows = {}
    for folder, dirs, files in os.walk(world):
        dirs.sort()
        rel = Path(folder).relative_to(world).as_posix()
        rows[rel + "/"] = (None, None)
        links = [name for name in dirs if is_link(os.path.join(folder, name))]
        dirs[:] = [name for name in dirs if name not in links]  # os.walk follows a Windows junction; never do
        for name in links:
            rows[f"{rel}/{name}" if rel != "." else name] = (LINK, None)
        for name in sorted(files):
            path = Path(folder) / name
            digest = hashlib.sha256()
            with open(path, "rb") as f:
                for block in iter(lambda: f.read(1 << 20), b""):
                    digest.update(block)
            rows[f"{rel}/{name}" if rel != "." else name] = (path.stat().st_size, digest.hexdigest())
    return rows


def differences(before, after):
    """How many entries changed, were added or were removed."""
    return sum(1 for k in before.keys() | after.keys() if before.get(k) != after.get(k))


def longest_target_path(source, target):
    """The longest path a file of the source would have in the target or in the temporary folder beside it."""
    base = max(len(os.path.abspath(target)), len(os.path.abspath(Path(target).parent / PARTIAL)))
    longest = base
    for folder, dirs, files in os.walk(source):
        for name in dirs + files:
            rel = os.path.relpath(os.path.join(folder, name), source)
            longest = max(longest, base + 1 + len(rel))
    return longest


def refusal(source, target, entries=MOVED, windows=IS_WINDOWS):
    """None when the conversion may go ahead; otherwise its one line. Writes nothing."""
    source, target = Path(source), Path(target)
    if not source.is_dir():
        return f"refused: {source} is not a folder"
    if overlaps(source, target):
        return f"refused: the target {target} is the source, inside it, or holds it"
    if os.path.lexists(target):
        return f"refused: the target {target} already exists"
    if (source / MARKER).exists():
        return f"refused: {source} carries {MARKER}: this tool made it, and it is not in Paper's layout"
    if not (source / "level.dat").is_file():
        return f"refused: {source} has no level.dat"
    if holds_a_link(source):
        return f"refused: {source} holds a symbolic link or junction; copy the world without them first"
    try:
        held = lock_is_held(source)
    except PermissionError:
        return f"refused: {source / LOCK} cannot be opened for reading; check its permissions"
    if held:
        return f"refused: a server holds {source / LOCK}; stop the server first"
    try:
        version = data_version(source / "level.dat")
    except (OSError, EOFError, ValueError, IndexError, struct.error, zlib.error, RecursionError):
        return f"refused: {source / 'level.dat'} could not be read as level data"
    if version != DATA_VERSION:
        return (f"refused: level.dat's data version is {version}, not {DATA_VERSION} (Minecraft 26.3), the only"
                " version this tool is tested on")
    if not (source / OVERWORLD_DATA / WORLD_GEN_SETTINGS).is_file():
        return (f"refused: {source} is not in Paper's layout: no {WORLD_GEN_SETTINGS} in"
                f" {OVERWORLD_DATA.as_posix()}/")
    for name, _, replace in entries:
        if not replace and (source / WORLD_DATA / name).exists():
            return (f"refused: {source} already has {WORLD_DATA.as_posix()}/{name}: not the layout this tool"
                    " knows")
    if os.path.lexists(target.parent / PARTIAL):
        return (f"refused: {target.parent / PARTIAL} is left from an earlier run; delete it, after checking it is"
                " not in use")
    if windows and longest_target_path(source, target) > WINDOWS_PATH_LIMIT:
        return (f"refused: a path in the target would be longer than {WINDOWS_PATH_LIMIT} characters, the Windows"
                " limit; choose a shorter target path")
    return None


def _add_mode_within(partial, path, bits):
    """Adds bits to the mode of path, keeping its other bits, only when path is the temporary folder (resolved,
    partial) or under it. Anything else, the folder the temporary folder is in included, is left as it is."""
    place = resolved(path)
    if place == partial or place.startswith(partial.rstrip(os.sep) + os.sep):
        os.chmod(path, stat.S_IMODE(os.lstat(path).st_mode) | bits)


def _clear_read_only_and_retry(partial, function, path, _):
    """rmtree's error handler for the temporary folder (resolved, partial): makes the entry and the folder it is in
    writable, keeping their other bits, where each is the temporary folder or under it, and tries again. A folder keeps
    its read and search bits, so what is under it can still be listed and removed."""
    folder_bits = stat.S_IRUSR | stat.S_IWUSR | stat.S_IXUSR
    parent = os.path.dirname(path)
    if parent and os.path.isdir(parent):
        _add_mode_within(partial, parent, folder_bits)
    if os.path.lexists(path):
        bits = folder_bits if os.path.isdir(path) and not os.path.islink(path) else stat.S_IWRITE
        _add_mode_within(partial, path, bits)
    function(path)


def remove_partial(partial):
    """Removes the temporary folder this run made, clearing read-only marks in it; nothing else, and changes the mode
    of nothing outside it."""
    if os.path.lexists(partial):
        retry = functools.partial(_clear_read_only_and_retry, resolved(partial))
        handler = {"onexc" if sys.version_info >= (3, 12) else "onerror": retry}
        shutil.rmtree(partial, **handler)


def copy_into(source, partial):
    shutil.copytree(source, partial, dirs_exist_ok=True)


def move_listed(world, entries):
    """In the copy: each listed file moved from the overworld's data folder to the world's. One line per entry."""
    (world / WORLD_DATA).mkdir(parents=True, exist_ok=True)
    lines = []
    for name, came_from, replace in entries:
        old, new = world / OVERWORLD_DATA / name, world / WORLD_DATA / name
        if not old.is_file():
            lines.append(f"  {name} ({came_from}): not in the source")
            continue
        note = ""
        if replace and new.exists():
            note = f", replaced the world-level file ({new.stat().st_size} bytes)"
        os.replace(old, new)
        lines.append(f"  {name} ({came_from}): moved{note}")
    return lines


def write_marker(world, today):
    (world / MARKER).write_text(
        f"Made by paper_world_to_vanilla.py version {VERSION} on {today}, from a copy of a world in Paper's layout,"
        " for the NeoForge server. Do not open this world with a Paper server again.\n", encoding="utf-8")


def report_lines(source):
    """The three lists of REPORT, each entry with its label, and for each file it names whether the source had it."""
    lines = []
    for heading, entries in REPORT:
        lines.append(f"{heading}:")
        for text, label, paths in entries:
            lines.append(f"  - {text} [{label}]")
            for path in paths:
                had = "in the source" if (Path(source) / path).exists() else "not in the source"
                lines.append(f"      {path}: {had}")
    return lines


def convert(source, target, entries=MOVED, today=None):
    """Converts source into a new folder target and returns the report's lines. Raises Refused before anything is
    written, SourceChanged when the second listing differs; on either, and on any other failure, no target is left.
    entries defaults to MOVED; the command line offers no other."""
    source, target = Path(source), Path(target)
    why = refusal(source, target, entries)
    if why:
        raise Refused(why)
    before = listing(source)
    partial = target.parent / PARTIAL
    os.mkdir(partial)
    try:
        copy_into(source, partial)
        moves = move_listed(partial, entries)
        changed = differences(before, listing(source))
        if changed:
            raise SourceChanged(f"failed: the source changed while it was converted: {changed} entries differ; nothing"
                                " was made")
        write_marker(partial, today or datetime.date.today().isoformat())
        # Built before the rename, so a failure here leaves no target either.
        lines = ([f"paper_world_to_vanilla {VERSION}: tested on Minecraft 26.3 (data version {DATA_VERSION}) only",
                  f"source unchanged: {len(before)} entries, the same names, sizes and contents before and after",
                  f"made {target}", f"moved to {WORLD_DATA.as_posix()}/:"] + moves
                 + report_lines(source)
                 + [f"marker: {MARKER} at the world's root; do not open this world with a Paper server again"])
        # Checked again just before: on POSIX a rename onto an empty folder replaces it, and a link counts as there.
        # Between this look and the rename an empty folder made there would still be replaced (TD-32).
        if os.path.lexists(target):
            raise FileExistsError(f"the target {target} appeared while the copy was made")
        os.rename(partial, target)
    except BaseException:
        remove_partial(partial)
        raise
    return lines


def main(args):
    # A path the console cannot encode is printed with a stand-in character rather than ending a finished run in error.
    for stream in (sys.stdout, sys.stderr):
        if hasattr(stream, "reconfigure"):
            stream.reconfigure(errors="replace")
    if len(args) != 2:
        print(USAGE, file=sys.stderr)
        return 2
    try:
        lines = convert(args[0], args[1])
    except (Refused, SourceChanged) as stop:
        print(stop, file=sys.stderr)
        return 1
    except shutil.Error as error:
        failed = error.args[0] if error.args and isinstance(error.args[0], list) else []
        print(f"failed: the copy did not complete ({len(failed)} entries could not be copied); nothing was made",
              file=sys.stderr)
        return 1
    except OSError as error:
        print(f"failed: {' '.join(str(error).split())}; nothing was made", file=sys.stderr)
        return 1
    print("\n".join(lines))
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
