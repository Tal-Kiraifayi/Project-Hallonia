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
import sys
import tempfile
import unittest
from pathlib import Path

HERE = Path(__file__).resolve().parent
PROPERTIES = "server" + ".properties"
SECRET_KEY = "management-server-secret="
MADE_UP = "MadeUpTestValueNotASecret0123456789abcd"
# The guard's own name for the marker, so the scripts and the guard cannot drift apart.
sys.path.insert(0, str(HERE))
from check_server import MARKER  # noqa: E402  (the path line above has to come first)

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

    def run_script(self, script, port, source=None, cwd=None, work=None, target=None):
        name, path, _ = script
        if work is None:
            self.runs += 1
            work = self.tmp / f"work-{self.runs}"
            work.mkdir()
            shutil.copy(path, work)
        asked = [bash(), str(work / name), str(source or self.source), port] + ([target] if target else [])
        result = subprocess.run(asked, capture_output=True, text=True, timeout=60, cwd=cwd)
        return result, work

    def assert_nothing_left(self, script, work):
        name, _, folder = script
        self.assertFalse((work / folder).exists(), "a result folder was left behind")
        self.assertEqual(sorted(p.name for p in work.iterdir()), [name], "a temporary folder was left behind")

    def copied_settings(self, script, work):
        _, _, folder = script
        return (work / folder / PROPERTIES).read_text(encoding="utf-8").splitlines()


class BothScriptsTest(CopyCase):
    def test_the_copy_is_marked_as_a_check_server_with_an_empty_file(self):
        for script in BOTH:
            with self.subTest(script=script[0]):
                self.settings("server-port=1\n")
                result, work = self.run_script(script, "25623")
                self.assertEqual(result.returncode, 0, result.stderr)
                marker = work / script[2] / MARKER
                self.assertTrue(marker.is_file(), "the copy is not marked")
                self.assertEqual(marker.stat().st_size, 0)

    def test_a_copy_that_is_refused_leaves_no_marker_anywhere(self):
        for script in BOTH:
            with self.subTest(script=script[0]):
                self.settings("server-port=1\nenable-rcon=\\\ntrue\n")
                result, work = self.run_script(script, "25624")
                self.assertNotEqual(result.returncode, 0)
                self.assert_nothing_left(script, work)

    def test_a_continued_line_is_refused_by_number_and_nothing_is_made(self):
        for script in BOTH:
            for text in ("enable-rcon=\\\ntrue\n", f"management-server-secret=\\\n{MADE_UP}\n"):
                with self.subTest(script=script[0], form=text.replace(MADE_UP, "<made-up>")):
                    self.settings("server-port=1\n" + text)
                    result, work = self.run_script(script, "25609")
                    self.assertNotEqual(result.returncode, 0)
                    self.assertIn("line 2", result.stderr)
                    self.assertNotIn(MADE_UP, result.stdout + result.stderr)
                    self.assert_nothing_left(script, work)

    def test_a_commented_out_secret_is_not_copied(self):
        for script in BOTH:
            with self.subTest(script=script[0]):
                self.settings(f"server-port=1\n# {SECRET_KEY}{MADE_UP}\n# kept comment\n")
                result, work = self.run_script(script, "25610")
                self.assertEqual(result.returncode, 0, result.stderr)
                copied = self.copied_settings(script, work)
                self.assertFalse(any(MADE_UP in line for line in copied), "the commented secret was copied")
                self.assertIn("# kept comment", copied)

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

    def test_a_secret_written_with_spaces_or_a_colon_is_dropped_too(self):
        for script in BOTH:
            for line in (f"{SECRET_KEY}{MADE_UP}", f"  management-server-secret : {MADE_UP}",
                         f"management-server-secret {MADE_UP}", f"management-server-secret:{MADE_UP}"):
                with self.subTest(script=script[0], form=line.replace(MADE_UP, "<made-up>")):
                    self.settings(f"server-port=1\n{line}\n")
                    result, work = self.run_script(script, "25608")
                    self.assertEqual(result.returncode, 0, result.stderr)
                    copied = self.copied_settings(script, work)
                    self.assertFalse(any(MADE_UP in line for line in copied), "the secret was copied")
                    self.assertNotIn(MADE_UP, result.stdout + result.stderr)

    def test_the_port_boundaries_are_accepted(self):
        self.settings("server-port=1\n")
        for script in BOTH:
            for port in ("1024", "65535"):
                with self.subTest(script=script[0], port=port):
                    result, work = self.run_script(script, port)
                    self.assertEqual(result.returncode, 0, result.stderr)
                    self.assertIn(f"server-port={port}", self.copied_settings(script, work))

    def test_a_bad_port_is_refused_and_nothing_is_made(self):
        self.settings("server-port=1\n")
        for script in BOTH:
            for port in ("12a", "1&2", "x/e", "80", "1023", "65536", "70000", "025601",
                         "99999999999999999999", ""):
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
                         sorted([MARKER, "config", "defaultconfigs", "eula.txt", PROPERTIES]))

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

    def test_a_switched_on_service_is_refused_in_any_case_and_any_separator(self):
        for line in ("enable-rcon=TRUE", "enable-rcon = True", "  enable-query:true", "management-server-enabled true",
                     f"rcon.password : {MADE_UP}", f"management-server-tls-keystore={MADE_UP}"):
            with self.subTest(form=line.replace(MADE_UP, "<made-up>")):
                self.settings("server-port=1\n" + line + "\n")
                result, work = self.run_script(NEOFORGE, "25615")
                self.assertNotEqual(result.returncode, 0)
                self.assertIn("refused", result.stderr)
                self.assertNotIn(MADE_UP, result.stdout + result.stderr)
                self.assert_nothing_left(NEOFORGE, work)

    def test_switched_off_services_and_empty_passwords_are_accepted(self):
        self.settings("server-port=1\nenable-rcon=false\nenable-query=false\nmanagement-server-enabled=false\n"
                      "rcon.password=\nmanagement-server-tls-keystore-password=\n")
        result, work = self.run_script(NEOFORGE, "25614")
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertIn("server-port=25614", self.copied_settings(NEOFORGE, work))


    def test_a_folder_named_third_is_made_beside_the_run_folder_it_is_copied_from(self):
        # The start from the built jar (the NeoForge build's runServerWithBuiltJar) makes its own folder this way.
        self.settings("server-port=1\nlevel-type=minecraft\\:flat\n")
        result, work = self.run_script(NEOFORGE, "25616")
        self.assertEqual(result.returncode, 0, result.stderr)
        result, _ = self.run_script(NEOFORGE, "25617", source=work / "run", work=work, target="run-from-jar")
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertEqual(sorted(p.name for p in (work / "run-from-jar").iterdir()),
                         sorted([MARKER, "eula.txt", PROPERTIES]))
        copied = (work / "run-from-jar" / PROPERTIES).read_text(encoding="utf-8").splitlines()
        self.assertIn("server-port=25617", copied)
        self.assertIn("level-type=minecraft\\:flat", copied)
        self.assertIn("server-port=25616", self.copied_settings(NEOFORGE, work))

    def test_a_folder_name_that_is_not_a_plain_name_is_refused_and_nothing_is_made(self):
        self.settings("server-port=1\n")
        for target in ("../elsewhere", "a/b", "..", ".", "-x", "a b"):
            with self.subTest(target=target):
                result, work = self.run_script(NEOFORGE, "25618", target=target)
                self.assertNotEqual(result.returncode, 0)
                self.assertIn("folder name", result.stderr)
                self.assert_nothing_left(NEOFORGE, work)


