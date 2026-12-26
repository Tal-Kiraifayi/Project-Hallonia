"""Tests for paper_world_to_vanilla.py, over small made-up folder trees; no real world.

What is shown: every refusal comes before anything is written and leaves no target and no temporary folder; the six
files of the list are moved and nothing else changes; a listed file the source lacks is "not in the source"; the world
clocks file replaces Paper's world-level one and says so with its size, while any other listed file already at the world
level is refused; the source's second listing catches a changed, an added and a removed file and an added folder,
naming none; a failure at each step leaves no target; the marker; level.dat is not changed; the report says for each
file it names whether the source had it. The held lock: on Linux and macOS with a POSIX record lock (CI runs it), on
Windows with a byte-range lock and the Windows-only cases (run on a Windows machine).

    python test_paper_world_to_vanilla.py
"""

import collections
import gzip
import os
import shutil
import stat
import struct
import subprocess
import sys
import tempfile
import unittest
import zlib
from pathlib import Path
from unittest import mock

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))
import paper_world_to_vanilla as tool  # noqa: E402  (the path line above has to come first)

OVERWORLD = "dimensions/minecraft/overworld/data/minecraft"
PAPER_CLOCKS = b"paper's world-level clocks, all zero"

# The report's three lists, every heading, entry, label and path written out; a one-element tuple is a path line, whose
# ending ("in the source" or not) the test supplies.
EXPECTED_REPORT = [
    "not carried:",
    "  - the difficulty: the target server's own setting, which a dedicated server sets from its settings at every load"
    " [Read; Tested]",
    "  - the other dimensions' own game rules, weather and clocks: left in place and unchanged (Tested), not read from"
    " there (Read) [Tested; Read]",
    ("dimensions/minecraft/the_nether/data/minecraft/game_rules.dat",),
    ("dimensions/minecraft/the_nether/data/minecraft/weather.dat",),
    ("dimensions/minecraft/the_nether/data/minecraft/world_clocks.dat",),
    ("dimensions/minecraft/the_end/data/minecraft/game_rules.dat",),
    ("dimensions/minecraft/the_end/data/minecraft/weather.dat",),
    ("dimensions/minecraft/the_end/data/minecraft/world_clocks.dat",),
    "  - everything under each dimension's data/paper/ (the world's plugin data, Paper's own spawn, game time and"
    " difficulty): left untouched [Tested]",
    ("dimensions/minecraft/overworld/data/paper/",),
    ("dimensions/minecraft/the_nether/data/paper/",),
    ("dimensions/minecraft/the_end/data/paper/",),
    "  - the \"paper\" data pack's entry: dropped on the first start, with one warning [Tested]",
    "  - Paper-only tags in chunks, entities and player files [Read]",
    "  - maps made on Paper [Not examined]",
    "stays where it is and is read from there:",
    "  - each dimension's border (the overworld's came over unmoved) [Tested]",
    ("dimensions/minecraft/overworld/data/minecraft/world_border.dat",),
    ("dimensions/minecraft/the_nether/data/minecraft/world_border.dat",),
    ("dimensions/minecraft/the_end/data/minecraft/world_border.dat",),
    "  - raids, chunk tickets and the dragon fight (the files are still there after a start: Tested) [Read]",
    ("dimensions/minecraft/overworld/data/minecraft/raids.dat",),
    ("dimensions/minecraft/overworld/data/minecraft/chunk_tickets.dat",),
    ("dimensions/minecraft/the_nether/data/minecraft/raids.dat",),
    ("dimensions/minecraft/the_nether/data/minecraft/chunk_tickets.dat",),
    ("dimensions/minecraft/the_end/data/minecraft/raids.dat",),
    ("dimensions/minecraft/the_end/data/minecraft/chunk_tickets.dat",),
    ("dimensions/minecraft/the_end/data/minecraft/ender_dragon_fight.dat",),
    "what the NeoForge server adds and changes in the converted copy on its first start:",
    "  - adds data/neoforge/session_attachments.dat, each dimension's data/neoforge/data_attachments.dat,"
    " syncedconfig/readme.txt, and a default data/minecraft/game_rules.dat when there is none [Tested]",
    "  - changes level.dat (and writes level.dat_old), data/minecraft/weather.dat and world_gen_settings.dat, and each"
    " dimension's chunk_tickets.dat and world_border.dat; removes nothing [Tested]",
]


