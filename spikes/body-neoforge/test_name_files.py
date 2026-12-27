"""name_files.py on real temporary folders: what the checks run keeps aside and puts back in run/ (TD-25)."""

import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))
import name_files  # noqa: E402  (the path line above has to come first)

MARKER = ".hallonia-check-server"
USER, NAMES = "usercache.json", "usernamecache.json"


def call(action, folder):
    return subprocess.run([sys.executable, "-B", str(HERE / "name_files.py"), action, str(folder)],
                          capture_output=True, text=True, timeout=60)


class RunFolderCase(unittest.TestCase):
    def setUp(self):
        self._tmp = tempfile.TemporaryDirectory()
        self.addCleanup(self._tmp.cleanup)
        self.run_folder = Path(self._tmp.name) / "run"
        self.run_folder.mkdir()
        (self.run_folder / MARKER).touch()

    def write(self, name, text):
        (self.run_folder / name).write_text(text, encoding="utf-8")

    def text(self, name):
        return (self.run_folder / name).read_text(encoding="utf-8")

    def kept(self):
        return self.run_folder / name_files.KEPT


class NormalRunTest(RunFolderCase):
    def test_a_saved_file_is_put_back_and_one_that_was_absent_is_deleted_again(self):
        self.write(USER, "before")
        self.assertEqual(call("keep", self.run_folder).returncode, 0)
        self.write(USER, "the run's")
        self.write(NAMES, "written by the run")
        self.assertEqual(call("restore-after-run", self.run_folder).returncode, 0)
        self.assertEqual(self.text(USER), "before")
        self.assertFalse((self.run_folder / NAMES).exists())
        self.assertFalse(self.kept().exists())

    def test_the_copy_lives_inside_the_run_folder_it_was_taken_from(self):
        self.write(USER, "before")
        call("keep", self.run_folder)
        self.assertEqual((self.kept() / USER).read_text(encoding="utf-8"), "before")


class KilledRunTest(RunFolderCase):
    def test_the_next_start_keeps_what_is_there_beside_the_copy_and_says_so(self):
        self.write(USER, "before")
        call("keep", self.run_folder)
        self.write(USER, "left by the killed run")
        self.write(NAMES, "also left")
        done = call("keep", self.run_folder)
        self.assertEqual(done.returncode, 0)
        self.assertIn("killed run", done.stdout)
        self.assertEqual((self.kept() / "replaced" / USER).read_text(encoding="utf-8"), "left by the killed run")
        self.assertEqual((self.kept() / "replaced" / NAMES).read_text(encoding="utf-8"), "also left")
        self.assertEqual(self.text(USER), "before")
        self.assertFalse((self.run_folder / NAMES).exists())

    def test_a_direct_restore_does_the_same(self):
        self.write(USER, "before")
        call("keep", self.run_folder)
        self.write(USER, "newer")
        done = call("restore", self.run_folder)
        self.assertEqual(done.returncode, 0)
        self.assertEqual(self.text(USER), "before")
        self.assertEqual((self.kept() / "replaced" / USER).read_text(encoding="utf-8"), "newer")


class OtherFolderTest(RunFolderCase):
    def test_a_replaced_folder_has_no_copy_so_a_restore_changes_nothing(self):
        self.write(USER, "before")
        call("keep", self.run_folder)
        other = Path(self._tmp.name) / "run2"
        other.mkdir()
        (other / MARKER).touch()
        (other / USER).write_text("newer, in another folder", encoding="utf-8")
        for action in ("restore", "restore-after-run", "keep"):
            self.assertEqual(call(action, other).returncode, 0)
        self.assertEqual((other / USER).read_text(encoding="utf-8"), "newer, in another folder")

    def test_no_folder_means_nothing_to_do_and_none_is_made(self):
        missing = Path(self._tmp.name) / "no-run"
        for action in ("keep", "restore", "restore-after-run"):
            done = call(action, missing)
            self.assertEqual(done.returncode, 1)
            self.assertIn("is not a folder", done.stderr)
        self.assertFalse(missing.exists())


class RefusedFolderTest(RunFolderCase):
    def keep_a_copy_then(self, undo):
        self.write(USER, "before")
        call("keep", self.run_folder)
        self.write(USER, "newer")
        undo()

    def check_refused(self):
        for action in ("restore", "restore-after-run", "keep"):
            done = call(action, self.run_folder)
            self.assertEqual(done.returncode, 1, action)
            self.assertIn("refused", done.stderr)
        self.assertEqual(self.text(USER), "newer")
        self.assertFalse((self.kept() / "replaced").exists())

    def test_an_unmarked_folder_is_refused_by_all_three_even_with_a_copy_there(self):
        self.keep_a_copy_then(lambda: (self.run_folder / MARKER).unlink())
        self.check_refused()

    def test_a_folder_holding_town_is_refused_by_all_three_even_when_marked(self):
        self.keep_a_copy_then(lambda: (self.run_folder / "town").mkdir())
        self.check_refused()


if __name__ == "__main__":
    unittest.main()
