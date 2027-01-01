"""Tests for the scripts that copy a working server folder into a second checkout.

copy-server.sh (Paper) and ../body-neoforge/copy-run.sh (NeoForge) share one contract, tested here for both:
the copy never carries a management-server secret (the game generates its own when the line is absent and
keeps a present one, also an empty one, so the line is dropped, never blanked); it gets the given port and
level "world"; a bad port, a missing folder or a missing settings file is refused with nothing left behind;
and no value from the settings file is printed. NeoForge's script also copies only what a run needs and
refuses a source with a remote console, query or management server on, or a password set.
The values here are made up. The tests report only whether a line is present, never its value.
"""

import os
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

UNFINISHED = ".hallonia-copy-unfinished"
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


class ReviewNitsTest(CopyCase):
    """The #94 review nits (TD-3): each read as the game reads a properties file (Java's Properties.load)."""

    def test_an_escaped_backslash_at_a_line_end_is_not_a_continuation(self):
        # An even number of trailing backslashes is a literal backslash: the game joins nothing.
        for script in BOTH:
            with self.subTest(script=script[0]):
                self.settings("server-port=1\nmotd=a\\\\\nlevel-type=flat\n")
                result, work = self.run_script(script, "25630")
                self.assertEqual(result.returncode, 0, result.stderr)
                copied = self.copied_settings(script, work)
                self.assertIn("motd=a\\\\", copied)
                self.assertIn("level-type=flat", copied)

    def test_an_odd_number_of_trailing_backslashes_is_still_refused(self):
        for script in BOTH:
            for tail in ("\\", "\\\\\\"):
                for ending in ("\n", "\r\n"):
                    with self.subTest(script=script[0], backslashes=len(tail), ending=repr(ending)):
                        self.settings("server-port=1" + ending + "motd=a" + tail + ending + "enable-rcon=true" + ending)
                        result, work = self.run_script(script, "25631")
                        self.assertNotEqual(result.returncode, 0)
                        self.assertIn("line 2", result.stderr)
                        self.assert_nothing_left(script, work)

    def test_a_commented_out_secret_of_any_kind_is_not_copied(self):
        for script in BOTH:
            for key in ("management-server-secret", "rcon.password", "management-server-tls-keystore-password"):
                for mark in ("# ", "#", "! "):
                    with self.subTest(script=script[0], key=key, mark=mark):
                        self.settings(f"server-port=1\n{mark}{key}={MADE_UP}\n# kept comment\n")
                        result, work = self.run_script(script, "25632")
                        self.assertEqual(result.returncode, 0, result.stderr)
                        copied = self.copied_settings(script, work)
                        self.assertFalse(any(MADE_UP in line for line in copied), "a commented secret was copied")
                        self.assertIn("# kept comment", copied)

    def test_a_comment_line_ending_in_backslashes_joins_nothing_and_is_not_refused(self):
        # Java's Properties never continues a comment line, so any number of trailing backslashes is fine.
        for script in BOTH:
            for comment in ("# a note\\", "! a note\\\\\\", "   # a note\\"):
                for ending in ("\n", "\r\n"):
                    with self.subTest(script=script[0], comment=comment, ending=repr(ending)):
                        self.settings("server-port=1" + ending + comment + ending + "motd=kept" + ending)
                        result, work = self.run_script(script, "25638")
                        self.assertEqual(result.returncode, 0, result.stderr)
                        copied = self.copied_settings(script, work)
                        self.assertIn("motd=kept", copied)
                        self.assertEqual(len([l for l in copied if l.startswith("server-port")]), 1)

    def test_a_commented_secret_ending_in_a_backslash_is_still_dropped(self):
        for script in BOTH:
            with self.subTest(script=script[0]):
                self.settings(f"server-port=1\n# management-server-secret={MADE_UP}\\\nmotd=kept\n")
                result, work = self.run_script(script, "25639")
                self.assertEqual(result.returncode, 0, result.stderr)
                copied = self.copied_settings(script, work)
                self.assertFalse(any(MADE_UP in l for l in copied))
                self.assertIn("motd=kept", copied)

    def test_duplicate_port_and_level_lines_give_one_each(self):
        for script in BOTH:
            with self.subTest(script=script[0]):
                self.settings("server-port=1\nlevel-name=a\nserver-port=2\nlevel-name=b\nmotd=kept\n")
                result, work = self.run_script(script, "25633")
                self.assertEqual(result.returncode, 0, result.stderr)
                copied = self.copied_settings(script, work)
                self.assertEqual([l for l in copied if l.startswith("server-port")], ["server-port=25633"])
                self.assertEqual([l for l in copied if l.startswith("level-name")], ["level-name=world"])
                self.assertIn("motd=kept", copied)

    def test_an_escaped_key_is_read_as_the_game_reads_it(self):
        secrets = ("management\\-server-secret=", "management\\u002dserver-secret=", "\\u006danagement-server-secret:",
                   "management-server-secre\\u0074 ", "management\\-server\\-secret =")
        for script in BOTH:
            for key in secrets:
                with self.subTest(script=script[0], form="secret " + key):
                    self.settings(f"server-port=1\n{key}{MADE_UP}\n")
                    result, work = self.run_script(script, "25634")
                    self.assertEqual(result.returncode, 0, result.stderr)
                    self.assertFalse(any(MADE_UP in l for l in self.copied_settings(script, work)), "the secret was copied")
                    self.assertNotIn(MADE_UP, result.stdout + result.stderr)
            with self.subTest(script=script[0], form="port and level"):
                self.settings("server\\-port=1\nlevel\\u002dname=a\n")
                result, work = self.run_script(script, "25635")
                self.assertEqual(result.returncode, 0, result.stderr)
                copied = self.copied_settings(script, work)
                self.assertEqual([l for l in copied if "port" in l], ["server-port=25635"])
                self.assertEqual([l for l in copied if "level" in l], ["level-name=world"])

    def test_an_escaped_key_or_value_cannot_hide_a_switched_on_service(self):
        for script in BOTH:
            for line in ("enable\\-rcon=true", "enable-rcon=tr\\u0075e", "\\u0065nable-query = TRUE",
                         f"rcon\\.password={MADE_UP}", f"rcon.passwor\\u0064:{MADE_UP}"):
                with self.subTest(script=script[0], form=line.replace(MADE_UP, "<made-up>")):
                    self.settings("server-port=1\n" + line + "\n")
                    result, work = self.run_script(script, "25636")
                    self.assertNotIn(MADE_UP, result.stdout + result.stderr)
                    if script is NEOFORGE:
                        self.assertNotEqual(result.returncode, 0)
                        self.assert_nothing_left(script, work)
                    else:
                        self.assertEqual(result.returncode, 0, result.stderr)
                        self.assertIn("warning: ", result.stderr)

    def test_a_malformed_unicode_escape_is_refused_by_line_number(self):
        for script in BOTH:
            for line in ("motd\\u12=x", "mo\\uZZZZtd=x", "motd=a\\u00"):
                with self.subTest(script=script[0], form=line):
                    self.settings("server-port=1\n" + line + "\n")
                    result, work = self.run_script(script, "25637")
                    self.assertNotEqual(result.returncode, 0)
                    self.assertIn("line 2", result.stderr)
                    self.assert_nothing_left(script, work)