def expected_report(had):
    """EXPECTED_REPORT as printed, each path line ending as had(path) says."""
    return [f"      {line[0]}: {'in the source' if had(line[0]) else 'not in the source'}"
            if isinstance(line, tuple) else line for line in EXPECTED_REPORT]


def _named(tag, name, payload):
    raw = name.encode("utf-8")
    return bytes([tag]) + struct.pack(">H", len(raw)) + raw + payload


def _string(text):
    raw = text.encode("utf-8")
    return struct.pack(">H", len(raw)) + raw


def level_dat(version):
    """A made-up level.dat: gzip NBT whose Data.DataVersion comes after a nested compound, a list and a string, and
    whose Data comes after a byte array, so the reader has to read past each."""
    data = (_named(8, "LevelName", _string("made up"))
            + _named(10, "Version", _named(3, "Id", struct.pack(">i", version)) + _named(8, "Name", _string("x")) + b"\0")
            + _named(9, "ServerBrands", bytes([8]) + struct.pack(">i", 1) + _string("made-up"))
            + _named(3, "DataVersion", struct.pack(">i", version)))
    root = _named(7, "Before", struct.pack(">i", 3) + b"abc") + _named(10, "Data", data + b"\0") + b"\0"
    return gzip.compress(_named(10, "", root))


def make_world(world, version=tool.DATA_VERSION, without=()):
    """A world in Paper's layout, as the Paper 26.3 server writes one, with tiny made-up files. without: paths left out."""
    files = {"level.dat": level_dat(version), "session.lock": b"\xe2\x98\x83", "region/r.0.0.mca": b"chunks",
             "data/minecraft/world_clocks.dat": PAPER_CLOCKS, "data/minecraft/scoreboard.dat": b"scores"}
    for name in ("game_rules", "scheduled_events", "weather", "world_gen_settings", "world_clocks", "world_border",
                 "raids", "chunk_tickets"):
        files[f"{OVERWORLD}/{name}.dat"] = f"overworld {name}".encode()
    for dimension in tool.OTHER_DIMENSIONS:
        for name in ("game_rules", "weather", "world_clocks", "world_border", "raids", "chunk_tickets"):
            files[tool.dimension_data(dimension, name + ".dat")] = f"{dimension} {name}".encode()
    files[tool.dimension_data("the_end", "ender_dragon_fight.dat")] = b"dragon"
    for dimension in ("overworld",) + tool.OTHER_DIMENSIONS:
        files[f"dimensions/minecraft/{dimension}/data/paper/metadata.dat"] = b"uuid"
    for path, content in files.items():
        if not any(path.startswith(w) for w in without):
            (world / path).parent.mkdir(parents=True, exist_ok=True)
            (world / path).write_bytes(content)
    (world / "empty folder").mkdir(exist_ok=True)
    return world


class WorldCase(unittest.TestCase):
    def setUp(self):
        self._tmp = tempfile.TemporaryDirectory()
        self.addCleanup(self._tmp.cleanup)
        self.tmp = Path(self._tmp.name)
        self.source = make_world(self.tmp / "source")
        self.target = self.tmp / "converted"
        self.partial = self.tmp / tool.PARTIAL

    def assert_nothing_made(self):
        self.assertFalse(self.target.exists(), "a target was left")
        self.assertFalse(self.partial.exists(), "a temporary folder was left")

    def assert_refused(self, expected, source=None, target=None, **kwargs):
        source, target = source or self.source, target or self.target
        before = tool.listing(source) if source.is_dir() else None
        partial_before = self.partial.exists()
        why = tool.refusal(source, target, **kwargs)
        self.assertIsNotNone(why)
        self.assertTrue(why.startswith("refused: "), why)
        self.assertIn(expected, why)
        self.assertNotIn("\n", why)
        if not kwargs:
            with self.assertRaises(tool.Refused):
                tool.convert(source, target)
        self.assertEqual(self.partial.exists(), partial_before, "the temporary folder was made or removed")
        if before is not None:
            self.assertEqual(tool.listing(source), before)

    def convert(self, **kwargs):
        return tool.convert(self.source, self.target, today="2026-01-02", **kwargs)


