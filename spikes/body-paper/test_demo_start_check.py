"""Tests for the start check: what each combination of facts is judged to, the rows' form, what is put back, and a whole
start against a stand-in for the server. No Minecraft server, no Gradle.

    python test_demo_start_check.py
"""

import contextlib
import io
import json
import subprocess
import sys
import tempfile
import time
import unittest
from dataclasses import replace
from pathlib import Path

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))
sys.path.insert(0, str(HERE.parent))
import check_results  # noqa: E402  (the path lines above have to come first)
import check_server  # noqa: E402
import demo_start_check as start_check  # noqa: E402

BROKEN, ORDINARY = start_check.CASES
PASSING = {
    BROKEN: start_check.Facts(up=True, failed=True, failed_on_settings=True, ready=False,
                              said_taken_back=True, ended_by_stop=True, live_in_use=False, in_record=False,
                              on_list=False, operators=0, driver_answered=False),
    ORDINARY: start_check.Facts(up=True, failed=False, failed_on_settings=False, ready=True,
                                said_taken_back=True, ended_by_stop=True, live_in_use=True, in_record=False,
                                on_list=False, operators=0, driver_answered=False),
}
HEADER = "id\tresult\tclaim\tdetail\n"

# Plays the server: writes the lines the real one writes, and as it starts takes back every right in the record, unless
# it is told to do as a plugin whose settings are read first. Its last argument says how it behaves.
STAND_IN = '''
import json, sys
from pathlib import Path
how = sys.argv[1]
settings = Path("plugins/Hallonia/config.yml").read_text(encoding="utf-8")
record, listed = Path("plugins/Hallonia/operator-rights-given.txt"), Path("ops.json")
earlier = Path("plugins/HalloniaBodySpike/operator-rights-given.txt")
records = [record] + ([earlier] if earlier.exists() else [])
def say(line):
    print("[00:00:00 INFO]: " + line, flush=True)
def take_back(when):
    owed = [each for one in records for each in one.read_text(encoding="utf-8").split()]
    kept = [entry for entry in json.loads(listed.read_text(encoding="utf-8")) if entry["uuid"] not in owed]
    said = [len(one.read_text(encoding="utf-8").split()) for one in records]
    listed.write_text(json.dumps(kept), encoding="utf-8")
    for one in records:
        one.write_text("", encoding="utf-8")
    for count in said:
        if count:
            say(f"[Hallonia] HALLONIA|demo|operators|{count} operator right given for a visit taken back {when}")
if how == "loses the right":
    listed.write_text("[]", encoding="utf-8")
    for one in records:
        one.write_text("", encoding="utf-8")
if how == "dies":
    sys.exit(1)
if how != "never takes back" and how != "settings first":
    take_back("at start")
if "*itself" in settings:
    say("Error occurred while enabling Hallonia v0.0.1 (Is it up to date?)")
    say("java.lang.StackOverflowError: null")
else:
    if how == "settings first":
        take_back("at start")
    say("[Hallonia] HALLONIA|demo|records|in use: " + ("SHADOW" if how == "on the shadow" else "LIVE"))
    say("[Hallonia] HALLONIA|demo|ready: join and a companion appears beside you")
if how != "never up":
    say('Done (1.234s)! For help, type "help"')
asked = False
for line in sys.stdin:
    if line.startswith("startcheck ") and how == "driver there":
        say("[Hallonia] HALLONIA|startcheck|join|companion=true")
    asked = asked or line.startswith("startcheck ")
    if line.strip() == "stop" and how != "does not stop":
        if asked and how == "driver late":
            say("[Hallonia] HALLONIA|startcheck|join|companion=true")
        take_back("as the plugin stops")
        break
'''


def cells(row):
    return row.split("\t")


