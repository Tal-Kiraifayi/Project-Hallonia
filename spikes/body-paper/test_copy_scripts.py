"""Tests that the server copy scripts never carry a management-server secret into a copy.

The game generates that secret when its line is absent and keeps a present one (also an empty one),
so a copy must drop the line, never blank it, to get a secret of its own. The values here are made up.
The tests report only whether the line is present, never its value.
"""

import shutil
import subprocess
import tempfile
import unittest
from pathlib import Path

HERE = Path(__file__).resolve().parent
PROPERTIES = "server" + ".properties"
SECRET_KEY = "management-server-secret="
MADE_UP = "MadeUpTestValueNotASecret0123456789abcd"


def bash():
    return shutil.which("bash")


class CopyServerTest(unittest.TestCase):
    def setUp(self):
        if bash() is None:
            self.skipTest("no bash on this machine")

    def test_the_copy_has_no_management_secret_line_and_keeps_the_rest(self):
        with tempfile.TemporaryDirectory() as tmp:
            source = Path(tmp, "source")
            work = Path(tmp, "work")
            source.mkdir()
            work.mkdir()
            Path(source, PROPERTIES).write_text(
                f"server-port=1\nlevel-name=demo\n{SECRET_KEY}{MADE_UP}\nmotd=kept\n", encoding="utf-8")
            shutil.copy(HERE / "copy-server.sh", work)
            result = subprocess.run([bash(), str(work / "copy-server.sh"), str(source), "25601"],
                                    capture_output=True, text=True, timeout=60)
            self.assertEqual(result.returncode, 0, result.stderr)
            copied = Path(work, "server", PROPERTIES).read_text(encoding="utf-8").splitlines()
        self.assertFalse(any(line.startswith(SECRET_KEY) for line in copied), "the secret line was copied")
        self.assertIn("server-port=25601", copied)
        self.assertIn("motd=kept", copied)
        self.assertNotIn(MADE_UP, result.stdout + result.stderr)


class MakeTownServerTest(unittest.TestCase):
    def test_the_town_script_deletes_the_management_secret_line(self):
        text = Path(HERE, "make-town-server.sh").read_text(encoding="utf-8")
        self.assertIn('-e "/^management-server-secret=/d"', text)
        self.assertNotIn("s/^management-server-secret=", text, "the line must be deleted, never blanked")


if __name__ == "__main__":
    unittest.main()
