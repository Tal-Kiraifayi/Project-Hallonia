"""Tests for the guard that keeps a full run of the checks out of a server folder that is not a check server's.

What is shown: a folder with no marker is refused; a folder holding the played copy's world folder is refused even with a
marker in it; a check server copy-server.sh made is let through and the test server make-town-server.sh made is not;
the guard opens no file, so the refusal can hold no value from a settings file; and on the Gradle side the run path
refuses before it writes anything while installPlugin still puts the plugin into any folder.

    python test_check_server.py

The Gradle tests build the plugin, as CI's job does before it runs these tests, and give the build this interpreter
(-Ppython). The settings files here are made up.
"""

import builtins
import io
import os
import re
import shutil
import subprocess
import sys
import tempfile
import unittest
import zipfile
from pathlib import Path
from unittest import mock

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))
import check_server  # noqa: E402  (the path line above has to come first)

PROPERTIES = "server" + ".properties"
MADE_UP = "MadeUpTestValueNotASecret0123456789abcd"


def bash():
    """Git Bash on Windows, bash elsewhere. These tests fail without one rather than skip: a check that cannot run
    fails."""
    return shutil.which("bash")


class FolderCase(unittest.TestCase):
    """One temporary folder laid out as a server folder, with a made-up settings file in it."""

    def setUp(self):
        self._tmp = tempfile.TemporaryDirectory()
        self.addCleanup(self._tmp.cleanup)
        self.tmp = Path(self._tmp.name)
        self.server = self.tmp / "server"
        self.server.mkdir()
        (self.server / PROPERTIES).write_text(f"server-port=1\nrcon.password={MADE_UP}\n", encoding="utf-8")

    def mark(self):
        """Created directly, as copy-server.sh writes it: an empty file."""
        (self.server / check_server.MARKER).touch()

    def hold_a_played_world(self):
        (self.server / check_server.PLAYED_WORLD).mkdir()
        (self.server / check_server.PLAYED_WORLD / "level.dat").write_bytes(b"made up")

    def cli(self, folder):
        return subprocess.run([sys.executable, "-B", str(HERE / "check_server.py"), str(folder)],
                              capture_output=True, text=True, timeout=60)


class RefusalTest(FolderCase):
    def test_a_folder_with_no_marker_is_refused_and_the_line_says_how_a_folder_is_marked(self):
        why = check_server.refusal(self.server)
        self.assertIsNotNone(why)
        self.assertTrue(why.startswith("refused: "), why)
        self.assertIn("is not marked as a check server", why)
        self.assertIn(f"create an empty file named {check_server.MARKER} in it", why)

    def test_a_marked_folder_is_let_through(self):
        self.mark()
        self.assertIsNone(check_server.refusal(self.server))

    def test_a_folder_holding_the_played_copys_world_is_refused_even_with_a_marker_copied_in(self):
        self.hold_a_played_world()
        self.mark()
        why = check_server.refusal(self.server)
        self.assertIsNotNone(why)
        self.assertIn(f"holds {check_server.PLAYED_WORLD}/", why)

    def test_a_folder_that_is_not_there_is_refused(self):
        why = check_server.refusal(self.tmp / "no-such-folder")
        self.assertIsNotNone(why)
        self.assertIn("is not a folder", why)

    def test_an_undo_is_let_into_an_unmarked_folder_but_never_into_a_played_one(self):
        self.assertIsNone(check_server.refusal(self.server, undoing=True))
        self.hold_a_played_world()
        self.mark()
        self.assertIsNotNone(check_server.refusal(self.server, undoing=True))

    def test_the_guard_opens_no_file_so_nothing_a_settings_file_holds_can_reach_its_line(self):
        def no_reading(*_, **__):
            raise AssertionError("the guard opened a file")
        layouts = (("unmarked", lambda: None), ("marked", self.mark), ("played", self.hold_a_played_world))
        for name, lay_out in layouts:
            with self.subTest(layout=name):
                lay_out()
                with mock.patch.object(builtins, "open", no_reading), mock.patch.object(io, "open", no_reading), \
                        mock.patch.object(os, "open", no_reading), mock.patch.object(Path, "open", no_reading), \
                        mock.patch.object(Path, "read_text", no_reading), \
                        mock.patch.object(Path, "read_bytes", no_reading), \
                        mock.patch.object(os, "scandir", no_reading), mock.patch.object(os, "listdir", no_reading):
                    why = check_server.refusal(self.server)
                self.assertNotIn(MADE_UP, why or "")