class JudgingTest(unittest.TestCase):
    def test_the_facts_each_start_must_show_are_a_pass(self):
        for case, facts in PASSING.items():
            with self.subTest(case=case.id):
                self.assertEqual(start_check.problems(case, facts), [])

    def test_each_fact_that_is_wrong_fails_the_start_by_itself(self):
        wrong_for_both = {
            "the server was not up": dict(up=False, in_record=None, on_list=None, operators=None,
                                          driver_answered=None),
            "still in the record": dict(in_record=True),
            "still on the operator list": dict(on_list=True, operators=1),
            "did not say that its start took": dict(said_taken_back=False),
            "did not end by its stop command": dict(ended_by_stop=False),
            "driver answered": dict(driver_answered=True),
        }
        for case, facts in PASSING.items():
            for said, wrong in wrong_for_both.items():
                with self.subTest(case=case.id, wrong=said):
                    [problem] = start_check.problems(case, replace(facts, **wrong))
                    self.assertIn(said, problem)

    def test_a_settings_file_that_broke_nothing_proves_nothing(self):
        for wrong in (dict(failed=False, failed_on_settings=False, ready=True),
                      dict(failed=True, failed_on_settings=False), dict(ready=True)):
            with self.subTest(wrong=wrong):
                [problem] = start_check.problems(BROKEN, replace(PASSING[BROKEN], **wrong))
                self.assertIn("proves nothing", problem)

    def test_an_ordinary_start_that_fails_or_is_not_ready_or_not_on_the_live_record_is_no_pass(self):
        for wrong, said in ((dict(failed=True), "start failed"), (dict(ready=False), "not ready"),
                            (dict(live_in_use=False), "did not say that it uses the live record")):
            with self.subTest(wrong=wrong):
                [problem] = start_check.problems(ORDINARY, replace(PASSING[ORDINARY], **wrong))
                self.assertIn(said, problem)


class RowsTest(unittest.TestCase):
    def setUp(self):
        self._tmp = tempfile.TemporaryDirectory()
        self.addCleanup(self._tmp.cleanup)
        self.results = Path(self._tmp.name) / "spike-results.tsv"

    def test_a_row_is_the_id_the_result_the_claim_and_the_detail(self):
        for case, facts in PASSING.items():
            for seen, result in ((facts, "PASS"), (replace(facts, in_record=True), "FAIL")):
                with self.subTest(case=case.id, result=result):
                    row = cells(start_check.row(case, seen))
                    self.assertEqual(row[:3], [case.id, result, case.claim])
                    self.assertEqual(len(row), 4)
                    self.assertNotIn("\n", row[3])

    def test_the_detail_says_what_was_not_read_and_how_the_server_ended(self):
        never_up = replace(PASSING[ORDINARY], up=False, in_record=None, on_list=None, operators=None,
                           ended_by_stop=False)
        detail = cells(start_check.row(ORDINARY, never_up))[3]
        self.assertIn("on the operator list: not read (operators on it: not read)", detail)
        self.assertIn("is gone, not by its stop command", detail)
        self.assertIn("is gone, by its stop command", cells(start_check.row(ORDINARY, PASSING[ORDINARY]))[3])

    def test_the_judge_reads_the_rows_beside_the_runners_own(self):
        for line_end in ("\n", "\r\n"):
            with self.subTest(line_end=line_end):
                self.results.write_bytes((HEADER + "a_check\tPASS\tc\td\n").replace("\n", line_end).encode())
                start_check.add_rows(self.results, [start_check.row(case, facts) for case, facts in PASSING.items()])
                written = self.results.read_bytes().decode()
                self.assertEqual(written.count(line_end), 4)
                self.assertEqual(written.count("\n"), 4)
                self.assertEqual(check_results.result_rows(written),
                                 [("a_check", "PASS"), (BROKEN.id, "PASS"), (ORDINARY.id, "PASS")])

    def test_a_results_file_cut_off_in_a_row_keeps_that_row_apart(self):
        self.results.write_text(HEADER + "a_check\tPA", encoding="utf-8", newline="\n")
        start_check.add_rows(self.results, [start_check.row(ORDINARY, PASSING[ORDINARY])])
        self.assertEqual(check_results.result_rows(self.results.read_text(encoding="utf-8")),
                         [("a_check", "PA"), (ORDINARY.id, "PASS")])

    def test_a_missing_results_file_is_never_made(self):
        with self.assertRaises(start_check.NoResults):
            start_check.add_rows(self.results, ["a\tPASS\tc\td"])
        self.assertFalse(self.results.exists())

    def test_a_file_that_is_not_the_runners_is_left_as_it_is(self):
        self.results.write_text("something else\n", encoding="utf-8", newline="\n")
        with self.assertRaises(start_check.NoResults):
            start_check.add_rows(self.results, ["a\tPASS\tc\td"])
        self.assertEqual(self.results.read_bytes(), b"something else\n")

    def test_the_header_asked_for_is_the_judges(self):
        self.assertEqual(start_check.HEADER_STARTS, check_results.HEADER_STARTS)

    def test_without_its_rows_a_run_is_not_as_expected(self):
        total, expected = check_results.read_expected((HERE / "expected-results.tsv").read_text(encoding="utf-8"))
        results = {check: kind for check, kind in expected.items() if kind == "FAIL"}
        results.update({f"check_{number}": "PASS" for number in range(total - len(results) - len(start_check.CASES))})
        found = check_results.problems(results, total, expected)
        self.assertEqual(found, [f"{total - 2} checks ran, {total} expected"])
        results.update({case.id: "PASS" for case in start_check.CASES})
        self.assertEqual(check_results.problems(results, total, expected), [])