class Refusals(WorldCase):
    def test_a_source_that_is_not_a_folder(self):
        self.assert_refused("is not a folder", source=self.tmp / "no such world")

    def test_a_target_that_is_the_source_inside_it_or_holds_it(self):
        self.assert_refused("is the source, inside it, or holds it", target=self.source)
        self.assert_refused("is the source, inside it, or holds it", target=self.source / "region" / "converted")
        self.assert_refused("is the source, inside it, or holds it", target=self.tmp)

    def test_a_target_that_exists(self):
        self.target.mkdir()
        self.assert_refused("already exists")
        self.assertEqual(list(self.target.iterdir()), [])

    def test_a_source_this_tool_made(self):
        (self.source / tool.MARKER).write_text("made by this tool", encoding="utf-8")
        self.assert_refused(f"carries {tool.MARKER}")

    def test_a_source_with_no_level_dat(self):
        (self.source / "level.dat").unlink()
        self.assert_refused("has no level.dat")

    def test_a_level_dat_that_cannot_be_read(self):
        (self.source / "level.dat").write_bytes(b"not gzip at all")
        self.assert_refused("could not be read as level data")

    def test_a_level_dat_with_a_good_gzip_header_and_a_corrupt_body(self):
        good = level_dat(tool.DATA_VERSION)
        middle = len(good) // 2
        (self.source / "level.dat").write_bytes(good[:middle] + bytes(b ^ 0xFF for b in good[middle:middle + 8])
                                                 + good[middle + 8:])
        self.assert_refused("could not be read as level data")

    def test_a_deflate_error_or_too_deep_a_nesting_is_a_refusal(self):
        for raised in (zlib.error("made-up corrupt stream"), RecursionError("made-up nesting")):
            with self.subTest(raised=type(raised).__name__), \
                    mock.patch.object(tool, "data_version", side_effect=raised):
                self.assertIn("could not be read as level data", tool.refusal(self.source, self.target))

    def test_a_lock_file_that_cannot_be_opened_is_a_permissions_refusal(self):
        real_open = open

        def refuse_the_lock(path, *args, **kwargs):
            if Path(path).name == tool.LOCK:
                raise PermissionError("made-up: no read permission")
            return real_open(path, *args, **kwargs)

        with mock.patch.object(tool, "open", refuse_the_lock, create=True):
            why = tool.refusal(self.source, self.target)
        self.assertIn("cannot be opened for reading; check its permissions", why)
        self.assertNotIn("server", why)

    def test_an_error_letting_go_of_the_probe_lock_is_not_held(self):
        if os.name == "nt":
            import msvcrt as locks
            name, real = "locking", locks.locking
        else:
            import fcntl as locks
            name, real = "lockf", locks.lockf
        calls = []

        def lock_then_fail_to_unlock(*args):
            calls.append(args)
            if len(calls) == 2:
                raise OSError("made-up unlock failure")
            return real(*args)

        with mock.patch.object(locks, name, lock_then_fail_to_unlock):
            self.assertFalse(tool.lock_is_held(self.source))
        self.assertEqual(len(calls), 2)

    @unittest.skipIf(os.name == "nt", "symbolic links need a privilege on Windows")
    def test_a_target_that_is_a_dangling_link(self):
        os.symlink(self.tmp / "nowhere", self.target)
        self.assert_refused("already exists")
        self.assertTrue(os.path.islink(self.target))

    def test_another_data_version(self):
        (self.source / "level.dat").write_bytes(level_dat(tool.DATA_VERSION - 1))
        self.assert_refused(f"data version is {tool.DATA_VERSION - 1}, not 5023")

    def test_a_version_not_at_data_dataversion_in_compounds_is_refused(self):
        version = struct.pack(">i", tool.DATA_VERSION)
        for shape, payload in (
                ("an int at the root", _named(3, "", version)),
                ("an int named Data", _named(10, "", _named(3, "Data", version) + b"\0")),
                ("a long named DataVersion", _named(10, "", _named(10, "Data", _named(4, "DataVersion",
                                                                                   struct.pack(">q", 5023)) + b"\0")
                                                    + b"\0")),
                ("a string named DataVersion", _named(10, "", _named(10, "Data", _named(8, "DataVersion",
                                                                                     _string("5023")) + b"\0")
                                                      + b"\0"))):
            with self.subTest(shape=shape):
                (self.source / "level.dat").write_bytes(gzip.compress(payload))
                self.assertIsNone(tool.data_version(self.source / "level.dat"))
                self.assert_refused("data version is None, not 5023")

    def test_the_data_version_literal_is_26_3s(self):
        self.assertEqual(tool.DATA_VERSION, 5023)
        self.assertEqual(tool.data_version(self.source / "level.dat"), 5023)

    def test_no_world_generation_settings_in_the_overworld(self):
        (self.source / OVERWORLD / "world_gen_settings.dat").unlink()
        self.assert_refused("not in Paper's layout")

    def test_a_listed_file_other_than_the_clocks_already_at_the_world_level(self):
        for name, _, replace in tool.MOVED:
            if replace:
                continue
            with self.subTest(name=name):
                existing = self.source / "data/minecraft" / name
                existing.write_bytes(b"already here")
                self.assert_refused(f"already has data/minecraft/{name}")
                existing.unlink()

    def test_a_temporary_folder_left_by_an_earlier_run(self):
        self.partial.mkdir()
        (self.partial / "left").write_bytes(b"x")
        self.assert_refused("left from an earlier run")
        self.assertTrue((self.partial / "left").exists(), "the leftover folder is not this run's to remove")
        self.assertFalse(self.target.exists())

    def test_a_path_past_the_windows_limit_on_windows(self):
        # A long target name, never made: only the length of the paths the copy would have is asked.
        target = self.tmp / ("t" * 230)
        self.assertIn("Windows limit", tool.refusal(self.source, target, windows=True))
        self.assertIsNone(tool.refusal(self.source, target, windows=False))
        self.assertIsNone(tool.refusal(self.source, self.target, windows=True))

    def test_a_path_of_259_characters_in_the_target_passes_and_one_of_260_is_refused_on_windows(self):
        """paper_world_to_vanilla.py:53: "The Windows path limit (MAX_PATH, 260) less its closing null", so 259
        characters pass and 260 do not. The longest entry of the made-up source is worked out here by walking it; the
        target's name is made as long as that makes the longest path in the target exactly 259, then 260."""
        longest = max(len(os.path.relpath(os.path.join(folder, name), self.source))
                      for folder, dirs, files in os.walk(self.source) for name in dirs + files)
        # Two separators: one before the target's name, one before the entry.
        room = 259 - len(os.path.abspath(self.tmp)) - 1 - 1 - longest
        self.assertGreater(room, len(tool.PARTIAL), "the target's own path has to be the longer one")
        self.assertIsNone(tool.refusal(self.source, self.tmp / ("t" * room), windows=True))
        self.assertIn("Windows limit", tool.refusal(self.source, self.tmp / ("t" * (room + 1)), windows=True))

    @unittest.skipIf(os.name == "nt", "symbolic links need a privilege on Windows; the junction case is WindowsOnly's")
    def test_a_symbolic_link_anywhere_in_the_source(self):
        os.symlink(self.tmp, self.source / "region" / "elsewhere")
        self.assert_refused("symbolic link or junction")

    def test_the_command_line(self):
        script = str(HERE / "paper_world_to_vanilla.py")
        usage = subprocess.run([sys.executable, "-B", script], capture_output=True, text=True, timeout=60)
        self.assertEqual((usage.returncode, usage.stderr.strip()), (2, tool.USAGE))
        self.target.mkdir()
        refused = subprocess.run([sys.executable, "-B", script, str(self.source), str(self.target)],
                                 capture_output=True, text=True, timeout=60)
        self.assertEqual(refused.returncode, 1)
        self.assertEqual(refused.stdout, "")
        self.assertEqual(len(refused.stderr.strip().splitlines()), 1)
        self.assertTrue(refused.stderr.startswith("refused: "), refused.stderr)


