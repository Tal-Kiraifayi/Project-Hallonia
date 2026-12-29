"""Tests for the stop and kill check: what each combination of facts is judged to, the rows' form, that the three
constants it shares with the plugin's source agree, and whole runs against a stand-in for the server, which is killed
by its handle where the check says kill. No Minecraft server, no Gradle.

    python test_stop_kill_check.py

The stand-in keeps a player file on disk, as the game does, and obeys the driver's console lines. Its modes are the
three faults of the plugin that each case must catch, and no other case, and a plugin left on the shadow, which all
four must catch: the expected values are the page's.
"""

import contextlib
import io
import re
import sys
import tempfile
import unittest
from dataclasses import replace
from pathlib import Path

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))
import check_server  # noqa: E402  (the path line above has to come first)
import demo_start_check as start_check  # noqa: E402
import stop_kill_check as check  # noqa: E402

STOP_CASE, SAVE_CASE, CHANGE_CASE = check.CASES
JAVA_SOURCES = HERE / "src" / "headless" / "java" / "dev" / "hallonia" / "spike" / "paper"
PLAYERS = "standin-players"

# The server: the plugin's lines and the driver's answers, with a player's file on disk. argv: mode, world.
STAND_IN = r'''
import json, os, sys, time
from pathlib import Path
mode, world = sys.argv[1], sys.argv[2]
files = Path(PLAYERS_FOLDER)
files.mkdir(exist_ok=True)
KIT = {"BREAD": 8, "IRON_HELMET": 1, "IRON_SWORD": 1}
def say(text): print("[00:00:00 INFO]: " + text, flush=True)
def spike(text): say("[HalloniaBodySpike] SPIKE|" + text)
def tally(d): return ",".join(f"{k}:{v}" for k, v in sorted(d.items())) or "-"
def add(d, k, n): d[k] = d.get(k, 0) + n
spike("build|stand-in")
driver = world == "demo-start-check"
if not driver:
    spike("demo|records|the option is ignored: not the start check's world")
spike("demo|records|in use: " + ("SHADOW" if mode == "left_on_the_shadow" else "LIVE"))
say("Done (1.0s)! For help, type \"help\"")
mem = {"pack": {}, "inv": {}, "cursor": {}}
record = {}
who = None
def file_of(): return files / (who + ".json")
def save():
    if who is None: return
    file_of().write_text(json.dumps({"inv": mem["inv"], "record": record}))
def look(label):
    spike(f"startcheck|{label}|online=true|pack={tally(mem['pack'])}|inventory={tally(mem['inv'])}"
          f"|cursor={tally(mem['cursor'])}|ground=-")
def stop():
    for k, v in mem["cursor"].items(): add(mem["inv"], k, v)
    mem["cursor"] = {}
    if mode != "stop_without_last_write" and who is not None:
        write()
    save()
    say("[HalloniaBodySpike] Disabling HalloniaBodySpike v0")
    with open("stops.log", "a") as log: log.write("stop\n")
    sys.exit(0)
def write(): 
    record.clear(); record.update(mem["pack"])
    if mode == "side_record": Path(str(file_of()) + ".side").write_text(json.dumps(record))
for line in sys.stdin:
    words = line.split()
    if not words: continue
    if words[0] == "stop": stop()
    if words[0] == "save-all": save(); say("Saved the game"); continue
    if words[0] != "startcheck" or not driver: continue
    step, who = words[1], words[2]
    if step == "join":
        if file_of().exists():
            data = json.loads(file_of().read_text())
            mem["inv"], mem["pack"] = data["inv"], dict(data["record"])
            side = Path(str(file_of()) + ".side")
            if side.exists(): mem["pack"] = json.loads(side.read_text())
        else:
            mem["pack"] = dict(KIT); write(); save()
        record.clear(); record.update(mem["pack"])
        spike("startcheck|join|companion=true"); look("state")
    elif step in ("fill", "fillsave"):
        mem["inv"] = {"DIAMOND": 3}; mem["pack"] = {"BREAD": 8, "OAK_LOG": 20, "COBBLESTONE": 10}
        if not (step == "fillsave" and mode == "save_without_record"): write()
        if step == "fillsave": save()
        spike(f"startcheck|{step}|" + ("saved" if step == "fillsave" else "done"))
    elif step == "change":
        add(mem["inv"], "COBBLESTONE", mem["pack"].pop("COBBLESTONE")); add(mem["inv"], "DIAMOND", 5)
        write(); spike("startcheck|change|done")
    elif step == "lastchange":
        mem["cursor"] = {"OAK_LOG": mem["pack"].pop("OAK_LOG")}; mem["pack"]["COAL"] = 5
        look("beforeStop"); stop()
    elif step == "show":
        look("show")
'''


