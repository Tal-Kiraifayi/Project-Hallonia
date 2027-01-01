"""The Gradle guard of the NeoForge spike's runs (known issue TD-25): what build.gradle.kts asks before a run writes.

No Gradle runs here (a build needs the game's toolchain). The build file is read as text, and the one rule it calls,
../body-paper/check_server.py, is run on real folders. BUILD_FILE names another build file to read (to see these tests
fail on the one from before the guard). The text is read with comments removed, and text order is not execution order:
what runs first is Gradle's task graph, which only a Gradle run shows.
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
GUARDED_RUNS = ("server", "serverModOff", "checks", "serverTimeMobs")


def strip_comments(text):
    """The build file without // and /* */ comments, so a line commented out does not count."""
    text = re.sub(r"/\*.*?\*/", "", text, flags=re.S)
    return re.sub(r"//[^\n]*", "", text)


def build_text():
    return strip_comments(BUILD.read_text(encoding="utf-8"))


def run_check_server(folder):
    return subprocess.run([sys.executable, "-B", str(CHECK_SERVER), str(folder)], capture_output=True, text=True,
                          timeout=60)


class BuildFileTest(unittest.TestCase):
    def test_the_guard_task_runs_paper_s_script_on_the_run_folder_and_no_copy_of_it(self):
        text = build_text()
        self.assertRegex(text, r'tasks\.register<Exec>\("requireCheckServer"\)')
        self.assertRegex(text, r'commandLine\(python, file\("\.\./body-paper/check_server\.py"\), runFolder\)')
        self.assertFalse((HERE / "check_server.py").exists(), "one rule in one place: no second copy")

    def test_each_guarded_run_and_its_preparation_wait_for_the_guard(self):
        text = build_text()
        self.assertRegex(text, r'listOf\("server", "serverModOff", "checks", "serverTimeMobs"\)\.forEach')
        self.assertIn('tasks.named("prepare${name}Run") { dependsOn(requireCheckServer) }', text)
        self.assertIn('tasks.named("run$name") { dependsOn(requireCheckServer) }', text)

    def test_every_keep_and_restore_of_the_name_files_waits_for_the_guard_and_runs_name_files_py(self):
        text = build_text()
        helper = re.search(r'fun nameFilesTask\(.*?\n\}', text, re.S)
        self.assertIsNotNone(helper)
        self.assertIn("dependsOn(requireCheckServer)", helper.group(0))
        self.assertIn('file("name_files.py"), action, runFolder, *token', helper.group(0))
        for task in ("keepNameFiles", "restoreNameFiles", "restoreNameFilesAfterRun"):
            self.assertRegex(text, r'val %s = nameFilesTask\("%s"' % (task, task))
        self.assertEqual(text.count("tokenFile)") + text.count("tokenFile\n"), 2, "keep and the finalizer share the file")
        self.assertNotIn("randomUUID", text, "the token is made when the task executes")
        self.assertNotIn("name-files-kept", text, "the copy is inside run/, not in build/")

    def test_the_finalizer_is_the_guarded_restore_after_a_run(self):
        self.assertIn("finalizedBy(restoreNameFilesAfterRun)", build_text())

    def test_the_finalizer_started_alone_has_its_own_keep_first(self):
        """Else it takes a killed run's token for its own and throws newer name files away."""
        self.assertRegex(build_text(), r"restoreNameFilesAfterRun\.configure \{\s*dependsOn\(keepNameFiles\)\s*\}")

    def test_a_dependency_line_commented_out_does_not_count(self):
        self.assertEqual(strip_comments('a // dependsOn(requireCheckServer)\nb /* dependsOn(x)\n y */ c'), "a \nb  c")

    def test_a_client_run_and_the_built_jar_run_are_not_asked(self):
        text = build_text()
        guarded = re.search(r'listOf\(([^)]*)\)\.forEach \{ run ->', text)
        self.assertIsNotNone(guarded)
        self.assertEqual(set(re.findall(r'"(\w+)"', guarded.group(1))), set(GUARDED_RUNS))
        self.assertNotIn("serverWithBuiltJar", guarded.group(1))
        self.assertNotIn("client", guarded.group(1).lower())

    def test_the_guard_is_declared_above_the_tasks_that_wait_for_it(self):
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