class Conversion(WorldCase):
    def test_the_list_is_moved_and_nothing_else_changes(self):
        before = tool.listing(self.source)
        self.convert()
        after = tool.listing(self.target)
        expected = dict(before)
        for name, _, _ in tool.MOVED:
            old = f"{OVERWORLD}/{name}"
            if old in expected:
                expected[f"data/minecraft/{name}"] = expected.pop(old)
        self.assertEqual({k: v for k, v in after.items() if k != tool.MARKER}, expected)
        self.assertIn(tool.MARKER, after)
        self.assertEqual(tool.listing(self.source), before)
        self.assertEqual([name for name, _, _ in tool.MOVED],
                         ["game_rules.dat", "scheduled_events.dat", "wandering_trader.dat", "weather.dat",
                          "world_gen_settings.dat", "world_clocks.dat"])

    def test_a_listed_file_the_source_lacks_is_not_in_the_source(self):
        lines = self.convert()
        self.assertIn("  wandering_trader.dat (Paper's guide): not in the source", lines)
        self.assertIn("  game_rules.dat (Paper's guide): moved", lines)

    def test_the_clocks_replace_papers_world_level_file_and_say_so(self):
        lines = self.convert()
        self.assertIn(f"  world_clocks.dat (this project's addition): moved, replaced the world-level file"
                      f" ({len(PAPER_CLOCKS)} bytes)", lines)
        self.assertEqual((self.target / "data/minecraft/world_clocks.dat").read_bytes(), b"overworld world_clocks")

    def test_the_clocks_with_no_world_level_file_are_moved(self):
        (self.source / "data/minecraft/world_clocks.dat").unlink()
        self.assertIn("  world_clocks.dat (this project's addition): moved", self.convert())

    def test_the_marker_holds_the_version_and_date_and_no_path(self):
        self.convert()
        text = (self.target / tool.MARKER).read_text(encoding="utf-8")
        self.assertIn(f"version {tool.VERSION} on 2026-01-02", text)
        for path in (self.source, self.target, self.tmp):
            self.assertNotIn(str(path), text)
            self.assertNotIn(path.name, text)

    def test_level_dat_is_not_changed(self):
        self.convert()
        self.assertEqual((self.target / "level.dat").read_bytes(), (self.source / "level.dat").read_bytes())

    def test_the_report_says_source_unchanged_and_the_version(self):
        lines = self.convert()
        self.assertEqual(lines[0], "paper_world_to_vanilla 1: tested on Minecraft 26.3 (data version 5023) only")
        self.assertEqual(lines[1], f"source unchanged: {len(tool.listing(self.source))} entries, the same names, sizes"
                                   " and contents before and after")

    @staticmethod
    def report_part(lines):
        """The three lists: from their first heading to the marker line."""
        start = lines.index("not carried:")
        return lines[start:next(i for i, line in enumerate(lines) if line.startswith("marker: "))]

    def test_the_report_says_for_each_file_whether_the_source_had_it(self):
        self.assertEqual(self.report_part(self.convert()), expected_report(lambda path: True))
        named = [line for line in EXPECTED_REPORT if isinstance(line, tuple)]
        self.assertEqual(len(named), 19)
        lacking = make_world(self.tmp / "lacking", without=[path for (path,) in named if OVERWORLD not in path])
        lacked = tool.convert(lacking, self.tmp / "lacking converted")
        self.assertEqual(self.report_part(lacked), expected_report(lambda path: OVERWORLD in path))

    def test_the_command_line_prints_the_report(self):
        done = subprocess.run([sys.executable, "-B", str(HERE / "paper_world_to_vanilla.py"), str(self.source),
                               str(self.target)], capture_output=True, text=True, timeout=60)
        self.assertEqual((done.returncode, done.stderr), (0, ""))
        self.assertIn("source unchanged: ", done.stdout)
        self.assertTrue((self.target / "data/minecraft/game_rules.dat").is_file())

    def test_a_path_the_console_cannot_encode_still_ends_well(self):
        target = self.tmp / "verwandelt-ü世"
        done = subprocess.run([sys.executable, "-B", str(HERE / "paper_world_to_vanilla.py"), str(self.source),
                               str(target)], capture_output=True, timeout=60,
                              env={**os.environ, "PYTHONIOENCODING": "ascii", "PYTHONUTF8": "0"})
        self.assertEqual((done.returncode, done.stderr), (0, b""))
        self.assertIn(b"made ", done.stdout)
        self.assertTrue((target / tool.MARKER).is_file())

    def test_the_platform_pair_is_well_formed_in_the_collectors_format(self):
        sys.path.insert(0, str(HERE.parent))
        import platform_notes  # the collector itself, spikes/platform_notes.py, which CI also runs on this script
        notes, malformed = collections.defaultdict(lambda: collections.defaultdict(list)), []
        platform_notes.parse((HERE / "paper_world_to_vanilla.py").read_text(encoding="utf-8").splitlines(),
                             "paper_world_to_vanilla.py", notes, malformed)
        self.assertEqual(malformed, [])
        self.assertEqual(sorted(notes), ["world-data-layout"])
        self.assertEqual(sorted(side for side, items in notes["world-data-layout"].items() if items),
                         ["neoforge", "paper"])
        self.assertEqual(platform_notes.one_sided_topics(notes), [])


