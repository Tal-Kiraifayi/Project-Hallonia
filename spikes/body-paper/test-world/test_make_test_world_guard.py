"""Tests for the guard make-test-world.sh asks before it writes in a server folder (known issue TD-25).

The script moves a world aside and edits and puts back the settings file in the folder it is given, so it asks
../check_server.py first, as the run of the checks does (TD-24). What is shown: an unmarked folder, and a folder that
holds the played copy's world, are refused with one line and nothing in them is touched; a marked folder is let past
the guard. The folders and settings files here are made up, in a temporary directory.

    python test_make_test_world_guard.py
"""

import os
import shutil
import stat
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE.parent))
import check_server  # noqa: E402  (the path line above has to come first)

SETTINGS = "server" + ".properties"
SETTINGS_TEXT = "level-seed=1\ngenerate-structures=true\nlevel-type=normal\n"


class MakeTestWorldGuardTest(unittest.TestCase):
    def setUp(self):
        self.bash = shutil.which("bash")
        self.assertIsNotNone(self.bash, "bash is needed: a check that cannot run fails")
        self._tmp = tempfile.TemporaryDirectory()
        self.addCleanup(self._tmp.cleanup)
        self.tmp = Path(self._tmp.name)
        self.server = self.tmp / "server"
        self.server.mkdir()
        (self.server / SETTINGS).write_text(SETTINGS_TEXT, encoding="utf-8")
        (self.server / "paper-made-up.jar").write_bytes(b"")
        (self.server / "demo").mkdir()
        (self.server / "demo" / "level.dat").write_bytes(b"made up")
        # Stubs first on PATH, so a run past the guard starts no game: python is this interpreter, java says it is ready, reads and ends.
        self.stubs = self.tmp / "stubs"
        self.stubs.mkdir()
        self.stub("python", f'exec "{Path(sys.executable).as_posix()}" "$@"')
        self.stub("sleep", "exit 0")
        self.stub("java", "echo \"Done (0s)!\"; cat > /dev/null")

    def stub(self, name, body):
        path = self.stubs / name
        path.write_text(f"#!/bin/sh\n{body}\n", encoding="utf-8", newline="\n")
        path.chmod(path.stat().st_mode | stat.S_IXUSR)

    def run_script(self):
        env = dict(os.environ, PATH=f"{self.stubs.as_posix()}{os.pathsep}{os.environ['PATH']}")
        return subprocess.run([self.bash, str(HERE / "make-test-world.sh"), str(self.server)],
                              capture_output=True, text=True, timeout=120, env=env, cwd=self.tmp)

    def assert_untouched(self):
        self.assertTrue((self.server / "demo" / "level.dat").exists())
        self.assertEqual(sorted(p.name for p in self.server.iterdir() if p.name.startswith("demo")), ["demo"])
        self.assertEqual((self.server / SETTINGS).read_text(encoding="utf-8"), SETTINGS_TEXT)
        self.assertFalse((self.server / (SETTINGS + ".before-test-world")).exists())

    def test_an_unmarked_folder_is_refused_with_one_line_and_nothing_is_touched(self):
        done = self.run_script()
        self.assertEqual(done.returncode, 1, done.stdout + done.stderr)
        self.assertEqual(len(done.stderr.splitlines()), 1, done.stderr)
        self.assertIn("is not marked as a check server", done.stderr)
        self.assert_untouched()

    def test_a_folder_holding_the_played_copys_world_is_refused_even_when_marked(self):
        (self.server / check_server.MARKER).touch()
        (self.server / check_server.PLAYED_WORLD).mkdir()
        done = self.run_script()
        self.assertEqual(done.returncode, 1, done.stdout + done.stderr)
        self.assertIn(f"holds {check_server.PLAYED_WORLD}/", done.stderr)
        self.assert_untouched()
        self.assertTrue((self.server / check_server.PLAYED_WORLD).is_dir())

    def test_a_marked_folder_is_let_past_the_guard(self):
        (self.server / check_server.MARKER).touch()
        done = self.run_script()
        self.assertNotIn("refused:", done.stderr)
        self.assertIn("moved the old world aside", done.stdout)
        self.assertEqual((self.server / SETTINGS).read_text(encoding="utf-8"), SETTINGS_TEXT)  # put back


if __name__ == "__main__":
    unittest.main()
