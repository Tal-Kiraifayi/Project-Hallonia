"""Tests for the scripts that copy a working server folder into a second checkout.

copy-server.sh (Paper) and ../body-neoforge/copy-run.sh (NeoForge) share one contract, tested here for both:
the copy never carries a management-server secret (the game generates its own when the line is absent and
keeps a present one, also an empty one, so the line is dropped, never blanked); it gets the given port and
level "world"; a bad port, a missing folder or a missing settings file is refused with nothing left behind;
and no value from the settings file is printed. NeoForge's script also copies only what a run needs and
refuses a source with a remote console, query or management server on, or a password set.
The values here are made up. The tests report only whether a line is present, never its value.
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

PAPER = ("copy-server.sh", HERE / "copy-server.sh", "server")
NEOFORGE = ("copy-run.sh", HERE.parent / "body-neoforge" / "copy-run.sh", "run")
BOTH = (PAPER, NEOFORGE)


def bash():
    return shutil.which("bash")


class CopyCase(unittest.TestCase):
    """One temporary source folder, and a work folder per script holding a copy of that script."""

    def setUp(self):
        if bash() is None:
            self.skipTest("no bash on this machine")
        self._tmp = tempfile.TemporaryDirectory()
        self.tmp = Path(self._tmp.name)
        self.source = self.tmp / "source"
        self.source.mkdir()
        (self.source / "eula.txt").write_text("eula=true\n", encoding="utf-8")
        self.runs = 0

    def tearDown(self):
        self._tmp.cleanup()

    def settings(self, text):
        (self.source / PROPERTIES).write_text(text, encoding="utf-8")

    def run_script(self, script, port, source=None, cwd=None, work=None):
        name, path, _ = script
        if work is None:
            self.runs += 1
            work = self.tmp / f"work-{self.runs}"
            work.mkdir()
            shutil.copy(path, work)
        result = subprocess.run([bash(), str(work / name), str(source or self.source), port],
                                capture_output=True, text=True, timeout=60, cwd=cwd)
        return result, work

    def assert_nothing_left(self, script, work):
        name, _, folder = script
        self.assertFalse((work / folder).exists(), "a result folder was left behind")
        self.assertEqual(sorted(p.name for p in work.iterdir()), [name], "a temporary folder was left behind")

    def copied_settings(self, script, work):
        _, _, folder = script
        return (work / folder / PROPERTIES).read_text(encoding="utf-8").splitlines()


class BothScriptsTest(CopyCase):
    def test_the_secret_is_dropped_port_and_level_are_set_and_the_rest_kept(self):
        for script in BOTH:
            with self.subTest(script=script[0]):
                self.settings(f"server-port=1\nlevel-name=demo\n{SECRET_KEY}{MADE_UP}\nmotd=kept\n")
                result, work = self.run_script(script, "25601")
                self.assertEqual(result.returncode, 0, result.stderr)
                copied = self.copied_settings(script, work)
                self.assertFalse(any(line.startswith(SECRET_KEY) for line in copied), "the secret line was copied")
                self.assertIn("server-port=25601", copied)
                self.assertIn("level-name=world", copied)
                self.assertIn("motd=kept", copied)
                self.assertNotIn(MADE_UP, result.stdout + result.stderr)

    def test_missing_port_and_level_lines_are_added(self):
        for script in BOTH:
            with self.subTest(script=script[0]):
                self.settings("motd=kept\n")
                result, work = self.run_script(script, "25602")
                self.assertEqual(result.returncode, 0, result.stderr)
                copied = self.copied_settings(script, work)
                self.assertIn("server-port=25602", copied)
                self.assertIn("level-name=world", copied)

    def test_a_bad_port_is_refused_and_nothing_is_made(self):
        self.settings("server-port=1\n")
        for script in BOTH:
            for port in ("12a", "1&2", "x/e", "80", "70000", ""):
                with self.subTest(script=script[0], port=port):
                    result, work = self.run_script(script, port)
                    self.assertNotEqual(result.returncode, 0)
                    self.assert_nothing_left(script, work)

    def test_a_missing_settings_file_is_refused_and_nothing_is_made(self):
        for script in BOTH:
            with self.subTest(script=script[0]):
                result, work = self.run_script(script, "25603")
                self.assertNotEqual(result.returncode, 0)
                self.assertIn("has no", result.stderr)
                self.assert_nothing_left(script, work)

    def test_a_missing_folder_is_named_as_missing(self):
        for script in BOTH:
            with self.subTest(script=script[0]):
                result, work = self.run_script(script, "25604", source=self.tmp / "no-such-folder")
                self.assertNotEqual(result.returncode, 0)
                self.assertIn("no such folder", result.stderr)
                self.assert_nothing_left(script, work)

    def test_a_relative_source_is_read_from_where_the_script_was_called(self):
        for script in BOTH:
            with self.subTest(script=script[0]):
                self.settings("server-port=1\n")
                result, work = self.run_script(script, "25605", source="source", cwd=self.tmp)
                self.assertEqual(result.returncode, 0, result.stderr)
                self.assertIn("server-port=25605", self.copied_settings(script, work))

    def test_a_second_copy_is_refused_and_the_first_is_kept(self):
        for script in BOTH:
            with self.subTest(script=script[0]):
                self.settings("server-port=1\n")
                first, work = self.run_script(script, "25606")
                self.assertEqual(first.returncode, 0, first.stderr)
                second, _ = self.run_script(script, "25607", work=work)
                self.assertNotEqual(second.returncode, 0)
                self.assertIn("already exists", second.stderr)
                self.assertIn("server-port=25606", self.copied_settings(script, work))


class NeoForgeOnlyTest(CopyCase):
    def test_only_the_eula_settings_and_config_folders_are_copied(self):
        self.settings("server-port=1\n")
        for folder in ("config", "defaultconfigs", "mods", "world", "logs"):
            (self.source / folder).mkdir()
            (self.source / folder / "a.txt").write_text("x\n", encoding="utf-8")
        (self.source / "spike-results.tsv").write_text("x\n", encoding="utf-8")
        result, work = self.run_script(NEOFORGE, "25611")
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertEqual(sorted(p.name for p in (work / "run").iterdir()),
                         sorted(["config", "defaultconfigs", "eula.txt", PROPERTIES]))

    def test_a_source_without_a_eula_file_is_refused(self):
        self.settings("server-port=1\n")
        (self.source / "eula.txt").unlink()
        result, work = self.run_script(NEOFORGE, "25612")
        self.assertNotEqual(result.returncode, 0)
        self.assertIn("eula.txt", result.stderr)
        self.assert_nothing_left(NEOFORGE, work)

    def test_a_switched_on_service_or_a_set_password_is_refused_by_key_never_by_value(self):
        cases = {
            "enable-rcon": "enable-rcon=true\n",
            "enable-query": "enable-query=true\n",
            "management-server-enabled": "management-server-enabled=true\n",
            "rcon.password": f"rcon.password={MADE_UP}\n",
            "management-server-tls-keystore-password": f"management-server-tls-keystore-password={MADE_UP}\n",
        }
        for key, line in cases.items():
            with self.subTest(key=key):
                self.settings("server-port=1\n" + line)
                result, work = self.run_script(NEOFORGE, "25613")
                self.assertNotEqual(result.returncode, 0)
                self.assertIn(key, result.stderr)
                self.assertNotIn(MADE_UP, result.stdout + result.stderr)
                self.assert_nothing_left(NEOFORGE, work)

    def test_switched_off_services_and_empty_passwords_are_accepted(self):
        self.settings("server-port=1\nenable-rcon=false\nenable-query=false\nmanagement-server-enabled=false\n"
                      "rcon.password=\nmanagement-server-tls-keystore-password=\n")
        result, work = self.run_script(NEOFORGE, "25614")
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertIn("server-port=25614", self.copied_settings(NEOFORGE, work))


class MakeTownServerTest(unittest.TestCase):
    def test_the_town_script_deletes_the_management_secret_line(self):
        text = Path(HERE, "make-town-server.sh").read_text(encoding="utf-8")
        self.assertIn('-e "/^management-server-secret=/d"', text)
        self.assertNotIn("s/^management-server-secret=", text, "the line must be deleted, never blanked")


if __name__ == "__main__":
    unittest.main()
