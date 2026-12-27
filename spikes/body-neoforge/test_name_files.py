"""name_files.py on real temporary folders: what the checks run keeps aside and puts back in run/ (TD-25)."""

import contextlib
import io
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path
from unittest import mock

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))
import name_files  # noqa: E402  (the path line above has to come first)

MARKER = ".hallonia-check-server"
USER, NAMES = "usercache.json", "usernamecache.json"
TOKEN = "token-of-this-gradle-start"


def call(*args):
    return subprocess.run([sys.executable, "-B", str(HERE / "name_files.py"), *map(str, args)],
                          capture_output=True, text=True, timeout=60)


class Stop(Exception):
    pass


class RunFolderCase(unittest.TestCase):
    def setUp(self):
        self._tmp = tempfile.TemporaryDirectory()
        self.addCleanup(self._tmp.cleanup)
        self.run_folder = Path(self._tmp.name) / "run"
        self.run_folder.mkdir()
        (self.run_folder / MARKER).touch()
        self.kept = self.run_folder / name_files.KEPT

    def write(self, name, text):
        (self.run_folder / name).write_text(text, encoding="utf-8")

    def text(self, name):
        return (self.run_folder / name).read_text(encoding="utf-8")

    def everywhere(self):
        """Every byte string of a file in the run folder or under the kept folder."""
        return {p.read_text(encoding="utf-8") for p in self.run_folder.rglob("*") if p.is_file() and p.name != MARKER}

    def killed_run(self):
        """usercache.json saved, usernamecache.json absent, then a run that left both changed."""
        self.write(USER, "saved")
        self.assertEqual(call("keep", self.run_folder, TOKEN).returncode, 0)
        self.write(USER, "newer")
        self.write(NAMES, "newer2")

    def replaced(self):
        return sorted(p.name for p in self.kept.glob("replaced-*"))

    def stopped_at(self, step, *args):
        """main() with its step-th change failing (counting from 0), as a kill between two changes."""
        count = [0]
        real = name_files._step

        def stop_at(action, *a):
            if count[0] == step:
                raise Stop
            count[0] += 1
            return real(action, *a)
        with mock.patch.object(name_files, "_step", stop_at), contextlib.redirect_stdout(io.StringIO()):
            try:
                name_files.main([*args])
            except Stop:
                return True
        return False


class NormalRunTest(RunFolderCase):
    def test_a_saved_file_is_put_back_a_new_one_deleted_and_the_copy_removed_for_the_run_that_kept_it(self):
        self.write(USER, "before")
        call("keep", self.run_folder, TOKEN)
        self.write(USER, "the run's")
        self.write(NAMES, "written by the run")
        self.assertEqual(call("restore-after-run", self.run_folder, TOKEN).returncode, 0)
        self.assertEqual(self.text(USER), "before")
        self.assertFalse((self.run_folder / NAMES).exists())
        self.assertFalse(self.kept.exists())

    def test_without_the_token_or_with_a_wrong_one_the_files_present_are_kept_not_thrown_away(self):
        for given in ([], ["another-start"]):
            with self.subTest(given=given):
                self.killed_run()
                self.assertEqual(call("restore-after-run", self.run_folder, *given).returncode, 0)
                self.assertEqual(self.text(USER), "saved")
                self.assertTrue({"newer", "newer2"} <= self.everywhere())
                self.setUp()


class RecoveryTest(RunFolderCase):
    def test_a_second_restore_after_a_restore_changes_nothing(self):
        self.killed_run()
        call("restore", self.run_folder)
        self.write(USER, "written after the restore")
        call("restore", self.run_folder)
        self.assertEqual(self.text(USER), "written after the restore")
        self.assertEqual(self.replaced(), ["replaced-1"])

    def test_the_next_keep_after_a_restore_keeps_what_is_there_and_makes_no_replaced_folder(self):
        self.killed_run()
        call("restore", self.run_folder)
        call("keep", self.run_folder, "next-start")
        self.assertEqual((self.kept / USER).read_text(encoding="utf-8"), "saved")
        self.assertEqual(self.replaced(), ["replaced-1"])

    def test_a_folder_only_is_not_pending_work_and_a_leftover_part_is_never_put_back(self):
        self.kept.mkdir()
        (self.kept / (USER + ".part")).write_text("half", encoding="utf-8")
        self.write(USER, "mine")
        self.assertEqual(call("restore", self.run_folder).returncode, 0)
        self.assertEqual(self.text(USER), "mine")
        self.assertEqual(self.replaced(), [])
        call("keep", self.run_folder, TOKEN)
        self.assertEqual((self.kept / USER).read_text(encoding="utf-8"), "mine")

    def test_each_recovery_gets_a_new_folder_and_an_old_one_is_never_touched(self):
        self.killed_run()
        call("restore", self.run_folder)
        self.write(USER, "second run's")
        call("keep", self.run_folder, "t2")
        self.write(USER, "left again")
        call("restore", self.run_folder)
        self.assertEqual(self.replaced(), ["replaced-1", "replaced-2"])
        self.assertEqual((self.kept / "replaced-1" / USER).read_text(encoding="utf-8"), "newer")
        self.assertEqual((self.kept / "replaced-2" / USER).read_text(encoding="utf-8"), "left again")


