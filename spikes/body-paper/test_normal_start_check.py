"""Tests for the normal start check: what each combination of facts is judged to, and whole runs against a stand-in for
the server. No Minecraft server, no Gradle.

    python test_normal_start_check.py
"""

import json
import subprocess
import sys
import tempfile
import unittest
from dataclasses import replace
from pathlib import Path

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))
import check_server  # noqa: E402  (the path line above has to come first)
import demo_start_check as start_check  # noqa: E402
import normal_start_check as check  # noqa: E402

OFF = check.Shown(up=True, stayed_up=True, ended_by_stop=True, not_started=True, start_mode_error=True, normal_start=False, ready=False,
                  failed=False, difficulty="Easy", operators=1, operators_changed=False)
NORMAL = replace(OFF, not_started=False, normal_start=True, ready=True)

# Plays the server. Its first argument says whether the plugin is off, the second how the plugin behaves.
STAND_IN = '''
import json, re, socket, sys
from pathlib import Path
off, how = sys.argv[1] == "off", sys.argv[2]
difficulty = "Peaceful" if how == "peaceful anyway" else "Hard"
def say(line):
    print("[00:00:00 INFO]: " + line, flush=True)
config = Path("plugins/Hallonia/config.yml").read_text(encoding="utf-8")
assert "enabled" not in config
port = int(re.search(r"port: (\\d+)", config).group(1))
held = None
if off:
    say("[Hallonia] HALLONIA|not started: made up")
    say("[Hallonia] HALLONIA|error|start-mode|made up")
else:
    if how == "sets peaceful":
        difficulty = "Peaceful"
    if how == "makes operators":
        Path("ops.json").write_text(json.dumps([{"uuid": "a"}, {"uuid": "b"}]), encoding="utf-8")
    say("[Hallonia] HALLONIA|normal start: made up")
    say("[Hallonia] HALLONIA|demo|ready: made up")
    if how == "listens":
        held = socket.socket()
        held.bind(("127.0.0.1", port))
        held.listen()
        say("[Hallonia] HALLONIA|ai-loop|listening|127.0.0.1:" + str(port))
    elif how != "says nothing of the loop":
        say("[Hallonia] HALLONIA|ai-loop|off|ai-loop.enabled is false; port " + str(port) + " not opened."
            + ' To switch it on, put "enabled: true" under "ai-loop:" in the config.yml')
    if how == "writes a token":
        Path("plugins/Hallonia/token.txt").write_text("x", encoding="utf-8")
say('Done (1.234s)! For help, type "help"')
if how == "stops the server" and not off:
    sys.exit(0)
for line in sys.stdin:
    if line.strip() == "difficulty":
        say("The difficulty is " + difficulty + "\\x1b[m")
    if line.strip() == "stop":
        break
'''


class JudgingTest(unittest.TestCase):
    def test_the_same_answers_with_and_without_the_plugin_are_a_pass(self):
        self.assertEqual([], check.problems(OFF, NORMAL))

    def test_each_fact_that_is_wrong_is_said_by_itself(self):
        for off, normal, said in (
                (OFF, replace(NORMAL, difficulty="Hard"), "was Easy without the plugin and Hard with it"),
                (OFF, replace(NORMAL, operators_changed=True), "the operator list changed with no flag"),
                (OFF, replace(NORMAL, stayed_up=False), "ended by itself with no flag"),
                (OFF, replace(NORMAL, up=False), "not up in time with no flag"),
                (OFF, replace(NORMAL, ended_by_stop=False), "did not end by its stop command with no flag"),
                (OFF, replace(NORMAL, difficulty=None), "did not say its difficulty with no flag"),
                (OFF, replace(NORMAL, normal_start=False), "did not start its normal start"),
                (OFF, replace(NORMAL, ready=False), "did not start its normal start"),
                (OFF, replace(NORMAL, failed=True), "did not start its normal start"),
                (replace(OFF, not_started=False), NORMAL, "nothing to compare with"),
                (replace(OFF, start_mode_error=False), NORMAL, "no line of the known error start-mode"),
                (replace(OFF, difficulty="Peaceful"), replace(NORMAL, difficulty="Peaceful"), "proves nothing")):
            with self.subTest(said=said):
                [problem] = check.problems(off, normal)
                self.assertIn(said, problem)


class WholeRunTest(unittest.TestCase):
    def setUp(self):
        self._tmp = tempfile.TemporaryDirectory()
        self.addCleanup(self._tmp.cleanup)
        self.server = Path(self._tmp.name) / "server"
        (self.server / start_check.PLUGIN_FOLDER).mkdir(parents=True)
        (self.server / check_server.MARKER).touch()
        (self.server / start_check.SETTINGS).write_text("ai-loop:\n  port: 1234\n", encoding="utf-8")
        (self.server / start_check.OPERATORS).write_text(json.dumps([{"uuid": "a"}]), encoding="utf-8")

    def run_with(self, how):
        stand_in = Path(self._tmp.name) / "stand_in.py"
        stand_in.write_text(STAND_IN, encoding="utf-8")
        starts = [[sys.executable, "-B", str(stand_in), off, how] for off in ("off", "no flag")]
        found, _ = check.compare(starts, self.server, Path(self._tmp.name) / "logs",
                                 start_check.Limits(start=60, stop=60), stays_up=0.5)
        self.assertIn("1234", (self.server / start_check.SETTINGS).read_text(encoding="utf-8"))
        self.assertFalse(start_check.backup_folder(self.server).exists())
        return found

    def test_a_plugin_that_changes_nothing_passes(self):
        self.assertEqual([], self.run_with("changes nothing"))

    def test_a_plugin_that_does_what_the_demo_or_the_checks_do_fails(self):
        for how, said in (("sets peaceful", "the difficulty was Hard without the plugin and Peaceful with it"),
                          ("makes operators", "the operator list changed"), ("stops the server", "ended by itself"),
                          ("peaceful anyway", "proves nothing"),
                          ("listens", "something listens on the AI port"),
                          ("says nothing of the loop", "does not say the AI loop is off"),
                          ("writes a token", "token.txt")):
            with self.subTest(how=how):
                problems = self.run_with(how)
                self.assertIn(said, " ".join(problems))

    def test_a_folder_that_is_no_check_servers_is_refused_and_nothing_is_written(self):
        (self.server / check_server.MARKER).unlink()
        found = sorted(self.server.rglob("*"))
        done = subprocess.run([sys.executable, "-B", str(HERE / "normal_start_check.py"), "no-java",
                               str(self.server / "paper-1.jar"), str(self.server / "logs")],
                              capture_output=True, text=True)
        self.assertEqual(done.returncode, 1)
        self.assertIn("is not marked as a check server", done.stderr)
        self.assertEqual(sorted(self.server.rglob("*")), found)


class SharedWithThePluginTest(unittest.TestCase):
    def test_the_lines_are_the_plugins_and_no_flag_is_no_flag(self):
        plugin = (HERE / "src" / "main" / "java" / "dev" / "hallonia" / "spike" / "paper"
                  / "CompanionPlugin.java").read_text(encoding="utf-8")
        self.assertIn(f'"{check.NORMAL_START}', plugin)
        self.assertIn(f'"{check.NOT_STARTED}', plugin)
        self.assertIn("KnownError.START_MODE.line()", plugin)
        self.assertFalse([part for part in check.command("java", Path("paper-1.jar")) if "hallonia" in part])


if __name__ == "__main__":
    unittest.main()