class CommandLineTest(FolderCase):
    def test_an_unmarked_folder_exits_with_the_refusal_on_its_own_line_and_no_settings_value(self):
        done = self.cli(self.server)
        self.assertEqual(done.returncode, 1)
        self.assertEqual(done.stdout, "")
        self.assertEqual(len(done.stderr.splitlines()), 1, done.stderr)
        self.assertIn("is not marked as a check server", done.stderr)
        self.assertNotIn(MADE_UP, done.stdout + done.stderr)

    def test_a_played_copy_with_a_marker_exits_refused_and_prints_no_settings_value(self):
        self.hold_a_played_world()
        self.mark()
        done = self.cli(self.server)
        self.assertEqual(done.returncode, 1)
        self.assertIn(f"holds {check_server.PLAYED_WORLD}/", done.stderr)
        self.assertNotIn(MADE_UP, done.stdout + done.stderr)

    def test_a_marked_folder_exits_zero_and_says_nothing(self):
        self.mark()
        done = self.cli(self.server)
        self.assertEqual((done.returncode, done.stdout, done.stderr), (0, "", ""))

    def test_a_call_without_one_folder_prints_the_usage(self):
        done = subprocess.run([sys.executable, "-B", str(HERE / "check_server.py")], capture_output=True, text=True)
        self.assertEqual(done.returncode, 2)
        self.assertIn("usage", done.stderr)


class MadeByTheScriptsTest(FolderCase):
    """Folders made as a person makes them: by running the product's own scripts on a made-up source."""

    def setUp(self):
        super().setUp()
        self.assertIsNotNone(bash(), "no bash on this machine: these tests cannot run")

    def run_script(self, name, *args, cwd):
        return subprocess.run([bash(), str(cwd / name), *map(str, args)], capture_output=True, text=True, timeout=60,
                              cwd=cwd)

    def test_a_check_server_made_by_the_copy_script_is_let_through(self):
        work = self.tmp / "worktree"
        work.mkdir()
        shutil.copy(HERE / "copy-server.sh", work)
        done = self.run_script("copy-server.sh", self.server, "25786", cwd=work)
        self.assertEqual(done.returncode, 0, done.stderr)
        self.assertTrue((work / "server" / check_server.MARKER).is_file())
        self.assertIsNone(check_server.refusal(work / "server"))

    def test_the_test_server_made_by_the_town_script_is_refused_even_from_a_marked_source(self):
        self.mark()
        world = self.tmp / "saved-world"
        world.mkdir()
        (world / "level.dat").write_bytes(b"made up")
        shutil.copy(HERE / "make-town-server.sh", self.tmp)
        done = self.run_script("make-town-server.sh", self.server, world, "25787", cwd=self.tmp)
        self.assertEqual(done.returncode, 0, done.stderr)
        town = self.tmp / "server-town"
        self.assertFalse((town / check_server.MARKER).exists(), "the town script carried the marker over")
        self.assertIsNotNone(check_server.refusal(town))