class ServerFolderCase(unittest.TestCase):
    """A server folder with the three files as a check server has them: no record yet, and an operator of its own."""

    def setUp(self):
        self._tmp = tempfile.TemporaryDirectory()
        self.addCleanup(self._tmp.cleanup)
        self.server = Path(self._tmp.name) / "server"
        (self.server / start_check.PLUGIN_FOLDER).mkdir(parents=True)
        (self.server / start_check.SETTINGS).write_bytes(b"ai-loop:\r\n  port: 1234\r\n")
        (self.server / start_check.OPERATORS).write_bytes(b'[ {"uuid": "made-up", "name": "someone"} ]')
        # Created directly, as copy-server.sh marks the check servers it makes (check_server.py).
        (self.server / check_server.MARKER).touch()
        self.found = self.everything()

    def everything(self):
        return {path.relative_to(self.server).as_posix(): path.read_bytes()
                for path in self.server.rglob("*") if path.is_file()}

    def change_all_three(self):
        (self.server / start_check.SETTINGS).write_text(start_check.SELF_REFERRING_SETTINGS, encoding="utf-8")
        start_check.leave_a_right(self.server, "an id")
        self.assertNotEqual(self.everything(), self.found)

    def assert_as_found(self):
        self.assertEqual(self.everything(), self.found)
        self.assertFalse(start_check.backup_folder(self.server).exists())

    def put_back_left_over(self):
        with contextlib.redirect_stdout(io.StringIO()) as said:
            start_check.put_back_left_over(self.server)
        return said.getvalue()


class PlantedEarlierFolderTest(ServerFolderCase):
    def test_only_what_was_planted_goes_and_the_folder_only_if_empty(self):
        planted = start_check.leave_a_right_in_the_earlier_folder(self.server, "id-1")
        self.assertTrue(planted)
        folder = self.server / start_check.EARLIER_FOLDER
        (folder / "saved-meanwhile.txt").write_text("keep", encoding="utf-8")
        start_check.take_away_the_planted_right(self.server, "id-1")
        self.assertEqual([p.name for p in folder.iterdir()], ["saved-meanwhile.txt"])

    def test_the_folder_goes_when_nothing_else_is_in_it_also_after_the_plugin_emptied_the_record(self):
        start_check.leave_a_right_in_the_earlier_folder(self.server, "id-1")
        (self.server / start_check.EARLIER_RECORD).write_text("", encoding="utf-8")
        start_check.take_away_the_planted_right(self.server, "id-1")
        self.assertFalse((self.server / start_check.EARLIER_FOLDER).exists())

    def test_a_record_somebody_else_wrote_since_stays(self):
        start_check.leave_a_right_in_the_earlier_folder(self.server, "id-1")
        record = self.server / start_check.EARLIER_RECORD
        record.write_text("another-id\n", encoding="utf-8")
        start_check.take_away_the_planted_right(self.server, "id-1")
        self.assertEqual(record.read_text(encoding="utf-8"), "another-id\n")

    def test_a_folder_that_was_there_is_not_staged_and_the_check_says_so(self):
        (self.server / start_check.EARLIER_FOLDER).mkdir(parents=True)
        with contextlib.redirect_stdout(io.StringIO()) as said:
            planted = start_check.leave_a_right_in_the_earlier_folder(self.server, "id-1")
        self.assertFalse(planted)
        self.assertIn("was there already; no right was staged in it", said.getvalue())


