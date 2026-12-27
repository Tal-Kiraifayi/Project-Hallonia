"""The Gradle guard of the NeoForge spike's runs (known issue TD-25): what build.gradle.kts asks before a run writes.

No Gradle runs here (a build needs the game's toolchain). The build file is read as text, and the one rule it calls,
../body-paper/check_server.py, is run on real folders. BUILD_FILE names another build file to read (to see these tests
fail on the one from before the guard).
"""

import os
import re
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

HERE = Path(__file__).resolve().parent
CHECK_SERVER = HERE.parent / "body-paper" / "check_server.py"
BUILD = Path(os.environ.get("BUILD_FILE", HERE / "build.gradle.kts"))
MARKER = ".hallonia-check-server"

# The runs that write in run/, and the tasks that touch run/ before them.
GUARDED_RUNS = ("server", "serverModOff", "checks")


def build_text():
    return BUILD.read_text(encoding="utf-8")


def run_check_server(folder):
    return subprocess.run([sys.executable, "-B", str(CHECK_SERVER), str(folder)], capture_output=True, text=True,
                          timeout=60)


class BuildFileTest(unittest.TestCase):
    def test_the_guard_task_runs_paper_s_script_on_the_run_folder_and_no_copy_of_it(self):
        text = build_text()
        self.assertRegex(text, r'tasks\.register<Exec>\("requireCheckServer"\)')
        self.assertRegex(text, r'commandLine\("python", file\("\.\./body-paper/check_server\.py"\), runFolder\)')
        self.assertFalse((HERE / "check_server.py").exists(), "one rule in one place: no second copy")

    def test_each_guarded_run_and_its_preparation_wait_for_the_guard(self):
        text = build_text()
        self.assertRegex(text, r'listOf\("server", "serverModOff", "checks"\)\.forEach')
        self.assertIn('tasks.named("prepare${name}Run") { dependsOn(requireCheckServer) }', text)
        self.assertIn('tasks.named("run$name") { dependsOn(requireCheckServer) }', text)

    def test_the_tasks_that_write_the_name_files_in_run_wait_for_the_guard(self):
        text = build_text()
        for task in ("keepNameFiles", "restoreNameFiles"):
            body = re.search(r'val %s = tasks\.register\("%s"\) \{(.*?)\n    doLast' % (task, task), text, re.S)
            self.assertIsNotNone(body, task)
            self.assertIn("dependsOn(requireCheckServer)", body.group(1), task)

    def test_a_client_run_and_the_built_jar_run_are_not_asked(self):
        text = build_text()
        guarded = re.search(r'listOf\(([^)]*)\)\.forEach \{ run ->', text)
        self.assertIsNotNone(guarded)
        self.assertEqual(set(re.findall(r'"(\w+)"', guarded.group(1))), set(GUARDED_RUNS))
        self.assertNotIn("serverWithBuiltJar", guarded.group(1))
        self.assertNotIn("client", guarded.group(1).lower())

    def test_the_guard_runs_before_the_name_files_are_kept_and_the_run_is_judged(self):
        text = build_text()
        self.assertLess(text.index('"requireCheckServer"'), text.index('val keepNameFiles'))


class RunFolderTest(unittest.TestCase):
    def setUp(self):
        self._tmp = tempfile.TemporaryDirectory()
        self.addCleanup(self._tmp.cleanup)
        self.run_folder = Path(self._tmp.name) / "run"
        self.run_folder.mkdir()

    def test_a_run_folder_without_the_marker_is_refused_and_the_line_says_how_to_mark_it(self):
        done = run_check_server(self.run_folder)
        self.assertEqual(done.returncode, 1)
        self.assertIn("is not marked as a check server", done.stderr)
        self.assertIn(MARKER, done.stderr)
        self.assertEqual(sorted(p.name for p in self.run_folder.iterdir()), [])

    def test_a_marked_run_folder_is_let_through(self):
        (self.run_folder / MARKER).touch()
        done = run_check_server(self.run_folder)
        self.assertEqual((done.returncode, done.stdout, done.stderr), (0, "", ""))

    def test_a_marked_run_folder_holding_a_played_world_is_refused(self):
        (self.run_folder / MARKER).touch()
        (self.run_folder / "town").mkdir()
        self.assertEqual(run_check_server(self.run_folder).returncode, 1)


if __name__ == "__main__":
    unittest.main()
