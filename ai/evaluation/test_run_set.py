"""Tests for the runner: what it would run, checked with --dry-run. No test starts the stand-in or the AI app.

    python test_run_set.py
"""

import json
import shlex
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).parent))
import run_set  # noqa: E402  (the path line above has to come first)

MODEL = "claude-test-5-5"
REPOSITORY = Path(__file__).resolve().parents[2]
ALLOW_RULE = {"permissions": {"allow": ["mcp__plugin_hallonia_hallonia__*"]}}
PROMPT = ("Start the hallonia companion loop: run the hallonia:companion-minion sub-agent in the foreground and wait "
          "until it ends.")


def dry_run(out, *extra, model=MODEL, runs="2"):
    command = [sys.executable, str(Path(__file__).with_name("run_set.py")), "--model", model, "--runs", runs,
               "--out", str(out), "--dry-run", *extra]
    return subprocess.run(command, capture_output=True, text=True)


def printed(done, what):
    """The command lines printed after '<what>:', split as a shell would split them."""
    prefix = "  %s: " % what
    return [shlex.split(line[len(prefix):]) for line in done.stdout.splitlines() if line.startswith(prefix)]


def value_after(words, flag):
    return words[words.index(flag) + 1] if flag in words else None


class PortTest(unittest.TestCase):
    """The app calls the package's port (default 25580), which the runner cannot change; another port would leave the
    stand-in unheard and send the app's calls to whatever holds 25580."""

    def test_a_port_other_than_the_package_default_is_refused_saying_why(self):
        with tempfile.TemporaryDirectory() as folder:
            done = dry_run(Path(folder, "out"), "--port", "25591")
        self.assertEqual(done.returncode, 2)
        self.assertIn("25580", done.stderr)
        self.assertIn("package", done.stderr)
        self.assertEqual(done.stdout, "")

    def test_the_package_default_is_accepted(self):
        with tempfile.TemporaryDirectory() as folder:
            done = dry_run(Path(folder, "out"), "--port", "25580")
        self.assertEqual(done.returncode, 0, done.stderr)


class DryRunTest(unittest.TestCase):
    def setUp(self):
        self.folder = tempfile.TemporaryDirectory()
        self.addCleanup(self.folder.cleanup)
        self.out = Path(self.folder.name, "out")

    def test_each_run_has_a_stand_in_line_with_the_model_and_its_own_record(self):
        done = dry_run(self.out, "--plugin-dir", str(Path(self.folder.name, "package")))
        self.assertEqual(done.returncode, 0, done.stderr)
        lines = printed(done, "stand-in")
        self.assertEqual(len(lines), 2)
        for number, words in enumerate(lines, 1):
            with self.subTest(run=number):
                self.assertTrue(words[1].endswith("standin_endpoint.py"))
                self.assertEqual(value_after(words, "--model"), MODEL)
                self.assertEqual(value_after(words, "--run-label"), "%s-run%d" % (MODEL, number))
                self.assertEqual(value_after(words, "--record"), str(self.out / ("%s-run%d.jsonl" % (MODEL, number))))
                self.assertEqual(value_after(words, "--port"), "25580")
                self.assertEqual(value_after(words, "--set"), str(Path(run_set.__file__).resolve().with_name("set.json")))

    def test_each_run_has_an_app_line_with_the_package_the_model_and_the_allow_rule(self):
        package = Path(self.folder.name, "package")
        done = dry_run(self.out, "--plugin-dir", str(package))
        lines = printed(done, "app")
        self.assertEqual(len(lines), 2)
        for words in lines:
            self.assertEqual(value_after(words, "-p"), PROMPT)
            self.assertEqual(value_after(words, "--plugin-dir"), str(package))
            self.assertEqual(value_after(words, "--model"), MODEL)
            self.assertEqual(json.loads(value_after(words, "--settings")), ALLOW_RULE)
            self.assertEqual(value_after(words, "--output-format"), "stream-json")
            self.assertIn("--verbose", words)

    def first_app_line(self):
        lines = printed(dry_run(self.out), "app")
        self.assertTrue(lines, "no app line was printed")
        return lines[0]

    def test_the_app_line_sets_the_sub_agent_model_and_forces_it(self):
        words = self.first_app_line()
        self.assertEqual(words[:2], ["CLAUDE_CODE_SUBAGENT_MODEL=" + MODEL, "CLAUDE_CODE_SUBAGENT_MODEL_FORCE=1"])

    def test_each_run_gets_its_own_app_folder_and_output_file_under_out(self):
        done = dry_run(self.out)
        self.assertEqual([line for line in done.stdout.splitlines() if line.startswith("  app folder: ")],
                         ["  app folder: %s" % (self.out / ("%s-run%d-workdir" % (MODEL, n))) for n in (1, 2)])
        self.assertEqual([line for line in done.stdout.splitlines() if line.startswith("  app output: ")],
                         ["  app output: %s" % (self.out / ("%s-run%d.stream.jsonl" % (MODEL, n))) for n in (1, 2)])

    def test_the_package_defaults_to_the_repository_folder(self):
        self.assertEqual(value_after(self.first_app_line(), "--plugin-dir"), str(REPOSITORY / "ai" / "claude-code"))

    def test_a_dry_run_starts_nothing_and_writes_nothing(self):
        done = dry_run(self.out)
        self.assertEqual(done.returncode, 0, done.stderr)
        self.assertFalse(self.out.exists())

    def test_a_model_id_that_cannot_name_a_file_is_refused(self):
        done = dry_run(self.out, model="vendor/model")
        self.assertEqual(done.returncode, 2)
        self.assertIn("vendor/model", done.stderr)

    def test_an_out_folder_that_already_holds_a_record_of_these_runs_is_refused(self):
        self.out.mkdir()
        (self.out / ("%s-run2.jsonl" % MODEL)).write_text("", encoding="utf-8")
        done = dry_run(self.out)
        self.assertEqual(done.returncode, 2)
        self.assertIn("%s-run2.jsonl" % MODEL, done.stderr)

    def test_a_file_in_the_app_folder_of_run_2_only_is_refused_in_a_dry_run_and_left_as_it_is(self):
        # run_set.py line 8: each run starts in "a fresh empty folder"; line 118: "Checked before anything starts,
        # in a dry run too". No record or output file exists; only run 2's folder holds a file.
        workdir = self.out / ("%s-run2-workdir" % MODEL)
        workdir.mkdir(parents=True)
        dummy = workdir / "dummy.txt"
        dummy.write_text("dummy", encoding="utf-8")
        done = dry_run(self.out)
        self.assertEqual(done.returncode, 2)
        self.assertIn("run2-workdir", done.stderr)
        self.assertEqual(done.stdout, "")
        self.assertEqual(dummy.read_text(encoding="utf-8"), "dummy")
        self.assertEqual(sorted(path.name for path in self.out.iterdir()), ["%s-run2-workdir" % MODEL])

    def test_fewer_than_one_run_is_refused(self):
        self.assertEqual(dry_run(self.out, runs="0").returncode, 2)


class EnvironmentTest(unittest.TestCase):
    def test_the_app_environment_sets_both_variables_keeps_the_rest_and_changes_no_one_else(self):
        own = {"PATH": "somewhere"}
        environment = run_set.app_environment(MODEL, own)
        self.assertEqual(environment, {"PATH": "somewhere", "CLAUDE_CODE_SUBAGENT_MODEL": MODEL,
                                       "CLAUDE_CODE_SUBAGENT_MODEL_FORCE": "1"})
        self.assertEqual(own, {"PATH": "somewhere"})


if __name__ == "__main__":
    unittest.main()