def passing_facts(case):
    return check.Facts(first_up=True, first_in_use=True, joined=True, staged=case.staged, ended=True,
                       plugin_stopped=case.ends == "stop", second_up=True, second_in_use=True, rejoined=True,
                       after=case.expected)


class Judging(unittest.TestCase):
    def test_what_the_page_demands(self):
        # The page's rule, written out apart from the constants: after a stop everything is as at the stop; after
        # either kill pack and inventory are as at the save; each item once.
        self.assertEqual({"BREAD": 8, "COBBLESTONE": 10, "COAL": 5}, STOP_CASE.expected.pack)
        self.assertEqual({"DIAMOND": 3, "OAK_LOG": 20}, STOP_CASE.expected.inventory)
        for case in (SAVE_CASE, CHANGE_CASE):
            self.assertEqual({"BREAD": 8, "OAK_LOG": 20, "COBBLESTONE": 10}, case.expected.pack)
            self.assertEqual({"DIAMOND": 3}, case.expected.inventory)
        self.assertEqual({"OAK_LOG": 20}, STOP_CASE.staged.cursor)

    def test_each_case_passes_with_what_it_must_show(self):
        for case in check.CASES:
            self.assertEqual([], check.problems(case, passing_facts(case)))

    def test_a_doubled_item_is_named(self):
        doubled = replace(STOP_CASE.expected, pack={"BREAD": 8, "COBBLESTONE": 10, "OAK_LOG": 20})
        found = check.problems(STOP_CASE, replace(passing_facts(STOP_CASE), after=doubled))
        self.assertTrue(any("OAK_LOG is there 40 in all" in each for each in found), found)

    def test_a_pack_of_another_moment_fails(self):
        found = check.problems(CHANGE_CASE, replace(passing_facts(CHANGE_CASE), after=CHANGE_CASE.staged))
        self.assertTrue(any("the pack holds" in each for each in found), found)

    def test_a_kit_after_the_rejoin_fails(self):
        kit = replace(SAVE_CASE.expected, pack={"BREAD": 8, "IRON_HELMET": 1})
        self.assertTrue(check.problems(SAVE_CASE, replace(passing_facts(SAVE_CASE), after=kit)))

    def test_a_case_that_was_not_staged_proves_nothing(self):
        found = check.problems(CHANGE_CASE, replace(passing_facts(CHANGE_CASE), staged=SAVE_CASE.staged))
        self.assertTrue(any("proves nothing" in each for each in found), found)

    def test_a_player_who_left_early_proves_nothing(self):
        gone = replace(SAVE_CASE.staged, online=False)
        found = check.problems(SAVE_CASE, replace(passing_facts(SAVE_CASE), staged=gone))
        self.assertTrue(any("no longer on the server" in each for each in found), found)

    def test_a_stop_that_is_not_the_plugins_fails(self):
        found = check.problems(STOP_CASE, replace(passing_facts(STOP_CASE), plugin_stopped=False))
        self.assertEqual(1, len(found), found)

    def test_nothing_read_fails_and_says_why(self):
        nothing = check.Facts(False, False, False, None, False, False, False, False, False, None)
        found = check.problems(CHANGE_CASE, nothing)
        self.assertGreaterEqual(len(found), 3)

    def test_the_option_case(self):
        good = check.OptionFacts(up=True, said_ignored=True, shadow_in_use=False, live_in_use=True,
                                 driver_answered=False, ended_by_stop=True)
        self.assertEqual([], check.option_problems(good))
        for bad in (replace(good, said_ignored=False), replace(good, shadow_in_use=True),
                    replace(good, live_in_use=False), replace(good, driver_answered=True),
                    replace(good, up=False), replace(good, ended_by_stop=False)):
            self.assertTrue(check.option_problems(bad), bad)


