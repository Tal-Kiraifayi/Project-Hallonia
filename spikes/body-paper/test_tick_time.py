"""Tests for the tick time measurement: the percentile, what throws a reading away, the limit, the order of the blocks,
the table, and whole plans run, broken off and picked up again against a stand-in for the server. No Minecraft server.

    python test_tick_time.py
"""

import contextlib
import io
import re
import sys
import tempfile
import unittest
from dataclasses import replace
from pathlib import Path
from unittest import mock

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))
import tick_time  # noqa: E402  (the path line above has to come first)
import tick_time_results as results  # noqa: E402

JAVA = HERE / "src/headless/java/dev/hallonia/spike/paper"
SHORT = results.Lengths(empty_warm_up=20, baseline=40, warm_up=40, measured=100, empty_settle=20)
NO_LIMIT = results.Limit(None, None)
A_SECOND = results.Second(living=200, after_the_companion=0, hurt=0, machine_load=5.0, server_load=2.0,
                          companion_moved=0.0, server_average_ms=3.5, own_work_ms=1.0)

# Plays the server and the plugin in it: adds one kind's reading to the block's file and ends by itself. Its last
# argument says how it behaves.
STAND_IN = '''
import sys
from pathlib import Path
kind, planned, file, how = sys.argv[1:]
print("[00:00:00 INFO]: Done (1.234s)! For help, type \\"help\\"", flush=True)
if how == "never ends" or how == "is asked to stop":
    if how == "is asked to stop":
        (Path(file).parent / "stop-asked").touch()
    told = sys.stdin.readline().strip()
    (Path(file).parent / "server-was-told.txt").write_text(told, encoding="utf-8")
    sys.exit()
living = 199 if how == "loses a zombie" else 200
other_load = 50.0 if how == "busy machine" else 1.0
number = 60
with open(file, "a", encoding="utf-8", newline="\\n") as block:
    def write(*cells):
        block.write("\\t".join(map(str, cells)) + "\\n")
    if how != "dies before its reading":
        write("server", kind, "a server", "a plugin")
        for each in planned.split(","):
            phase, ticks = each.split(":")
            crowd = phase in ("WARM_UP", "MEASURED")
            for tick in range(1, int(ticks) + 1):
                number += 1
                write("tick", phase, number, 0.1)
                if tick % 20 == 0:
                    after = 200 if crowd and kind in ("SEEN_WITH", "SEEN_BY_HAND") else 0
                    write("second", phase, number, living if crowd else 0, after, 0, 2.0 + other_load, 2.0, 0.0, 1.1,
                          1.0)
        if how == "dies in its reading":
            block.write("tick\\tMEAS")
        else:
            write("end", kind)
'''