class PutBackTest(ServerFolderCase):
    def test_after_a_clean_run_every_file_is_as_found_and_one_that_was_not_there_is_gone(self):
        with start_check.files_kept(self.server):
            self.change_all_three()
        self.assert_as_found()

    def test_after_a_run_that_fails_in_the_middle_too(self):
        with self.assertRaises(ZeroDivisionError):
            with start_check.files_kept(self.server):
                self.change_all_three()
                raise ZeroDivisionError
        self.assert_as_found()

    def test_a_left_over_backup_is_put_back_once_and_said_in_one_line(self):
        start_check.keep(self.server)
        self.change_all_three()
        said = self.put_back_left_over()
        self.assertEqual(len(said.splitlines()), 1)
        self.assertIn("stopped half way", said)
        self.assertNotIn("an id", said)
        self.assert_as_found()
        self.assertEqual(self.put_back_left_over(), "")

    def test_the_next_start_check_puts_a_left_over_back_before_it_takes_its_own(self):
        start_check.keep(self.server)
        self.change_all_three()
        with contextlib.redirect_stdout(io.StringIO()):
            with start_check.files_kept(self.server):
                self.change_all_three()
        self.assert_as_found()

    def test_a_backup_that_was_never_finished_is_not_put_back(self):
        unfinished = start_check.unfinished_backup(self.server)
        unfinished.mkdir()
        self.assertEqual(self.put_back_left_over(), "")
        with start_check.files_kept(self.server):
            self.change_all_three()
        self.assert_as_found()

    def test_the_option_puts_back_without_starting_anything(self):
        start_check.keep(self.server)
        self.change_all_three()
        script = [sys.executable, "-B", str(HERE / "demo_start_check.py")]
        done = subprocess.run([*script, start_check.PUT_BACK_OPTION, str(self.server)], capture_output=True, text=True)
        self.assertEqual(done.returncode, 0)
        self.assertIn("stopped half way", done.stdout)
        self.assert_as_found()

    def test_a_missing_results_file_starts_nothing_and_is_not_made(self):
        results = self.server / "spike-results.tsv"
        done = subprocess.run([sys.executable, "-B", str(HERE / "demo_start_check.py"), "no-java",
                               str(self.server / "no.jar"), str(results), str(self.server / "logs")],
                              capture_output=True, text=True)
        self.assertNotEqual(done.returncode, 0)
        self.assertIn("not run, the checks' server wrote no results", done.stderr)
        self.assert_as_found()


class NotACheckServerTest(ServerFolderCase):
    """Both forms of the script in a folder that is not a check server's: refused, with nothing changed in it."""

    def script(self, *args):
        return subprocess.run([sys.executable, "-B", str(HERE / "demo_start_check.py"), *map(str, args)],
                              capture_output=True, text=True)

    def start_form(self):
        results = self.server / "spike-results.tsv"
        results.write_text(HEADER, encoding="utf-8")
        self.found = self.everything()
        return self.script("no-java", self.server / "paper-1.jar", results, self.server / "logs")

    def unmark(self):
        (self.server / check_server.MARKER).unlink()
        self.found = self.everything()

    def hold_a_played_world(self):
        (self.server / check_server.PLAYED_WORLD).mkdir()
        self.found = self.everything()

    def assert_refused(self, done, reason):
        self.assertEqual(done.returncode, 1, done.stderr)
        self.assertIn(reason, done.stderr)
        self.assertNotIn("1234", done.stdout + done.stderr, "a value from the plugin's settings file was printed")
        self.assertEqual(self.everything(), self.found)

    def test_the_start_form_refuses_an_unmarked_folder(self):
        self.unmark()
        self.assert_refused(self.start_form(), "is not marked as a check server")

    def test_the_start_form_refuses_a_played_copy_even_with_a_marker(self):
        self.hold_a_played_world()
        self.assert_refused(self.start_form(), f"holds {check_server.PLAYED_WORLD}/")

    def test_put_back_refuses_an_unmarked_folder_that_has_nothing_to_put_back(self):
        self.unmark()
        self.assert_refused(self.script(start_check.PUT_BACK_OPTION, self.server), "is not marked as a check server")

    def test_put_back_undoes_a_left_over_in_an_unmarked_folder_and_says_why_it_may(self):
        self.unmark()
        start_check.keep(self.server)
        self.change_all_three()
        done = self.script(start_check.PUT_BACK_OPTION, self.server)
        self.assertEqual(done.returncode, 0, done.stderr)
        self.assertIn("is not marked as a check server; its start check backup is there", done.stdout)
        self.assertIn("stopped half way", done.stdout)
        self.assert_as_found()

    def test_put_back_refuses_a_played_copy_even_with_a_left_over_backup(self):
        start_check.keep(self.server)
        self.hold_a_played_world()
        self.assert_refused(self.script(start_check.PUT_BACK_OPTION, self.server), f"holds {check_server.PLAYED_WORLD}/")


