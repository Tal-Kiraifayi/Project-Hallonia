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
NAMES_ALL = (USER, NAMES)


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
        self.token = Path(self._tmp.name) / "build" / "name-files-token"

    def write(self, name, text):
        (self.run_folder / name).write_text(text, encoding="utf-8")

    def text(self, name):
        return (self.run_folder / name).read_text(encoding="utf-8")

    def everywhere(self):
        """Every byte string of a file in the run folder or under the kept folder."""
        return {p.read_text(encoding="utf-8") for p in self.run_folder.rglob("*") if p.is_file() and p.name != MARKER}

    def keep(self):
        self.assertEqual(call("keep", self.run_folder, self.token).returncode, 0)

    def finalize(self, token=None):
        return call("restore-after-run", self.run_folder, token or self.token)

    def killed_run(self):
        """usercache.json saved, usernamecache.json absent, then a run that left both changed."""
        self.write(USER, "saved")
        self.keep()
        self.write(USER, "newer")
        self.write(NAMES, "newer2")

    def replaced(self):
        return sorted(p.name for p in self.kept.glob("replaced-*"))

    def steps(self, *args, stop=None):
        """main() in this process; with stop=n its n-th change (from 0) fails, as a kill between two changes. Returns
        the number of changes it made, and whether it was stopped."""
        count = [0]
        real = name_files._step

        def counting(action, *a, **kw):
            if count[0] == stop:
                raise Stop
            count[0] += 1
            return real(action, *a, **kw)
        with mock.patch.object(name_files, "_step", counting), contextlib.redirect_stdout(io.StringIO()):
            try:
                name_files.main([*map(str, args)])
            except Stop:
                return count[0], True
        return count[0], False


class NormalRunTest(RunFolderCase):
    def test_the_run_that_kept_the_files_moves_them_back_deletes_a_new_one_and_removes_its_copy(self):
        self.write(USER, "before")
        self.keep()
        self.write(USER, "the run's")
        self.write(NAMES, "written by the run")
        self.assertEqual(self.finalize().returncode, 0)
        self.assertEqual(self.text(USER), "before")
        self.assertFalse((self.run_folder / NAMES).exists())
        self.assertFalse(self.kept.exists())
        self.assertFalse(self.token.exists())

    def test_a_missing_or_wrong_token_file_recovers_and_throws_nothing_away(self):
        for other in (Path(self._tmp.name) / "none", None):
            with self.subTest(other=other):
                self.setUp()
                self.killed_run()
                if other is None:
                    other = Path(self._tmp.name) / "other"
                    other.write_text("another-start", encoding="utf-8")
                self.assertEqual(self.finalize(other).returncode, 0)
                self.assertEqual(self.text(USER), "saved")
                self.assertTrue({"saved", "newer", "newer2"} <= self.everywhere())


class FinalizerStartedAloneTest(RunFolderCase):
    def test_after_a_killed_run_its_own_keep_comes_first_and_the_newer_files_stay(self):
        """What Gradle runs for restoreNameFilesAfterRun by name: keep, then the finalizer (test_run_guard.py)."""
        self.killed_run()
        self.keep()
        self.assertEqual(self.finalize().returncode, 0)
        self.assertEqual(self.text(USER), "saved")
        self.assertTrue({"saved", "newer", "newer2"} <= self.everywhere())


class OutsideTheScopeTest(RunFolderCase):
    """Not the supported use (one run at a time in a run folder): a second command while the server is still up. What
    these tests show is only that the original X stays readable in replaced-N; the newer files may still be lost."""

    def order(self, second):
        self.write(USER, "X")
        self.keep()
        self.write(USER, "Y")
        second()
        self.write(USER, "Z")
        self.assertEqual(self.finalize().returncode, 0)
        self.assertEqual(self.text(USER), "Z", "the live server's own file is left alone")
        self.assertTrue({"X", "Y", "Z"} <= self.everywhere())
        self.assertEqual((self.kept / "replaced-1" / (USER + ".kept")).read_text(encoding="utf-8"), "X")

    def test_a_restore_while_the_run_is_live_leaves_x_readable(self):
        self.order(lambda: call("restore", self.run_folder))

    def test_a_wrong_token_finalizer_while_the_run_is_live_leaves_x_readable(self):
        other = Path(self._tmp.name) / "other"
        other.write_text("another", encoding="utf-8")
        self.order(lambda: self.finalize(other))

    def test_a_second_keep_while_the_run_is_live_leaves_x_readable(self):
        self.write(USER, "X")
        self.keep()
        self.write(USER, "Y")
        call("keep", self.run_folder, Path(self._tmp.name) / "token-b")
        self.assertTrue({"X", "Y"} <= self.everywhere())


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
        self.keep()
        self.assertEqual((self.kept / USER).read_text(encoding="utf-8"), "saved")
        self.assertEqual(self.replaced(), ["replaced-1"])

    def test_a_folder_only_is_not_pending_work_and_a_leftover_part_is_neither_put_back_nor_deleted(self):
        self.kept.mkdir()
        (self.kept / (USER + ".part")).write_text("half", encoding="utf-8")
        self.write(USER, "mine")
        self.assertEqual(call("restore", self.run_folder).returncode, 0)
        self.assertEqual(self.text(USER), "mine")
        self.assertEqual(self.replaced(), [])
        self.keep()
        self.assertEqual((self.kept / USER).read_text(encoding="utf-8"), "mine")
        self.assertEqual((self.kept / (USER + ".part")).read_text(encoding="utf-8"), "half")

    def test_each_recovery_gets_a_new_folder_and_an_old_one_is_never_touched(self):
        self.killed_run()
        call("restore", self.run_folder)
        self.write(USER, "second run's")
        self.keep()
        self.write(USER, "left again")
        call("restore", self.run_folder)
        self.assertEqual(self.replaced(), ["replaced-1", "replaced-2"])
        self.assertEqual((self.kept / "replaced-1" / USER).read_text(encoding="utf-8"), "newer")
        self.assertEqual((self.kept / "replaced-1" / (USER + ".kept")).read_text(encoding="utf-8"), "saved")