class StopPointTest(RunFolderCase):
    def every_stop(self, action, extra, expected_points):
        """Stop before each single change in turn, retry, and ask that no byte is lost."""
        for step in range(expected_points):
            with self.subTest(step=step):
                self.setUp()
                self.killed_run()
                args = [action, self.run_folder, *extra]
                self.assertTrue(self.stopped_at(step, *args), "the recovery has this many changes")
                self.assertEqual(call(*args).returncode, 0)
                self.assertTrue({"saved", "newer", "newer2"} <= self.everywhere())
                self.assertFalse(self.stopped_at(expected_points, *args), "and no more")

    def test_a_restore_stopped_before_any_one_of_its_four_changes_then_retried_loses_nothing(self):
        self.every_stop("restore", [], 4)

    def test_a_keep_that_finds_pending_work_stopped_before_any_one_of_its_four_changes_loses_nothing(self):
        self.every_stop("keep", ["next"], 4)

    def test_a_retried_restore_ends_as_an_undisturbed_one_does(self):
        self.killed_run()
        self.stopped_at(2, "restore", self.run_folder)
        call("restore", self.run_folder)
        self.assertEqual(self.text(USER), "saved")
        self.assertFalse((self.run_folder / NAMES).exists())
        self.assertEqual(sorted(p.name for p in self.kept.iterdir() if p.is_file()), ["token"])

    def test_the_run_s_own_restore_stopped_between_its_two_changes_then_retried_ends_whole(self):
        self.killed_run()
        self.assertTrue(self.stopped_at(1, "restore-after-run", self.run_folder, TOKEN))
        call("restore-after-run", self.run_folder, TOKEN)
        self.assertEqual(self.text(USER), "saved")
        self.assertFalse((self.run_folder / NAMES).exists())
        self.assertFalse(self.kept.exists())


class OtherFolderTest(RunFolderCase):
    def test_a_replaced_folder_has_no_copy_so_nothing_is_put_into_it(self):
        self.killed_run()
        other = Path(self._tmp.name) / "run2"
        other.mkdir()
        (other / MARKER).touch()
        (other / USER).write_text("newer, in another folder", encoding="utf-8")
        for args in (["restore"], ["restore-after-run", TOKEN], ["keep", "x"]):
            self.assertEqual(call(args[0], other, *args[1:]).returncode, 0)
        self.assertEqual((other / USER).read_text(encoding="utf-8"), "newer, in another folder")

    def test_no_folder_means_nothing_to_do_and_none_is_made(self):
        missing = Path(self._tmp.name) / "no-run"
        for action in ("keep", "restore", "restore-after-run"):
            done = call(action, missing)
            self.assertEqual(done.returncode, 1)
            self.assertIn("is not a folder", done.stderr)
        self.assertFalse(missing.exists())


class RefusedFolderTest(RunFolderCase):
    def check_refused(self):
        for args in (["restore"], ["restore-after-run", TOKEN], ["keep", TOKEN]):
            done = call(args[0], self.run_folder, *args[1:])
            self.assertEqual(done.returncode, 1, args)
            self.assertIn("refused", done.stderr)
        self.assertEqual(self.text(USER), "newer")
        self.assertEqual(self.replaced(), [])

    def test_an_unmarked_folder_is_refused_by_all_three_even_with_a_copy_there(self):
        self.killed_run()
        (self.run_folder / MARKER).unlink()
        self.check_refused()

    def test_a_folder_holding_town_is_refused_by_all_three_even_when_marked(self):
        self.killed_run()
        (self.run_folder / "town").mkdir()
        self.check_refused()


if __name__ == "__main__":
    unittest.main()