class PaperOnlyTest(CopyCase):
    def test_the_demo_world_logs_results_and_player_lists_are_left_and_the_rest_copied(self):
        self.settings("server-port=1\n")
        for folder in ("demo-world", "logs", "plugins", "libraries"):
            (self.source / folder).mkdir()
            (self.source / folder / "a.txt").write_text("x\n", encoding="utf-8")
        for name in ("spike-results.tsv", "usercache.json", "ops.json", "whitelist.json", "banned-players.json",
                     "paper-global.yml"):
            (self.source / name).write_text("x\n", encoding="utf-8")
        result, work = self.run_script(PAPER, "25621")
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertEqual(sorted(p.name for p in (work / "server").iterdir()),
                         sorted([MARKER, "eula.txt", "libraries", "paper-global.yml", "plugins", PROPERTIES]))

    def test_a_test_servers_played_world_is_not_copied(self):
        self.settings("server-port=1\n")
        (self.source / "town").mkdir()
        (self.source / "town" / "level.dat").write_bytes(b"made up")
        result, work = self.run_script(PAPER, "25626")
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertFalse((work / "server" / "town").exists(), "the played world was copied into a check server")

    def test_a_switched_on_service_is_copied_with_a_warning_by_key_never_by_value(self):
        self.settings(f"server-port=1\nenable-rcon=TRUE\nrcon.password={MADE_UP}\n")
        result, work = self.run_script(PAPER, "25622")
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertIn("warning: enable-rcon", result.stderr)
        self.assertIn("warning: rcon.password", result.stderr)
        self.assertNotIn(MADE_UP, result.stdout + result.stderr)


class MakeTownServerTest(unittest.TestCase):
    def test_the_town_script_deletes_the_management_secret_line(self):
        text = Path(HERE, "make-town-server.sh").read_text(encoding="utf-8")
        self.assertIn('-e "/^management-server-secret=/d"', text)
        self.assertNotIn("s/^management-server-secret=", text, "the line must be deleted, never blanked")

    def test_the_test_server_is_never_marked_as_a_check_server_even_from_a_marked_source(self):
        self.assertIsNotNone(bash(), "no bash on this machine: this test cannot run")
        with tempfile.TemporaryDirectory() as name:
            tmp = Path(name)
            source, world = tmp / "server", tmp / "saved-world"
            source.mkdir()
            world.mkdir()
            (source / PROPERTIES).write_text("server-port=1\nlevel-name=world\n", encoding="utf-8")
            (source / MARKER).touch()  # Created directly, as copy-server.sh writes it.
            (world / "level.dat").write_bytes(b"made up")
            shutil.copy(HERE / "make-town-server.sh", tmp)
            result = subprocess.run([bash(), str(tmp / "make-town-server.sh"), str(source), str(world), "25625"],
                                    capture_output=True, text=True, timeout=60, cwd=tmp)
            self.assertEqual(result.returncode, 0, result.stderr)
            self.assertTrue((tmp / "server-town" / "town" / "level.dat").is_file())
            self.assertFalse((tmp / "server-town" / MARKER).exists(), "the test server was marked")


if __name__ == "__main__":
    unittest.main()