class WholeStartTest(ServerFolderCase):
    """check() against the stand-in: its process, its log lines, the files, the row."""

    def start(self, case, how, limits=start_check.Limits(start=60, stop=60)):
        stand_in = Path(self._tmp.name) / "stand_in.py"
        stand_in.write_text(STAND_IN, encoding="utf-8")
        output = Path(self._tmp.name) / "server.log"
        row = cells(start_check.check(case, [sys.executable, "-B", str(stand_in), how], self.server, output, limits))
        self.assert_as_found()
        return row[1], row[3]

    def test_rights_taken_back_first_pass_both_starts(self):
        for case in start_check.CASES:
            with self.subTest(case=case.id):
                result, detail = self.start(case, "takes back first")
                self.assertEqual(result, "PASS", detail)
                self.assertIn("in the record: no, on the operator list: no (operators on it: 1)", detail)

    def test_settings_read_first_fail_the_broken_start_alone(self):
        result, detail = self.start(BROKEN, "settings first")
        self.assertEqual(result, "FAIL")
        self.assertIn("still in the record; the right left is still on the operator list;", detail)
        self.assertEqual(self.start(ORDINARY, "settings first")[0], "PASS")

    def test_rights_taken_back_only_by_the_stop_fail_both_starts(self):
        for case in start_check.CASES:
            with self.subTest(case=case.id):
                self.assertEqual(self.start(case, "never takes back")[0], "FAIL")

    def test_a_demo_on_the_shadow_fails_the_ordinary_start_alone(self):
        result, detail = self.start(ORDINARY, "on the shadow")
        self.assertEqual(result, "FAIL")
        self.assertTrue(detail.startswith("the demo did not say that it uses the live record. Seen"), detail)
        self.assertEqual(self.start(BROKEN, "on the shadow")[0], "PASS")

    def test_a_driver_that_is_there_without_the_option_fails_the_start(self):
        result, detail = self.start(ORDINARY, "driver there")
        self.assertEqual(result, "FAIL")
        self.assertTrue(detail.startswith("the start check's driver answered: it is there without its option. Seen"),
                        detail)

    def test_a_driver_that_answers_only_while_the_server_stops_fails_the_start(self):
        result, detail = self.start(ORDINARY, "driver late")
        self.assertEqual(result, "FAIL")
        self.assertTrue(detail.startswith("the start check's driver answered: it is there without its option. Seen"),
                        detail)

    def test_a_right_lost_before_the_plugin_read_it_proves_nothing_and_fails_both_starts(self):
        for case in start_check.CASES:
            with self.subTest(case=case.id):
                result, detail = self.start(case, "loses the right")
                self.assertEqual(result, "FAIL")
                self.assertIn("did not say that its start took the one right back. Seen", detail)
                self.assertIn("in the record: no, on the operator list: no", detail)

    def test_a_server_never_up_fails_when_the_limit_passes_and_is_stopped(self):
        result, detail = self.start(ORDINARY, "never up", start_check.Limits(start=1, stop=60))
        self.assertEqual(result, "FAIL")
        self.assertIn("the server was not up in time", detail)
        self.assertIn("is gone, by its stop command", detail)

    def test_a_server_that_dies_fails_without_waiting_for_the_limit(self):
        result, detail = self.start(ORDINARY, "dies", start_check.Limits(start=600, stop=600))
        self.assertEqual(result, "FAIL")
        self.assertIn("is gone, not by its stop command", detail)

    def test_a_server_that_does_not_stop_is_ended_and_the_start_fails(self):
        result, detail = self.start(ORDINARY, "does not stop", start_check.Limits(start=60, stop=2))
        self.assertEqual(result, "FAIL")
        self.assertIn("did not end by its stop command. Seen", detail)

    def test_the_process_is_gone_after_the_with_statement_even_when_it_is_left_by_an_error(self):
        waits = [sys.executable, "-B", "-c", "import time; time.sleep(600)"]
        with self.assertRaises(ZeroDivisionError):
            with start_check.DemoServer(waits, self.server, Path(self._tmp.name) / "server.log") as running:
                raise ZeroDivisionError
        self.assertTrue(running.gone())

    def test_a_start_that_cannot_be_made_is_a_failed_row_with_the_kind_alone(self):
        row = cells(start_check.check(ORDINARY, [str(self.server / "no-such-program")], self.server,
                                      Path(self._tmp.name) / "server.log"))
        self.assertEqual(row[1], "FAIL")
        self.assertRegex(row[3], r"^the start check itself broke \(\w+\)$")
        self.assert_as_found()