class StopPointTest(RunFolderCase):
    """One run at a time in a run folder. Stop before each single change in turn, then retry: no byte is lost. Counts the stop points it tried."""
    tried = {}

    def every_stop(self, label, action, finalizing=False):
        self.setUp()
        self.killed_run()
        total, stopped = self.steps(action, self.run_folder, *self.extra(action), stop=None)
        self.assertFalse(stopped)
        self.assertGreater(total, 2)
        for stop in range(total):
            with self.subTest(stop=stop):
                self.setUp()
                self.killed_run()
                self.assertEqual(self.steps(action, self.run_folder, *self.extra(action), stop=stop), (stop, True))
                self.assertEqual(call(action, self.run_folder, *self.extra(action)).returncode, 0)
                self.assertEqual(self.text(USER), "saved")
                wanted = {"saved"} if finalizing else {"saved", "newer", "newer2"}
                self.assertTrue(wanted <= self.everywhere())
        StopPointTest.tried[label] = total

    def extra(self, action):
        return [] if action == "restore" else [self.token]

    def test_a_recovery_stopped_before_any_one_of_its_changes_then_retried_loses_nothing(self):
        self.every_stop("restore", "restore")

    def test_a_keep_that_finds_pending_work_stopped_before_any_one_of_its_changes_loses_nothing(self):
        self.every_stop("keep", "keep")

    def test_the_finalizer_stopped_before_any_one_of_its_changes_then_retried_ends_whole(self):
        self.every_stop("finalizer", "restore-after-run", finalizing=True)
        self.assertFalse((self.run_folder / NAMES).exists())
        self.assertFalse(any((self.kept / n).exists() or (self.kept / (n + ".absent")).exists() for n in NAMES_ALL))

    def test_a_keep_with_nothing_pending_stopped_at_any_change_then_retried_keeps_the_file(self):
        self.write(USER, "saved")
        total, _ = self.steps("keep", self.run_folder, self.token)
        for stop in range(total):
            with self.subTest(stop=stop):
                self.setUp()
                self.write(USER, "saved")
                self.assertTrue(self.steps("keep", self.run_folder, self.token, stop=stop)[1])
                self.assertEqual(call("keep", self.run_folder, self.token).returncode, 0)
                self.assertEqual((self.kept / USER).read_text(encoding="utf-8"), "saved")
        StopPointTest.tried["first keep"] = total


class OtherFolderTest(RunFolderCase):
    def test_a_replaced_folder_has_no_copy_so_nothing_is_put_into_it(self):
        self.killed_run()
        other = Path(self._tmp.name) / "run2"
        other.mkdir()
        (other / MARKER).touch()
        (other / USER).write_text("newer, in another folder", encoding="utf-8")
        self.assertEqual(call("restore", other).returncode, 0)
        self.assertEqual(call("restore-after-run", other, self.token).returncode, 0)
        self.assertEqual((other / USER).read_text(encoding="utf-8"), "newer, in another folder")

    def test_no_folder_is_refused_and_none_is_made(self):
        missing = Path(self._tmp.name) / "no-run"
        for args in (["keep", self.token], ["restore"], ["restore-after-run", self.token]):
            done = call(args[0], missing, *args[1:])
            self.assertEqual(done.returncode, 1)
            self.assertIn("is not a folder", done.stderr)
        self.assertFalse(missing.exists())


class RefusedFolderTest(RunFolderCase):
    def check_refused(self):
        for args in (["restore"], ["restore-after-run", self.token], ["keep", self.token]):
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


class ZStopPointCountTest(unittest.TestCase):
    def test_the_stop_points_tried(self):
        print("stop points tried:", StopPointTest.tried, "total", sum(StopPointTest.tried.values()), file=sys.stderr)


if __name__ == "__main__":
    unittest.main()