class Rows(unittest.TestCase):
    def test_a_row_has_the_runners_four_cells(self):
        text = check.row(SAVE_CASE, passing_facts(SAVE_CASE))
        cells = text.split("\t")
        self.assertEqual([SAVE_CASE.id, "PASS", SAVE_CASE.claim], cells[:3])
        self.assertEqual(4, len(cells))
        self.assertNotIn("\n", text)

    def test_a_failing_row_says_what_and_what_was_seen(self):
        cells = check.row(SAVE_CASE, replace(passing_facts(SAVE_CASE), after=STOP_CASE.expected)).split("\t")
        self.assertEqual("FAIL", cells[1])
        self.assertIn("Seen:", cells[3])

    def test_the_ids_are_distinct_and_a_row_is_made_for_each(self):
        ids = [case.id for case in check.CASES] + [check.OPTION_CASE.id]
        self.assertEqual(4, len(set(ids)))
        self.assertTrue(all(re.fullmatch(r"[a-z0-9_]+", each) for each in ids))

    def test_the_drivers_answer_is_read(self):
        look = check.parse_look("online=true|pack=A:1,B:2|inventory=-|cursor=C:3|ground=-")
        self.assertEqual(check.Things(True, {"A": 1, "B": 2}, {}, {"C": 3}, {}), look)
        self.assertIsNone(check.parse_look("broke NullPointerException null"))


class SharedWithThePlugin(unittest.TestCase):
    """The names and amounts this script and the plugin's source must agree on."""

    def source(self, name):
        return (JAVA_SOURCES / name).read_text(encoding="utf-8")

    def start_class(self):
        """The start both jars share. The checks' own start class, SpikePlugin, extends it."""
        return (HERE / "src" / "main" / "java" / "dev" / "hallonia" / "spike" / "paper"
                / "CompanionPlugin.java").read_text(encoding="utf-8")

    def test_the_world_is_the_demo_start_checks(self):
        self.assertEqual(start_check.WORLD, check.WORLD)
        found = re.search(r'START_CHECK_WORLD = "([^"]+)"', self.source("SpikePlugin.java"))
        self.assertEqual(start_check.WORLD, found.group(1))

    def test_the_option_and_the_lines_are_the_plugins(self):
        plugin = self.source("SpikePlugin.java")
        found = re.search(r'RECORDS_PROPERTY = "([^"]+)"', plugin)
        self.assertEqual(check.OPTION, f"-D{found.group(1)}=live")
        self.assertIn('"SPIKE|demo|records|in use: "', self.start_class())
        self.assertTrue(check.LIVE_IN_USE.startswith("SPIKE|demo|records|in use: "))
        self.assertIn("the option is ignored", (HERE.parents[1] / "core" / "src" / "main" / "java" / "dev" / "hallonia"
                      / "spike" / "core" / "LiveRecordOption.java").read_text(encoding="utf-8"))

    def test_the_plugins_own_demo_is_on_the_live_record_whatever_the_option_says(self):
        self.assertIn("RecordUse use = RecordUse.LIVE;", self.start_class())
        for plugin in (self.start_class(), self.source("SpikePlugin.java")):
            self.assertNotIn("RecordUse.SHADOW", plugin)

    def test_what_the_driver_puts_in_is_what_the_script_expects(self):
        driver = self.source("StartCheckDriver.java")
        for kind, amount in (("BREAD", check.BREAD), ("OAK_LOG", check.LOGS), ("COBBLESTONE", check.COBBLESTONE),
                             ("DIAMOND", check.DIAMONDS), ("COAL", check.COAL)):
            self.assertRegex(driver, rf"Material\.{kind}, {amount}\)")
        self.assertRegex(driver, rf"Material\.DIAMOND, {check.MORE_DIAMONDS}\)")