ECHO = '''
import sys
print("ready", flush=True)
for line in sys.stdin:
    if line.strip() == "stop":
        break
    print("answer: " + line.strip(), flush=True)
'''


class SendAndWaitTest(unittest.TestCase):
    """send and wait_for against a stand-in that answers each line it is given."""

    def setUp(self):
        self._tmp = tempfile.TemporaryDirectory()
        self.addCleanup(self._tmp.cleanup)
        self.tmp = Path(self._tmp.name)
        (self.tmp / "echo.py").write_text(ECHO, encoding="utf-8")

    def echo(self):
        return start_check.DemoServer([sys.executable, "-B", str(self.tmp / "echo.py")], self.tmp,
                                      self.tmp / "out.log")

    def test_a_line_sent_is_answered_and_the_answer_found_from_the_index_given(self):
        with self.echo() as running:
            self.assertIsNotNone(running.wait_for(lambda line: "ready" in line, 0, 30))
            mark = len(running.lines)
            running.send("gamerule keep_inventory")
            self.assertEqual(running.wait_for(lambda line: line.startswith("answer: "), mark, 30).strip(),
                             "answer: gamerule keep_inventory")
            self.assertIsNone(running.wait_for(lambda line: "ready" in line, mark, 0.3), "a line before the index")
            self.assertTrue(running.stop(30))

    def test_waiting_ends_at_the_limit_or_when_the_output_ends(self):
        with self.echo() as running:
            started = time.monotonic()
            self.assertIsNone(running.wait_for(lambda line: "never said" in line, 0, 0.5))
            self.assertLess(time.monotonic() - started, 10)
            running.stop(30)
            started = time.monotonic()
            self.assertIsNone(running.wait_for(lambda line: "never said" in line, 0, 600))
            self.assertLess(time.monotonic() - started, 30)


class CommandTest(unittest.TestCase):
    def test_the_ai_loop_is_off_in_both_settings_files_so_its_port_is_never_opened(self):
        for case in start_check.CASES:
            with self.subTest(case=case.id):
                self.assertTrue(case.settings.startswith("ai-loop:\n  enabled: false\n"))

    def test_the_starts_are_given_no_record_option_and_the_lines_are_the_plugins(self):
        self.assertFalse([part for part in start_check.demo_command("java", Path("server/paper-1.jar"))
                          if "records" in part])
        sources = HERE / "src" / "headless" / "java" / "dev" / "hallonia" / "spike" / "paper"
        self.assertIn(f'LINE = "{start_check.DRIVER_ANSWERS}"',
                      (sources / "StartCheckDriver.java").read_text(encoding="utf-8"))
        start_class = HERE / "src" / "main" / "java" / "dev" / "hallonia" / "spike" / "paper" / "CompanionPlugin.java"
        self.assertIn(f'"{start_check.LIVE_IN_USE.removesuffix("LIVE")}"', start_class.read_text(encoding="utf-8"))

    def test_the_world_is_the_checks_own_and_is_given_on_the_command_line(self):
        command = start_check.demo_command("java", Path("server/paper-1.jar"))
        self.assertEqual(command[command.index("--world") + 1], start_check.WORLD)
        # copy-server.sh leaves everything that begins "demo" behind.
        for name in (start_check.WORLD, start_check.BACKUP):
            self.assertTrue(name.startswith("demo"))


if __name__ == "__main__":
    unittest.main()