class SourceChecked(WorldCase):
    """The second listing, taken after the moves and before the final move, catches what changed in the source."""

    def converted_while(self, change):
        real = tool.move_listed

        def move_and_change(world, entries):
            change()
            return real(world, entries)

        with mock.patch.object(tool, "move_listed", move_and_change):
            with self.assertRaises(tool.SourceChanged) as caught:
                self.convert()
        self.assert_nothing_made()
        return str(caught.exception)

    def assert_counted(self, message, count, name):
        self.assertIn(f"{count} entries differ", message)
        self.assertNotIn(name, message)

    def test_a_changed_file(self):
        self.assert_counted(self.converted_while(lambda: (self.source / "region/r.0.0.mca").write_bytes(b"chunkz")),
                            1, "r.0.0.mca")

    def test_an_added_file(self):
        self.assert_counted(self.converted_while(lambda: (self.source / "region/r.1.0.mca").write_bytes(b"new")),
                            1, "r.1.0.mca")

    def test_a_removed_file(self):
        self.assert_counted(self.converted_while(lambda: (self.source / "region/r.0.0.mca").unlink()), 1, "r.0.0.mca")

    def test_an_added_empty_folder(self):
        self.assert_counted(self.converted_while(lambda: (self.source / "poi").mkdir()), 1, "poi")