class GradleCase(unittest.TestCase):
    """Gradle against a temporary folder with no marker and no server jar, so nothing can ever start in it."""

    def setUp(self):
        self._tmp = tempfile.TemporaryDirectory()
        self.addCleanup(self._tmp.cleanup)
        self.folder = Path(self._tmp.name) / "not-a-check-server"
        self.folder.mkdir()
        (self.folder / PROPERTIES).write_text(f"server-port=1\nrcon.password={MADE_UP}\n", encoding="utf-8")

    def gradle(self, *tasks, python=sys.executable):
        """The build's own tasks, with this test's interpreter as the one they run Python with: a runner may have
        python3 and no python. Each call is held well inside CI's 15 minutes for the whole job."""
        wrapper = HERE / ("gradlew.bat" if os.name == "nt" else "gradlew")
        return subprocess.run([str(wrapper), "--console=plain", *tasks, f"-PserverDir={self.folder}",
                               f"-Ppython={python}"], cwd=HERE, capture_output=True, text=True, timeout=240)

    def everything(self):
        return sorted(path.relative_to(self.folder).as_posix() for path in self.folder.rglob("*"))

    def assert_refused_and_untouched(self, *tasks):
        before = self.everything()
        done = self.gradle(*tasks)
        said = done.stdout + done.stderr
        self.assertNotEqual(done.returncode, 0, said)
        self.assertIn("is not marked as a check server", said)
        self.assertNotIn(MADE_UP, said)
        self.assertEqual(self.everything(), before, "the run wrote in a folder it refused")
        self.assertFalse((self.folder / "plugins").exists())


class GradleTest(GradleCase):
    def test_the_run_path_refuses_an_unmarked_folder_before_it_writes_anything(self):
        self.assert_refused_and_untouched("headlessChecks")

    def test_with_continue_too_no_task_of_the_run_writes_in_a_refused_folder(self):
        # --continue runs every task that does not depend on the one that failed, so only a dependency holds here.
        self.assert_refused_and_untouched("--continue", "headlessChecks")

    def test_the_normal_start_check_refuses_an_unmarked_folder_before_it_writes_anything(self):
        self.assert_refused_and_untouched("--continue", "normalStartCheck")

    def start_class_installed(self):
        """The start class of the one jar in the plugins folder."""
        [jar] = (self.folder / "plugins").iterdir()
        self.assertEqual(jar.name, "hallonia-body-spike.jar")
        with zipfile.ZipFile(jar) as opened:
            descriptor = opened.read("plugin.yml").decode("utf-8")
        return re.search(r"^main: .*\.(\w+)\r?$", descriptor, re.MULTILINE).group(1)

    def test_a_run_installs_the_checks_jar_in_the_owners_jars_place_and_back(self):
        (self.folder / check_server.MARKER).touch()
        for task, start_class in (("installPlugin", "CompanionPlugin"), ("installPluginForChecks", "SpikePlugin"),
                                  ("installPluginForNormalStart", "CompanionPlugin")):
            with self.subTest(task=task):
                done = self.gradle(task)
                self.assertEqual(done.returncode, 0, done.stdout + done.stderr)
                self.assertEqual(self.start_class_installed(), start_class)

    def test_the_guard_runs_with_the_interpreter_it_is_given(self):
        (self.folder / check_server.MARKER).touch()
        self.assertEqual(self.gradle("requireCheckServer").returncode, 0)
        done = self.gradle("requireCheckServer", python=str(self.folder / "no-such-python"))
        self.assertNotEqual(done.returncode, 0, "the build did not use the interpreter it was given")

    def test_install_plugin_still_puts_the_plugin_into_any_folder(self):
        done = self.gradle("installPlugin")
        self.assertEqual(done.returncode, 0, done.stdout + done.stderr)
        self.assertIn("plugins/hallonia-body-spike.jar", self.everything())
        self.assertNotIn("requireCheckServer", done.stdout)

    def test_install_plugin_still_puts_the_plugin_into_a_folder_holding_a_played_world(self):
        # The test server's case: redeploy.sh installs into the folder make-town-server.sh made, which holds town/.
        (self.folder / check_server.PLAYED_WORLD).mkdir()
        done = self.gradle("installPlugin")
        self.assertEqual(done.returncode, 0, done.stdout + done.stderr)
        self.assertIn("plugins/hallonia-body-spike.jar", self.everything())


if __name__ == "__main__":
    unittest.main()