def reading(kind, lengths=SHORT, first=True, last=True):
    """A reading that holds."""
    made = results.Reading(kind, ["a server"])
    made.ended = True
    number = 100
    for phase, ticks in results.phases(lengths, first, last):
        for _ in range(ticks):
            number += 1
            made.add_tick(phase, number, 0.5)
        crowd = phase in results.WITH_THE_CROWD
        made.seconds[phase] = [a_second(living=200 if crowd else 0,
                                        after_the_companion=made.kind.with_a_target if crowd else 0)
                               for _ in range(ticks // 20)]
    return made


def a_second(**changed):
    return replace(A_SECOND, **changed)


class SameNamesTest(unittest.TestCase):
    """The plugin and the script are two programs that meet in a file: what they call things has to be one."""

    def names(self, enum):
        source = (JAVA / "TickTimeRun.java").read_text(encoding="utf-8")
        body = re.search(rf"enum {enum} \{{(.*?);", source, re.DOTALL).group(1)
        return re.findall(r"([A-Z_]+)\(", body)

    def test_the_kinds_are_the_plugins(self):
        self.assertEqual(self.names("Kind"), list(results.KINDS))

    def test_the_phases_are_the_plugins(self):
        planned = [phase for phase, _ in results.phases(SHORT, first=True, last=True)]
        self.assertEqual(self.names("Phase"), planned)

    def test_the_crowd_is_as_large_as_the_plugins(self):
        source = (JAVA / "CrowdScene.java").read_text(encoding="utf-8")
        self.assertIn(f"int CROWD = {results.CROWD};", source)


class PercentileTest(unittest.TestCase):
    def test_of_6000_the_95th_is_number_5700_in_order(self):
        self.assertEqual(results.percentile(list(range(6000, 0, -1)), 95), 5700)

    def test_it_is_always_one_of_the_values(self):
        for values, expected in (([7.0], 7.0), ([1.0, 2.0], 2.0), (list(range(1, 21)), 19), (list(range(1, 22)), 20)):
            with self.subTest(values=len(values)):
                self.assertEqual(results.percentile(values, 95), expected)


class PlanTest(unittest.TestCase):
    def test_the_set_is_a_and_b_in_turn_with_the_order_inside_turned(self):
        numbers = [(block.letter, [results.KINDS[kind].number for kind in block.kinds])
                   for block in results.set_of_blocks()]
        self.assertEqual(numbers, [("A", [1, 3, 2]), ("B", [4, 5]), ("A", [3, 2, 1]), ("B", [5, 4]), ("A", [2, 1, 3]),
                                   ("B", [4, 5])])

    def test_the_baselines_are_in_the_first_server_before_the_crowd_and_in_the_last_after_it(self):
        block = results.Block(1, "A", ("SEEN_WITH", "SEEN_BY_HAND", "SEEN_WITHOUT"))
        before = [("EMPTY_WARM_UP", 20), ("BASELINE_BEFORE", 40)]
        crowd = [("WARM_UP", 40), ("MEASURED", 100)]
        after = [("EMPTY_SETTLE", 20), ("BASELINE_AFTER", 40)]
        self.assertEqual([results.phases_of(block, kind, SHORT) for kind in block.kinds],
                         [before + crowd, crowd, crowd + after])
        alone = results.Block(1, "D", ("SEEN_WITH",))
        self.assertEqual(results.phases_of(alone, "SEEN_WITH", SHORT), before + crowd + after)

    def test_the_lengths_of_the_set(self):
        self.assertEqual((tick_time.FULL.warm_up, tick_time.FULL.measured, tick_time.FULL.baseline), (2400, 6000, 1200))

    def test_the_command_gives_the_server_its_world_its_memory_and_the_plugin_its_three_properties(self):
        block = results.Block(1, "B", ("BOXED_WITH", "BOXED_WITHOUT"))
        command = tick_time.server_command("java", Path("server/paper-1.jar"), block, "BOXED_WITH", SHORT,
                                           Path("block.tsv"))
        self.assertEqual(command[command.index("--world") + 1], tick_time.WORLD)
        self.assertTrue(tick_time.WORLD.startswith("demo"))  # copy-server.sh leaves what begins so behind.
        for option in ("-Xms2G", "-Xmx2G", "-Dhallonia.spike.mode=measure", "-Dhallonia.measure.kind=BOXED_WITH",
                       "-Dhallonia.measure.phases=EMPTY_WARM_UP:20,BASELINE_BEFORE:40,WARM_UP:40,MEASURED:100",
                       "-Dhallonia.measure.file=block.tsv"):
            self.assertIn(option, command)


class GuardsTest(unittest.TestCase):
    PLANNED = results.phases(SHORT, first=True, last=True)

    def broken(self, made):
        return results.broken_guards(made, self.PLANNED)

    def test_a_reading_that_holds_is_kept_whatever_its_kind(self):
        for kind in results.KINDS:
            with self.subTest(kind=kind):
                self.assertEqual(self.broken(reading(kind)), [])

    def test_a_reading_without_its_end_is_thrown_away(self):
        made = reading("SEEN_WITH")
        made.ended = False
        self.assertIn("ended before", self.broken(made)[0])

    def test_a_missing_or_a_doubled_tick_number_spoils_it(self):
        for wrong in (150, 152):
            with self.subTest(wrong=wrong):
                made = reading("SEEN_WITH")
                made.numbers[50] = wrong
                self.assertEqual(self.broken(made), ["a tick is missing or doubled"])

    def test_a_phase_of_another_length_spoils_it(self):
        made = reading("SEEN_WITH")
        made.ticks["MEASURED"].pop()
        self.assertEqual(self.broken(made), ["MEASURED has 99 ticks, not 100"])

    def test_one_zombie_less_at_any_second_spoils_it_the_warm_up_too(self):
        for phase in results.WITH_THE_CROWD:
            with self.subTest(phase=phase):
                made = reading("BOXED_WITH")
                made.seconds[phase][1] = a_second(living=199)
                self.assertEqual(self.broken(made), ["199 zombies living at the fewest, not 200"])

    def test_a_hurt_zombie_spoils_it(self):
        made = reading("BOXED_WITH")
        made.seconds["MEASURED"][0] = a_second(hurt=1)
        self.assertEqual(self.broken(made), ["a zombie was hurt"])

    def test_where_all_have_a_target_one_without_spoils_it_once_settled_and_not_before(self):
        for kind in ("SEEN_WITH", "SEEN_BY_HAND"):
            with self.subTest(kind=kind):
                made = reading(kind)
                made.seconds["WARM_UP"][0] = a_second(after_the_companion=3)
                self.assertEqual(self.broken(made), [])
                made.seconds["MEASURED"][4] = a_second(after_the_companion=199)
                self.assertEqual(self.broken(made), ["199 to 200 zombies after the companion, not 200"])

    def test_where_none_has_a_target_one_with_spoils_it_from_the_start(self):
        for kind in ("SEEN_WITHOUT", "BOXED_WITH", "BOXED_WITHOUT"):
            for phase in results.WITH_THE_CROWD:
                with self.subTest(kind=kind, phase=phase):
                    made = reading(kind)
                    made.seconds[phase][0] = a_second(after_the_companion=1)
                    self.assertEqual(self.broken(made), ["0 to 1 zombies after the companion, not 0"])

    def test_a_processor_load_that_could_not_be_read_spoils_it(self):
        for wrong in (dict(machine_load=-100.0), dict(server_load=-100.0), dict(machine_load=float("nan"))):
            with self.subTest(wrong=wrong):
                made = reading("SEEN_WITH")
                made.seconds["BASELINE_BEFORE"][0] = a_second(**wrong)
                self.assertEqual(self.broken(made), ["the processor load could not be read at every second"])

    def test_a_reading_with_nothing_counted_is_thrown_away(self):
        made = reading("BOXED_WITH")
        del made.seconds["MEASURED"]
        self.assertEqual(self.broken(made), ["nothing was counted while it was measured"])


class LimitTest(unittest.TestCase):
    LIMIT = results.Limit(baseline_ms=0.3, other_load_percent=10)

    def over(self, tick_ms, other_load, limit=LIMIT):
        return results.over_the_limit([results.Baseline("BASELINE_AFTER", tick_ms, other_load)], limit)

    def test_at_the_limit_is_not_over_it(self):
        self.assertEqual(self.over(0.3, 10), [])

    def test_over_either_number_is_over(self):
        self.assertEqual(self.over(0.31, 10), ["BASELINE_AFTER tick time 0.310 ms, over 0.3"])
        self.assertEqual(self.over(0.3, 10.1), ["BASELINE_AFTER other load 10.1 %, over 10"])

    def test_without_a_limit_nothing_is_over(self):
        self.assertEqual(self.over(99, 99, NO_LIMIT), [])

    def test_half_a_limit_is_none(self):
        self.assertFalse(results.Limit(0.3, None).is_set())
        self.assertFalse(results.Limit(None, 10).is_set())
        self.assertTrue(self.LIMIT.is_set())

    def test_a_readings_baselines_are_means_and_the_other_load_is_without_the_servers_own(self):
        made = reading("SEEN_WITH")
        made.ticks["BASELINE_AFTER"] = [1.0, 2.0]
        before, after = results.baselines(made)
        self.assertEqual((before.tick_ms, before.other_load_percent), (0.5, 3.0))
        self.assertEqual((after.phase, after.tick_ms), ("BASELINE_AFTER", 1.5))
        self.assertEqual(results.baselines(reading("SEEN_WITH", first=False, last=False)), [])


class BlockFileTest(unittest.TestCase):
    def test_a_last_line_cut_off_is_left_out(self):
        text = ("block\t3\t1\tA\tSEEN_WITH\nserver\tSEEN_WITH\ta server\n"
                "tick\tMEASURED\t7\t0.5\ntick\tMEASURED\t8\t0.")
        self.assertEqual(results.BlockFile(text).readings[0].numbers, [7])
        self.assertEqual((results.turn_of(text), results.is_finished(text)), (3, False))

    def test_only_a_last_line_that_is_whole_makes_a_block_finished(self):
        for text, finished in (("block\nfinished\n", True), ("block\nfinished", False),
                               ("block\nfinished\ntook", False)):
            with self.subTest(text=text):
                self.assertEqual(results.is_finished(text), finished)

    def test_a_file_cut_off_before_its_first_line_was_whole_has_turn_0(self):
        for text in ("", "block\t7"):
            with self.subTest(text=text):
                self.assertEqual(results.turn_of(text), 0)

    def test_a_line_that_is_not_one_is_refused(self):
        with self.assertRaises(ValueError):
            results.BlockFile("something else\n")


class TableTest(unittest.TestCase):
    """Three kinds in a block, each tick of a kind the same: a table whose every number is known."""

    def finished(self, turn, number, times):
        text = results.block_line(turn, results.Block(number, "A", tuple(times)))
        text += results.settings_line(results.Plan("trial", (), SHORT, NO_LIMIT))
        found = results.BlockFile(text + "finished\n")
        for kind, milliseconds in times.items():
            made = reading(kind, first=False, last=False)
            made.ticks["MEASURED"] = [milliseconds] * 99 + [9.0]
            found.readings.append(made)
        return found

    def table(self, *left_aside):
        one = self.finished(1, 1, {"SEEN_WITH": 4.0, "SEEN_BY_HAND": 3.0, "SEEN_WITHOUT": 1.0})
        other = self.finished(3, 3, {"SEEN_BY_HAND": 5.0, "SEEN_WITHOUT": 2.0, "SEEN_WITH": 5.2})
        return results.table([other, one], list(left_aside))

    def test_a_row_for_each_kind_with_the_average_and_the_span_of_its_readings(self):
        for start, numbers in (
                ("1 in sight, with the rule | 2", "4.644 (4.050 to 5.238) | 4.600 (4.000 to 5.200) | 9.00 | 200 | 200"),
                ("2 in sight, without the rule | 2",
                 "1.575 (1.080 to 2.070) | 1.500 (1.000 to 2.000) | 9.00 | 200 | 0")):
            self.assertIn(f"| {start} | {numbers} |", self.table())

    def test_the_differences_are_taken_inside_a_block(self):
        for start, numbers in (
                ("1 minus 3 | the rule while targets are held | 2", "0.594 (0.198 to 0.990) | 0.600 (0.200 to 1.000)"),
                ("3 minus 2 | the attack itself | 2", "2.475 (1.980 to 2.970) | 2.500 (2.000 to 3.000)")):
            self.assertIn(f"| {start} | {numbers} |", self.table())
        self.assertNotIn("4 minus 5", self.table())

    def test_the_servers_own_average_is_shown_without_this_measurements_work(self):
        self.assertIn("| 1 A | 1 in sight, with the rule | 4.050 | 4.000 | 4.000 | 9.00 | 2.500 | 3.0 |", self.table())

    def test_it_says_where_the_order_was_broken(self):
        self.assertIn("- between block 1 and block 3 lay block-3-A.cut-off.tsv",
                      self.table((2, "block-3-A.cut-off.tsv")))


class OrderTest(unittest.TestCase):
    def test_blocks_run_in_their_order_have_nothing_to_say(self):
        self.assertEqual(results.order_notes([(1, 1), (2, 2), (3, 3)], []), [])

    def test_each_way_the_order_is_broken_is_said(self):
        for finished, aside, said in (
                ([(1, 1), (3, 2)], [(2, "x")], ["between block 1 and block 2 lay x"]),
                ([(2, 1), (3, 2)], [(1, "x")], ["before block 1 lay x"]),
                ([(3, 1), (2, 2)], [], ["block 2 was run before block 1"]),
                ([(1, 1), (2, 3)], [], ["between block 1 and block 3 a block is missing"])):
            with self.subTest(said=said):
                self.assertEqual(results.order_notes(finished, aside), said)


class WholePlanTest(unittest.TestCase):
    """run_plan against the stand-in: which servers start, what the files are called, and what stays as it was."""

    BLOCKS = (results.Block(1, "A", ("SEEN_WITH", "SEEN_WITHOUT")), results.Block(2, "B", ("BOXED_WITH",)))

    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.folder = Path(tmp.name) / "results"
        self.server = Path(tmp.name) / "server"
        self.server.mkdir()
        self.stand_in = Path(tmp.name) / "stand_in.py"
        self.stand_in.write_text(STAND_IN, encoding="utf-8")
        self.started = []
        self.ways = iter(())

    def command(self, _java, _jar, block, kind, lengths, file):
        self.started.append((block.number, kind))
        planned = ",".join(f"{phase}:{ticks}" for phase, ticks in results.phases_of(block, kind, lengths))
        return [sys.executable, "-B", str(self.stand_in), kind, planned, str(file), next(self.ways, "as it should")]

    def run_plan(self, *ways, limit=NO_LIMIT, one_block=False, lengths=SHORT):
        """Runs the plan with a server for each way, in order, and well-behaved ones after them. What it said."""
        self.started, self.ways = [], iter(ways)
        said = io.StringIO()
        plan = results.Plan("trial", self.BLOCKS, lengths, limit)
        with mock.patch.object(tick_time, "server_command", self.command), contextlib.redirect_stdout(said):
            tick_time.run_plan(plan, "java", self.server / "paper.jar", self.folder, one_block)
        return said.getvalue()

    def names(self):
        return sorted(path.name for path in self.folder.iterdir() if path.is_file())

    ALL = [(1, "SEEN_WITH"), (1, "SEEN_WITHOUT"), (2, "BOXED_WITH")]

    def test_a_plan_runs_every_kind_once_in_order_and_writes_the_table(self):
        self.run_plan()
        self.assertEqual(self.started, self.ALL)
        self.assertEqual(self.names(), ["block-1-A.tsv", "block-2-B.tsv", "table.md"])
        self.assertIn("as planned", (self.folder / "table.md").read_text(encoding="utf-8"))

    def test_each_server_starts_in_a_world_cleared_of_the_last_ones(self):
        left = self.server / tick_time.WORLD
        left.mkdir()
        (left / "level.dat").write_text("left", encoding="utf-8")
        self.run_plan(one_block=True)
        self.assertFalse(left.exists())

    def test_one_block_at_a_time_and_the_table_after_the_last(self):
        self.run_plan(one_block=True)
        self.assertEqual((self.started, self.names()), (self.ALL[:2], ["block-1-A.tsv"]))
        self.run_plan(one_block=True)
        self.assertEqual((self.started, self.names()), (self.ALL[2:], ["block-1-A.tsv", "block-2-B.tsv", "table.md"]))

    def test_a_cut_off_block_is_kept_under_a_name_that_says_so_and_run_again_and_a_finished_one_stays(self):
        self.run_plan(one_block=True)
        finished = (self.folder / "block-1-A.tsv").read_bytes()
        cut_off = results.block_line(2, self.BLOCKS[1]) + "server\tBOXED_WITH\ta server\ntick\tWARM_UP\t61\t0."
        (self.folder / "block-2-B.tsv").write_text(cut_off, encoding="utf-8", newline="\n")
        said = self.run_plan()
        self.assertEqual(self.started, self.ALL[2:])
        self.assertIn("block-2-B.tsv was cut off", said)
        self.assertEqual((self.folder / "block-1-A.tsv").read_bytes(), finished)
        self.assertEqual((self.folder / "block-2-B.cut-off.tsv").read_text(encoding="utf-8"), cut_off)
        self.assertIn("between block 1 and block 2 lay block-2-B.cut-off.tsv",
                      (self.folder / "table.md").read_text(encoding="utf-8"))

    def test_a_second_cut_off_does_not_take_the_first_ones_name(self):
        for _ in range(2):
            self.folder.mkdir(exist_ok=True)
            (self.folder / "block-1-A.tsv").write_text("", encoding="utf-8")
            self.run_plan(one_block=True)
            (self.folder / "block-1-A.tsv").unlink()
        self.assertEqual(self.names(), ["block-1-A.cut-off-2.tsv", "block-1-A.cut-off.tsv"])

    def test_a_reading_that_breaks_a_guard_is_thrown_away_with_its_block_and_the_file_says_why(self):
        said = self.run_plan("as it should", "loses a zombie", one_block=True)
        self.assertEqual(self.started, self.ALL[:2] * 2)
        self.assertEqual(self.names(), ["block-1-A.thrown-away.tsv", "block-1-A.tsv"])
        why = "SEEN_WITHOUT: 199 zombies living at the fewest, not 200"
        self.assertIn(why, said)
        self.assertTrue(tick_time.text_of(self.folder / "block-1-A.thrown-away.tsv").endswith(f"set aside\t{why}\n"))

    def test_a_server_that_dies_is_no_reading(self):
        for way in ("dies in its reading", "dies before its reading"):
            with self.subTest(way=way):
                self.run_plan(way, one_block=True)
                self.assertEqual(self.started, [self.ALL[0], *self.ALL[:2]])
                (self.folder / "block-1-A.tsv").unlink()
        self.assertEqual(self.names(), ["block-1-A.thrown-away-2.tsv", "block-1-A.thrown-away.tsv"])
        for name in self.names():
            self.assertIn("\nset aside\tSEEN_WITH: the server", tick_time.text_of(self.folder / name))

    def test_a_block_over_the_limit_is_set_aside_at_once_and_run_again(self):
        self.run_plan("busy machine", limit=results.Limit(0.5, 10), one_block=True)
        self.assertEqual(self.started, [self.ALL[0], *self.ALL[:2]])
        self.assertEqual(self.names(), ["block-1-A.over-the-limit.tsv", "block-1-A.tsv"])
        self.assertTrue(tick_time.text_of(self.folder / "block-1-A.over-the-limit.tsv")
                        .endswith("set aside\tBASELINE_BEFORE other load 50.0 %, over 10\n"))

    def test_a_block_set_aside_every_time_is_given_up_after_the_stated_repeats_and_nothing_else_is_run(self):
        with self.assertRaisesRegex(tick_time.NotRun, r"block 1 \(A\) was set aside 3 times in a row"):
            self.run_plan(*["busy machine"] * 9, limit=results.Limit(0.5, 10))
        self.assertEqual(self.started, [self.ALL[0]] * (1 + tick_time.REPEATS))
        self.assertEqual(len(self.names()), 3)

    def test_asked_to_stop_it_stops_its_server_by_the_stop_command_and_sets_the_block_aside_as_cut_off(self):
        with self.assertRaisesRegex(tick_time.NotRun, "^as asked"):
            self.run_plan("as it should", "is asked to stop")
        self.assertEqual(self.started, self.ALL[:2])
        self.assertEqual((self.folder / "server-was-told.txt").read_text(encoding="utf-8"), "stop")
        self.assertEqual(self.names(), ["block-1-A.cut-off.tsv", "server-was-told.txt"])

    def test_stop_asked_of_a_folder_nothing_runs_in_does_not_stop_the_next_start(self):
        self.folder.mkdir()
        with contextlib.redirect_stdout(io.StringIO()):
            tick_time.main(["stop", str(self.folder)])
        self.assertEqual(self.names(), [tick_time.STOP_ASKED])
        self.run_plan()
        self.assertEqual(self.names(), ["block-1-A.tsv", "block-2-B.tsv", "table.md"])

    def test_a_server_that_does_not_end_is_stopped_when_its_time_is_over(self):
        with mock.patch.multiple(tick_time, SLOWEST_TICK=0, STOP_LIMIT=2):
            self.run_plan("never ends", one_block=True)
        self.assertEqual(self.started, [self.ALL[0], *self.ALL[:2]])
        self.assertEqual((self.folder / "server-was-told.txt").read_text(encoding="utf-8"), "stop")

    def test_blocks_of_another_plan_are_refused_and_left_as_they_are(self):
        self.run_plan(one_block=True)
        with self.assertRaisesRegex(tick_time.NotRun, "other settings"):
            self.run_plan(limit=results.Limit(0.5, 10))
        self.assertEqual((self.started, self.names()), ([], ["block-1-A.tsv"]))

    def test_the_table_is_made_again_from_the_files_under_a_new_name_and_is_the_same(self):
        self.run_plan()
        with contextlib.redirect_stdout(io.StringIO()):
            tick_time.main(["table", str(self.folder)])
        self.assertEqual((self.folder / "table-2.md").read_bytes(), (self.folder / "table.md").read_bytes())

    def test_without_a_finished_block_there_is_no_table(self):
        self.folder.mkdir()
        (self.folder / "block-1-A.cut-off.tsv").write_text("", encoding="utf-8")
        with self.assertRaisesRegex(SystemExit, "no finished block"):
            tick_time.main(["table", str(self.folder)])
        self.assertEqual(self.names(), ["block-1-A.cut-off.tsv"])


class MainTest(unittest.TestCase):
    def test_the_set_is_not_measured_until_the_limit_is_set(self):
        plan = results.Plan("measure", (), SHORT, NO_LIMIT)
        with tempfile.TemporaryDirectory() as tmp, mock.patch.dict(tick_time.PLANS, measure=plan):
            with self.assertRaisesRegex(SystemExit, "the limit is not set"):
                tick_time.main(["measure", "java", "paper.jar", str(Path(tmp) / "results")])
            self.assertEqual(list(Path(tmp).iterdir()), [])

    def test_anything_else_gets_the_usage(self):
        for args in ([], ["measure"], ["checks", "java", "paper.jar", "results"]):
            with self.subTest(args=args), self.assertRaises(SystemExit) as stopped:
                tick_time.main(args)
            self.assertEqual(stopped.exception.code, tick_time.USAGE)


if __name__ == "__main__":
    unittest.main()