class AllOrNothing(WorldCase):
    """A failure at each step leaves no target and no temporary folder, and the source as it was."""

    def fails_at(self, patcher):
        before = tool.listing(self.source)
        with patcher, self.assertRaises(OSError):
            self.convert()
        self.assert_nothing_made()
        self.assertEqual(tool.listing(self.source), before)

    def test_each_step(self):
        real_listing = tool.listing
        calls = []

        def second_listing_fails(world):
            calls.append(world)
            if len(calls) == 2:
                raise OSError("made-up failure")
            return real_listing(world)

        steps = {
            "copy": mock.patch.object(tool, "copy_into", side_effect=OSError("made-up failure")),
            "move": mock.patch.object(tool, "move_listed", side_effect=OSError("made-up failure")),
            "second listing": mock.patch.object(tool, "listing", second_listing_fails),
            "marker": mock.patch.object(tool, "write_marker", side_effect=OSError("made-up failure")),
            "final move": mock.patch.object(tool.os, "rename", side_effect=OSError("made-up failure")),
        }
        for step, patcher in steps.items():
            with self.subTest(step=step):
                self.fails_at(patcher)

    def test_a_failure_building_the_report_leaves_no_target(self):
        self.fails_at(mock.patch.object(tool, "report_lines", side_effect=OSError("made-up failure")))

    def test_a_target_that_appears_during_the_copy_is_left_alone(self):
        real_marker = tool.write_marker

        def marker_then_someone_makes_the_target(world, today):
            real_marker(world, today)
            self.target.mkdir()

        with mock.patch.object(tool, "write_marker", marker_then_someone_makes_the_target), \
                self.assertRaisesRegex(FileExistsError, "appeared while the copy was made"):
            self.convert()
        self.assertEqual(list(self.target.iterdir()), [])
        self.assertFalse(self.partial.exists())

    def make_read_only_folder(self, folder):
        """A folder that can be listed and entered but not written, with a read-only file in it."""
        os.chmod(folder / "r.0.0.mca", stat.S_IREAD)
        os.chmod(folder, stat.S_IREAD | stat.S_IEXEC)
        self.addCleanup(os.chmod, folder / "r.0.0.mca", stat.S_IREAD | stat.S_IWRITE)
        self.addCleanup(os.chmod, folder, stat.S_IRWXU)

    def test_a_read_only_folder_does_not_stop_the_clean_up(self):
        # First that the fixture bites on this system: a plain rmtree, with no handler, is stopped by such a folder.
        # A handler that sets only the write bit passes here on Windows, where chmod sets only the read-only
        # attribute, and fails on POSIX, where it drops the folder's read and search bits.
        bite = self.tmp / "bite"
        (bite / "region").mkdir(parents=True)
        (bite / "region" / "r.0.0.mca").write_bytes(b"x")
        self.make_read_only_folder(bite / "region")
        with self.assertRaises(PermissionError):
            shutil.rmtree(bite)
        # The copy of a read-only folder is read-only too (copytree copies the mode); the clean-up still removes it.
        self.make_read_only_folder(self.source / "region")
        self.fails_at(mock.patch.object(tool, "write_marker", side_effect=OSError("made-up failure")))
        self.assertTrue(os.access(self.source / "region", os.R_OK | os.X_OK))

    @unittest.skipIf(os.name == "nt", "on Windows a folder's read-only attribute does not stop removing what is in"
                                      " it, so the clean-up's retry never reaches the temporary folder this way")
    def test_the_clean_up_never_changes_the_folder_the_temporary_folder_is_in(self):
        # The temporary folder, with a read-only file in it, in a folder the tool did not make. Its mode is set after
        # the temporary folder is made, so removing the temporary folder itself fails and the retry reaches it.
        holder = self.tmp / "holder"
        partial = holder / tool.PARTIAL
        (partial / "region").mkdir(parents=True)
        (partial / "region" / "r.0.0.mca").write_bytes(b"x")
        os.chmod(partial / "region" / "r.0.0.mca", stat.S_IREAD)
        os.chmod(partial / "region", stat.S_IREAD | stat.S_IEXEC)
        (holder / "beside").mkdir()
        os.chmod(holder, 0o555)
        self.addCleanup(os.chmod, holder, stat.S_IRWXU)
        # First that the fixture bites on this system: the folder's mode stops removing a folder from it.
        with self.assertRaises(PermissionError):
            os.rmdir(holder / "beside")
        try:
            tool.remove_partial(partial)
        except PermissionError:
            pass  # The temporary folder cannot leave a folder whose mode forbids it; that folder is not the tool's.
        self.assertEqual(stat.S_IMODE(os.lstat(holder).st_mode), 0o555, "the clean-up changed a folder it did not make")
        self.assertFalse((partial / "region").exists(), "what is under the temporary folder was not removed")

    def test_the_command_line_says_failed_in_one_line(self):
        with mock.patch.object(tool, "copy_into", side_effect=OSError("made-up failure")), \
                mock.patch("sys.stderr") as stderr:
            self.assertEqual(tool.main([str(self.source), str(self.target)]), 1)
        written = "".join(call.args[0] for call in stderr.write.call_args_list)
        self.assertTrue(written.startswith("failed: made-up failure; nothing was made"), written)
        self.assert_nothing_made()

    def test_a_copy_error_is_one_line(self):
        many = shutil.Error([("a", "b", "made-up\nreason"), ("c", "d", "another\nreason")])
        with mock.patch.object(tool, "copy_into", side_effect=many), mock.patch("sys.stderr") as stderr:
            self.assertEqual(tool.main([str(self.source), str(self.target)]), 1)
        written = "".join(call.args[0] for call in stderr.write.call_args_list)
        self.assertEqual(written, "failed: the copy did not complete (2 entries could not be copied); nothing was"
                                  " made\n")
        self.assert_nothing_made()