class HardKillTest(CopyCase):
    """A copy whose script is killed with no chance to clean up must not look like a finished check server."""

    def kill_halfway(self, script):
        # A stand-in `cp` ahead of the real one: the first call copies, the second kills the script (SIGKILL)
        # before copying, so the script dies between two items with no trap run.
        real_cp = shutil.which("cp")
        self.runs += 1
        shim = self.tmp / f"shim-{self.runs}"
        shim.mkdir()
        counter = self.tmp / f"calls-{self.runs}"
        counter.write_text("0", encoding="utf-8")
        body = (f'#!/bin/sh\nn=$(cat "{counter.as_posix()}")\nn=$((n + 1))\necho $n > "{counter.as_posix()}"\n'
                f'if [ "$n" -ge 2 ]; then kill -9 $PPID; exit 1; fi\nexec "{Path(real_cp).as_posix()}" "$@"\n')
        (shim / "cp").write_text(body, encoding="utf-8", newline="\n")
        (shim / "cp").chmod(0o755)  # Linux passes over a file on PATH that is not executable.
        name, path, _ = script
        work = self.tmp / f"work-kill-{self.runs}"
        work.mkdir()
        shutil.copy(path, work)
        env = dict(os.environ, PATH=f"{shim}{os.pathsep}{os.environ['PATH']}")
        result = subprocess.run([bash(), str(work / name), str(self.source), "25640"], capture_output=True, text=True,
                                timeout=60, env=env)
        return result, work, int(counter.read_text(encoding="utf-8"))

    def test_a_copy_killed_halfway_leaves_no_finished_check_server(self):
        for script in BOTH:
            with self.subTest(script=script[0]):
                self.settings("server-port=1\n")
                for folder in ("config", "libraries", "plugins"):
                    (self.source / folder).mkdir(exist_ok=True)
                    (self.source / folder / "a.txt").write_text("x\n", encoding="utf-8")
                result, work, calls = self.kill_halfway(script)
                self.assertGreaterEqual(calls, 2, "the script was not killed halfway: the stand-in was not reached")
                self.assertNotEqual(result.returncode, 0)
                self.assertFalse((work / script[2]).exists(), "a result folder exists after a kill")
                self.assertEqual(list(work.rglob(MARKER)), [], "a marker exists after a kill")
                self.assertEqual(list(work.rglob(PROPERTIES)), [], "a settings file exists after a kill")
                # The next, undisturbed copy works: the leftover partial folder does not block it.
                again, _ = self.run_script(script, "25641", work=work)
                self.assertEqual(again.returncode, 0, again.stderr)
                self.assertTrue((work / script[2] / MARKER).is_file())


    def test_a_killed_copys_folder_is_recognised_as_unfinished_and_kept(self):
        for script in BOTH:
            with self.subTest(script=script[0]):
                self.settings("server-port=1\n")
                for folder in ("config", "libraries", "plugins"):
                    (self.source / folder).mkdir(exist_ok=True)
                    (self.source / folder / "a.txt").write_text("x\n", encoding="utf-8")
                result, work, _ = self.kill_halfway(script)
                left = [p for p in work.iterdir() if p.name.startswith((".server-partial.", ".run-partial."))]
                self.assertEqual(len(left), 1, "the killed copy left no partial folder")
                self.assertTrue((left[0] / UNFINISHED).is_file(), "the partial folder carries no unfinished marker")
                # A look-alike without the marker cannot be shown to be ours: not mentioned, and kept too.
                lookalike = work / (left[0].name[:-6] + "other1")
                lookalike.mkdir()
                (lookalike / "keep.txt").write_text("x\n", encoding="utf-8")
                again, _ = self.run_script(script, "25642", work=work)
                self.assertEqual(again.returncode, 0, again.stderr)
                self.assertIn(left[0].name, again.stderr)
                self.assertIn("still being made by another copy", again.stderr)
                self.assertNotIn(lookalike.name, again.stderr)
                self.assertTrue((left[0] / UNFINISHED).is_file(), "the unfinished folder was deleted")
                self.assertTrue((lookalike / "keep.txt").is_file(), "a folder not shown to be ours was deleted")
                self.assertFalse((work / script[2] / UNFINISHED).exists(), "a finished copy carries the marker")

    def test_a_clean_copy_says_nothing_of_unfinished_copies(self):
        for script in BOTH:
            with self.subTest(script=script[0]):
                self.settings("server-port=1\n")
                result, work = self.run_script(script, "25643")
                self.assertEqual(result.returncode, 0, result.stderr)
                self.assertNotIn("unfinished", result.stderr)


    def test_a_bare_carriage_return_inside_a_line_is_refused_not_copied_as_one_record(self):
        # Java ends a line on a bare CR too: this is two settings, the second a secret.
        for script in BOTH:
            for first in ("motd=a", "# a note"):
                with self.subTest(script=script[0], first=first):
                    self.settings(f"server-port=1\n{first}\rmanagement-server-secret=not-a-secret-1\nmotd=b\n")
                    result, work = self.run_script(script, "25644")
                    self.assertNotEqual(result.returncode, 0)
                    self.assertIn("line 2", result.stderr)
                    self.assertNotIn("not-a-secret-1", result.stdout + result.stderr)
                    self.assert_nothing_left(script, work)

    def test_a_second_settings_file_beside_the_real_one_is_never_copied(self):
        script = PAPER
        self.settings("server-port=1\n")
        (self.source / (PROPERTIES + ".before-test-world")).write_text(
            "management-server-secret=not-a-secret-1\n", encoding="utf-8")
        result, work = self.run_script(script, "25645")
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertEqual([p.name for p in (work / "server").rglob("*") if p.is_file() and "not-a-secret-1" in
                          p.read_text(encoding="utf-8", errors="ignore")], [])
        self.assertFalse((work / "server" / (PROPERTIES + ".before-test-world")).exists())
        self.assertIn("left out: " + PROPERTIES + ".before-test-world", result.stderr)
        self.assertNotIn("not-a-secret-1", result.stdout + result.stderr)

    def test_settings_files_in_any_case_are_never_copied_raw(self):
        # On a case-insensitive file system the listing gives the name in its own case.
        self.settings("server-port=1\n")
        for name in ("Server.Properties.Before-Test-World", "SERVER.PROPERTIES.bak", "Server.Properties", PROPERTIES + "~",
                     PROPERTIES + "_old", "Server.Properties_OLD"):
            (self.source / name).write_text("management-server-secret=not-a-secret-1\n", encoding="utf-8")
        result, work = self.run_script(PAPER, "25648")
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertEqual([p.name for p in (work / "server").rglob("*") if p.is_file() and "not-a-secret-1" in
                          p.read_text(encoding="utf-8", errors="ignore")], [])
        self.assertNotIn("not-a-secret-1", result.stdout + result.stderr)

    def test_a_target_made_by_another_copy_meanwhile_is_never_nested_into(self):
        # A stand-in `mv` makes the target, as a second copy finishing first would, just before the real move.
        real_mv = shutil.which("mv")
        for script in BOTH:
            with self.subTest(script=script[0]):
                self.settings("server-port=1\n")
                self.runs += 1
                shim = self.tmp / f"mvshim-{self.runs}"
                shim.mkdir()
                work = self.tmp / f"work-race-{self.runs}"
                work.mkdir()
                shutil.copy(script[1], work)
                body = (f'#!/bin/sh\nmkdir "{(work / script[2]).as_posix()}"\n'
                        f'echo winner > "{(work / script[2]).as_posix()}/winner.txt"\nexec "{Path(real_mv).as_posix()}" "$@"\n')
                (shim / "mv").write_text(body, encoding="utf-8", newline="\n")
                (shim / "mv").chmod(0o755)
                env = dict(os.environ, PATH=f"{shim}{os.pathsep}{os.environ['PATH']}")
                result = subprocess.run([bash(), str(work / script[0]), str(self.source), "25646"],
                                        capture_output=True, text=True, timeout=60, env=env)
                self.assertNotEqual(result.returncode, 0, "the loser reported success")
                self.assertEqual(sorted(p.name for p in (work / script[2]).iterdir()), ["winner.txt"])

    def test_a_target_that_still_holds_the_unfinished_marker_is_named_as_unfinished(self):
        for script in BOTH:
            with self.subTest(script=script[0]):
                self.settings("server-port=1\n")
                work = self.tmp / f"work-marked-{script[2]}"
                work.mkdir()
                shutil.copy(script[1], work)
                (work / script[2]).mkdir()
                (work / script[2] / UNFINISHED).write_text("", encoding="utf-8")
                result, _ = self.run_script(script, "25647", work=work)
                self.assertNotEqual(result.returncode, 0)
                self.assertIn("is unfinished", result.stderr)
                self.assertIn("just being finished by another copy", result.stderr)
                self.assertIn("only if the marker is still there", result.stderr)
                self.assertTrue((work / script[2] / UNFINISHED).is_file())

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