class WholeRuns(unittest.TestCase):
    """Whole runs of run_cases against the stand-in. The stand-in is started by the check's own start function."""

    def run_all(self, mode):
        with tempfile.TemporaryDirectory() as folder:
            server = Path(folder) / "server"
            server.mkdir()
            (server / check_server.MARKER).write_text("")
            (server / "paper.jar").write_text("")
            (server / start_check.PLUGIN_FOLDER).mkdir(parents=True)
            standin = Path(folder) / "standin.py"
            standin.write_text(STAND_IN.replace("PLAYERS_FOLDER", repr(PLAYERS)), encoding="utf-8")
            results = Path(folder) / "spike-results.tsv"
            results.write_text("id\tresult\tclaim\tdetail\n", encoding="utf-8")
            original = check.command
            check.command = lambda java, jar, world: [sys.executable, str(standin), mode, world]
            try:
                with contextlib.redirect_stdout(io.StringIO()):
                    rows = check.run_cases("java", server / "paper.jar", results, Path(folder) / "logs",
                                           check.Limits(start=30, stop=30))
            finally:
                check.command = original
            stops = (server / "stops.log").read_text().split() if (server / "stops.log").exists() else []
            written = results.read_text(encoding="utf-8").splitlines()[1:]
            return {each.split("\t")[0]: each.split("\t")[1] for each in rows}, stops, written, rows

    def test_a_server_that_keeps_the_page_passes_all_four(self):
        verdicts, stops, written, _ = self.run_all("good")
        self.assertEqual({case.id: "PASS" for case in check.CASES} | {check.OPTION_CASE.id: "PASS"}, verdicts)
        self.assertEqual(4, len(written))
        # Clean stops: the first of the stop case, the second server of each case, and the other world's one. A kill
        # leaves no stop behind: the process is ended by its handle, with nothing run.
        self.assertEqual(5, len(stops))

    def only(self, verdicts, failing):
        self.assertEqual({failing}, {each for each, verdict in verdicts.items() if verdict == "FAIL"}, verdicts)

    def test_a_stop_without_its_last_write_fails_the_stop_case_only(self):
        self.only(self.run_all("stop_without_last_write")[0], STOP_CASE.id)

    def test_a_save_without_the_last_write_fails_the_save_case_only(self):
        self.only(self.run_all("save_without_record")[0], SAVE_CASE.id)

    def test_a_record_kept_where_a_kill_does_not_undo_it_fails_the_change_case_only(self):
        self.only(self.run_all("side_record")[0], CHANGE_CASE.id)

    def test_a_plugin_left_on_the_shadow_fails_every_case(self):
        verdicts, _, _, _ = self.run_all("left_on_the_shadow")
        self.assertEqual({"FAIL"}, set(verdicts.values()), verdicts)
        self.assertEqual(4, len(verdicts))

    def test_a_folder_that_is_not_a_check_server_is_refused_before_anything_is_started(self):
        with tempfile.TemporaryDirectory() as folder:
            (Path(folder) / "paper.jar").write_text("")
            results = Path(folder) / "r.tsv"
            results.write_text("id\tresult\tclaim\tdetail\n", encoding="utf-8")
            with self.assertRaises(start_check.NotACheckServer):
                check.run_cases("java", Path(folder) / "paper.jar", results, Path(folder) / "logs")


if __name__ == "__main__":
    unittest.main()