HOLD_POSIX = ("import fcntl, sys, time\nf = open(sys.argv[1], 'r+b')\nfcntl.lockf(f, fcntl.LOCK_EX)\n"
              "print('ready', flush=True)\ntime.sleep(120)\n")
HOLD_WINDOWS = ("import msvcrt, sys, time\nf = open(sys.argv[1], 'r+b')\nmsvcrt.locking(f.fileno(), msvcrt.LK_NBLCK, 1)\n"
                "print('ready', flush=True)\ntime.sleep(120)\n")


class HeldLock(WorldCase):
    """Another process holds session.lock, as a running server does; the probe sees it, and nothing once it ends."""

    def check_held_by(self, holder):
        self.assertFalse(tool.lock_is_held(self.source))
        child = subprocess.Popen([sys.executable, "-c", holder, str(self.source / "session.lock")],
                                 stdout=subprocess.PIPE, text=True)
        try:
            self.assertEqual(child.stdout.readline().strip(), "ready")
            self.assertTrue(tool.lock_is_held(self.source))
            # Not assert_refused: its listing would read the locked file, which Windows refuses while it is held.
            self.assertIn("stop the server first", tool.refusal(self.source, self.target))
            with self.assertRaises(tool.Refused):
                self.convert()
            self.assert_nothing_made()
        finally:
            child.kill()
            child.wait(timeout=60)
            child.stdout.close()
        self.assertFalse(tool.lock_is_held(self.source))

    def test_no_lock_file_is_not_held(self):
        (self.source / "session.lock").unlink()
        self.assertFalse(tool.lock_is_held(self.source))

    @unittest.skipIf(os.name == "nt", "the POSIX probe; the Windows probe is WindowsOnly's")
    def test_a_posix_record_lock_held_by_another_process(self):
        self.check_held_by(HOLD_POSIX)


@unittest.skipUnless(os.name == "nt", "Windows only: run on a Windows machine")
class WindowsOnly(WorldCase):
    def test_a_byte_range_lock_held_by_another_process(self):
        HeldLock.check_held_by(self, HOLD_WINDOWS)

    def test_the_target_compared_case_folded(self):
        self.assert_refused("is the source, inside it, or holds it", target=Path(str(self.source).upper()))

    def test_a_junction_anywhere_in_the_source(self):
        junction = self.source / "region" / "elsewhere"
        made = subprocess.run(["cmd", "/c", "mklink", "/J", str(junction), str(self.tmp)], capture_output=True,
                              timeout=60)
        self.assertEqual(made.returncode, 0, made.stderr)
        self.addCleanup(os.rmdir, junction)
        self.assertTrue(tool.is_link(junction))
        self.assert_refused("symbolic link or junction")

    def test_the_tool_itself_refuses_a_looping_junction_and_never_follows_it(self):
        junction = self.source / "region" / "elsewhere"
        made = subprocess.run(["cmd", "/c", "mklink", "/J", str(junction), str(self.tmp)], capture_output=True,
                              timeout=60)
        self.assertEqual(made.returncode, 0, made.stderr)
        self.addCleanup(os.rmdir, junction)
        self.assertIn("holds a symbolic link or junction", tool.refusal(self.source, self.target))
        rows = tool.listing(self.source)
        self.assertEqual(rows["region/elsewhere"], (tool.LINK, None))
        self.assertFalse([name for name in rows if name.startswith("region/elsewhere/")], "the listing followed it")

    def test_a_target_that_is_a_dangling_junction(self):
        gone = self.tmp / "gone"
        gone.mkdir()
        made = subprocess.run(["cmd", "/c", "mklink", "/J", str(self.target), str(gone)], capture_output=True,
                              timeout=60)
        self.assertEqual(made.returncode, 0, made.stderr)
        gone.rmdir()
        self.addCleanup(os.rmdir, self.target)
        self.assertFalse(self.target.exists())
        self.assert_refused("already exists")
        self.assertTrue(tool.is_link(self.target))

    def test_the_path_limit_is_asked_by_default(self):
        self.assert_refused("Windows limit", target=self.tmp / ("t" * 230))


if __name__ == "__main__":
    unittest.main(verbosity=2)
