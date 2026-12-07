"""Tests for the secret file guard: which shell commands it refuses, and that it refuses when it cannot run.

    python .claude/hooks/test_secret_file_guard.py

The launcher tests run `sh` (Git Bash on Windows). Without `sh` on PATH they fail; they never skip.
"""

import json
import os
import re
import shutil
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

HOOKS = Path(__file__).resolve().parent
ROOT = HOOKS.parents[1]
sys.path.insert(0, str(HOOKS))
import secret_file_guard  # noqa: E402  (the path line above has to come first)

GUARD = HOOKS / "secret_file_guard.py"
LAUNCHER = HOOKS / "secret-file-guard.sh"
SETTINGS = HOOKS.parent / "settings.json"
READER_CALL = "python scripts/read_server_property.py server.properties server-port"


def refusal(command, cwd=ROOT):
    return secret_file_guard.refusal_for(command, str(cwd))


def hook_input(command, cwd=ROOT):
    return json.dumps({"hook_event_name": "PreToolUse", "tool_name": "Bash", "cwd": str(cwd),
                       "tool_input": {"command": command}})


class GuardTestCase(unittest.TestCase):
    def assertRefusedByRow(self, command, row, cwd=ROOT):
        reason = refusal(command, cwd)
        self.assertIsNotNone(reason, f"allowed, expected a refusal by row {row}")
        self.assertRegex(reason, rf"\brow {row}\b")

    def assertAllowed(self, command, cwd=ROOT):
        self.assertIsNone(refusal(command, cwd))


class RuleTableTest(GuardTestCase):
    def test_row_1_refuses_an_environment_file(self):
        self.assertRefusedByRow("cat .env", 1)

    def test_row_1_refuses_a_name_that_starts_with_dot_env_and_a_dot(self):
        self.assertRefusedByRow("cat .env.local", 1)

    def test_row_2_refuses_a_private_key(self):
        self.assertRefusedByRow("cat deploy.pem", 2)

    def test_row_2_refuses_a_key_file_named_after_its_type(self):
        self.assertRefusedByRow("cat id_ed25519", 2)

    def test_row_3_refuses_a_key_store(self):
        self.assertRefusedByRow("keytool -list -keystore signing.jks", 3)

    def test_row_4_refuses_the_server_properties_file(self):
        self.assertRefusedByRow("cat server.properties", 4)

    def test_row_4_refuses_a_copy_with_a_suffix(self):
        self.assertRefusedByRow("cp server.properties.before-test-world backup", 4)

    def test_row_5_refuses_a_credential_store(self):
        self.assertRefusedByRow("cat ~/.git-credentials", 5)

    def test_an_example_environment_file_is_allowed(self):
        self.assertAllowed("cat .env.example")

    def test_a_sample_environment_file_with_a_middle_part_is_allowed(self):
        self.assertAllowed("cat .env.local.sample")

    def test_a_template_environment_file_is_allowed(self):
        self.assertAllowed("cp .env.template here")

    def test_a_public_key_is_allowed(self):
        self.assertAllowed("cat ~/.ssh/id_rsa.pub")

    def test_an_ordinary_command_is_allowed(self):
        self.assertAllowed("git status && ./gradlew check")

    def test_names_are_compared_without_regard_to_case(self):
        self.assertRefusedByRow("cat .ENV", 1)
        self.assertRefusedByRow("cat Server.Properties", 4)
        self.assertRefusedByRow("cat ID_RSA", 2)

    def test_a_path_with_folders_in_both_slash_styles_is_refused(self):
        self.assertRefusedByRow("type config/keys\\deploy.key", 2)

    def test_a_name_followed_by_a_separator_is_refused(self):
        self.assertRefusedByRow("ls .env/", 1)
        self.assertRefusedByRow("sed -i 's/a/b/' config\\/server.properties/", 4)

    def test_a_name_split_by_empty_quotes_is_refused(self):
        self.assertRefusedByRow("cat .en''v", 1)
        self.assertRefusedByRow('cat ".e"nv', 1)

    def test_a_name_split_by_an_escape_is_refused(self):
        self.assertRefusedByRow("cat .e\\nv", 1)
        self.assertRefusedByRow("Get-Content .e`nv", 1)

    def test_a_backslash_after_a_dot_is_a_path_separator_not_an_escape(self):
        self.assertAllowed("Get-Content .\\env.json")
        self.assertAllowed("Get-Content ..\\env.example")
        self.assertRefusedByRow("Get-Content .\\.env", 1)

    def test_powershell_and_prefixed_path_forms_are_refused(self):
        for command in ("Get-Content .\\.env", "Get-Content C:\\repo\\server.properties",
                        "cat ../deploy.pem", "cat $PWD/.env", "Get-Content $env:USERPROFILE\\.git-credentials",
                        "Get-Content -Path:server.properties"):
            with self.subTest(command=command):
                self.assertIsNotNone(refusal(command))

    def test_the_launcher_refuses_when_the_guard_dies_on_import(self):
        import shutil, subprocess, tempfile
        sh = shutil.which("sh") or shutil.which("bash")
        if sh is None:
            self.skipTest("no sh on this machine")
        with tempfile.TemporaryDirectory() as tmp:
            shutil.copy(HOOKS / "secret-file-guard.sh", tmp)
            Path(tmp, "secret_file_guard.py").write_text("this is not python (\n", encoding="utf-8")
            result = subprocess.run([sh, str(Path(tmp, "secret-file-guard.sh"))], input=hook_input("git status"),
                                    capture_output=True, text=True, timeout=30)
        self.assertEqual(result.returncode, 2, result.stderr)

    def test_a_very_long_ordinary_command_is_judged_quickly(self):
        import time
        start = time.monotonic()
        self.assertAllowed("echo " + "word " * 200000)
        self.assertLess(time.monotonic() - start, 5)

    def test_a_name_inside_quotes_is_refused(self):
        self.assertRefusedByRow('cat "my folder/server.properties"', 4)

    def test_a_name_after_an_equals_sign_is_refused(self):
        self.assertRefusedByRow("docker run --env-file=.env image", 1)

    def test_a_commit_message_that_names_an_environment_file_is_refused(self):
        self.assertRefusedByRow('git commit -m "Ignore .env in the build"', 1)


class CredentialsInProseTest(GuardTestCase):
    def test_the_bare_word_credentials_in_a_message_is_allowed(self):
        self.assertAllowed('git commit -m "Say where credentials are kept"')

    def test_credentials_behind_a_forward_slash_is_refused(self):
        self.assertRefusedByRow("cat ./credentials", 5)

    def test_credentials_behind_a_backslash_is_refused(self):
        self.assertRefusedByRow("type folder\\credentials", 5)

    def test_credentials_json_is_refused_without_a_folder(self):
        self.assertRefusedByRow("cat credentials.json", 5)


def rows_that_match_by_ending():
    return [row for row in secret_file_guard.RULE_TABLE if row.suffixes]


class BareEndingTest(GuardTestCase):
    """An ending standing bare, with no file name before its dot, names no file; a name or a folder before it does."""

    def test_a_word_that_is_only_an_ending_is_allowed(self):
        for row in rows_that_match_by_ending():
            for ending in row.suffixes:
                with self.subTest(row=row.number, ending=ending):
                    self.assertAllowed(f"echo {ending} done")

    def test_a_bare_field_reference_after_an_opening_parenthesis_in_a_quoted_filter_is_allowed(self):
        field = "." + "key"
        self.assertAllowed("jq '" + f"to_entries | map({field})" + "' entries.json")

    # The same endings standing bare are allowed: test_a_word_that_is_only_an_ending_is_allowed.
    def test_an_ending_alone_behind_a_forward_slash_is_refused(self):
        for row in rows_that_match_by_ending():
            with self.subTest(row=row.number):
                self.assertRefusedByRow(f"cat keys/{row.suffixes[0]}", row.number)

    def test_an_ending_alone_behind_a_backslash_is_refused(self):
        for row in rows_that_match_by_ending():
            with self.subTest(row=row.number):
                self.assertRefusedByRow(f"type keys\\{row.suffixes[0]}", row.number)

    def test_a_one_letter_name_before_an_ending_is_refused(self):
        for row in rows_that_match_by_ending():
            with self.subTest(row=row.number):
                self.assertRefusedByRow(f"cat k{row.suffixes[0]}", row.number)

    def test_a_longer_name_before_an_ending_is_refused(self):
        for row in rows_that_match_by_ending():
            with self.subTest(row=row.number):
                self.assertRefusedByRow(f"cat signing{row.suffixes[0]}", row.number)

    def test_a_name_before_an_ending_in_a_path_with_folders_is_refused(self):
        for row in rows_that_match_by_ending():
            with self.subTest(row=row.number):
                self.assertRefusedByRow(f"cat config/keys/signing{row.suffixes[0]}", row.number)


class ReaderExceptionTest(GuardTestCase):
    def test_one_call_of_the_reader_with_python_is_allowed(self):
        self.assertAllowed(READER_CALL)

    def test_one_call_of_the_reader_with_python3_is_allowed(self):
        self.assertAllowed("python3 scripts/read_server_property.py server.properties level-name")

    def test_a_script_of_the_same_name_in_another_folder_is_refused(self):
        with tempfile.TemporaryDirectory() as folder:
            Path(folder, "scripts").mkdir()
            Path(folder, "scripts", "read_server_property.py").write_text("", encoding="utf-8")
            self.assertRefusedByRow(READER_CALL, 4, cwd=folder)

    def test_a_semicolon_after_the_reader_is_refused(self):
        self.assertRefusedByRow(READER_CALL + "; echo done", 4)

    def test_a_double_ampersand_after_the_reader_is_refused(self):
        self.assertRefusedByRow(READER_CALL + " && echo done", 4)

    def test_a_double_bar_after_the_reader_is_refused(self):
        self.assertRefusedByRow(READER_CALL + " || echo done", 4)

    def test_a_pipe_after_the_reader_is_refused(self):
        self.assertRefusedByRow(READER_CALL + " | sort", 4)

    def test_a_single_ampersand_after_the_reader_is_refused(self):
        self.assertRefusedByRow(READER_CALL + " &", 4)

    def test_a_backtick_in_the_reader_call_is_refused(self):
        self.assertRefusedByRow(READER_CALL + " `echo level-name`", 4)

    def test_a_command_substitution_in_the_reader_call_is_refused(self):
        self.assertRefusedByRow(READER_CALL + " $(echo level-name)", 4)

    def test_an_input_redirect_in_the_reader_call_is_refused(self):
        self.assertRefusedByRow(READER_CALL + " < keys.txt", 4)

    def test_an_output_redirect_after_the_reader_is_refused(self):
        self.assertRefusedByRow(READER_CALL + " > out.txt", 4)

    def test_a_line_break_after_the_reader_is_refused(self):
        self.assertRefusedByRow(READER_CALL + "\necho done", 4)

    def test_a_reader_call_that_also_names_an_environment_file_is_refused(self):
        self.assertRefusedByRow("python scripts/read_server_property.py server.properties .env", 1)


class CommandLineTest(unittest.TestCase):
    def run_guard(self, stdin_text):
        return subprocess.run([sys.executable, str(GUARD)], input=stdin_text, capture_output=True, text=True,
                              timeout=60)

    def test_a_refused_command_gives_status_2_and_one_line_on_standard_error(self):
        done = self.run_guard(hook_input("cat config/.env"))
        self.assertEqual(done.returncode, 2)
        self.assertEqual(len(done.stderr.splitlines()), 1, done.stderr)
        self.assertEqual(done.stdout, "")
        self.assertIn("row 1", done.stderr)
        self.assertIn("passed by file", done.stderr)

    def test_the_refusal_never_repeats_the_command(self):
        done = self.run_guard(hook_input("cat marker-folder-71/.env"))
        self.assertEqual(done.returncode, 2)
        self.assertNotIn("marker-folder-71", done.stderr)

    def test_an_allowed_command_gives_status_0_and_no_output(self):
        done = self.run_guard(hook_input("git status"))
        self.assertEqual((done.returncode, done.stdout, done.stderr), (0, "", ""))

    def test_input_that_is_not_json_is_refused(self):
        done = self.run_guard("this is not json")
        self.assertEqual(done.returncode, 2)
        self.assertEqual(len(done.stderr.splitlines()), 1, done.stderr)
        self.assertIn("could not be read", done.stderr)

    def test_json_without_a_command_is_refused(self):
        done = self.run_guard(json.dumps({"tool_name": "Bash", "tool_input": {}}))
        self.assertEqual(done.returncode, 2)
        self.assertEqual(len(done.stderr.splitlines()), 1, done.stderr)
        self.assertIn("could not be read", done.stderr)


class LauncherTest(unittest.TestCase):
    """Through the launcher, end to end, as Claude Code runs it: `sh <launcher>` with the hook input on standard input."""

    def run_launcher(self, stdin_text, launcher=LAUNCHER, env=None, cwd=None):
        sh = shutil.which("sh")
        if sh is None:
            self.fail("sh is not on PATH, so the launcher cannot be run; on Windows run the tests from Git Bash")
        return subprocess.run([sh, launcher.as_posix()], input=stdin_text, capture_output=True, text=True,
                              env=env, cwd=cwd, timeout=60)

    def test_a_refused_command_gives_status_2_and_one_line(self):
        done = self.run_launcher(hook_input("cat server.properties"))
        self.assertEqual(done.returncode, 2)
        self.assertEqual(len(done.stderr.splitlines()), 1, done.stderr)
        self.assertIn("row 4", done.stderr)

    def test_an_allowed_command_gives_status_0(self):
        done = self.run_launcher(hook_input("git log --oneline"))
        self.assertEqual((done.returncode, done.stderr), (0, ""))

    def test_with_no_python_on_path_the_command_is_refused(self):
        with tempfile.TemporaryDirectory() as empty:
            done = self.run_launcher(hook_input("git status"), env=dict(os.environ, PATH=empty))
        self.assertEqual(done.returncode, 2)
        self.assertEqual(len(done.stderr.splitlines()), 1, done.stderr)
        self.assertIn("Python", done.stderr)

    def test_with_the_guard_missing_the_command_is_refused(self):
        with tempfile.TemporaryDirectory() as folder:
            alone = Path(folder, LAUNCHER.name)
            shutil.copyfile(LAUNCHER, alone)
            done = self.run_launcher(hook_input("git status"), launcher=alone)
        self.assertEqual(done.returncode, 2)
        self.assertEqual(len(done.stderr.splitlines()), 1, done.stderr)

    def test_it_runs_from_a_folder_whose_path_has_a_space_and_from_another_working_folder(self):
        with tempfile.TemporaryDirectory() as folder, tempfile.TemporaryDirectory() as elsewhere:
            spaced = Path(folder, "hooks with space")
            spaced.mkdir()
            shutil.copyfile(LAUNCHER, spaced / LAUNCHER.name)
            shutil.copyfile(GUARD, spaced / GUARD.name)
            done = self.run_launcher(hook_input("cat .env"), launcher=spaced / LAUNCHER.name, cwd=elsewhere)
        self.assertEqual(done.returncode, 2)
        self.assertIn("row 1", done.stderr)


def expected_deny_rules():
    """The file-tool rules the rule table asks for, with the reach the table's parts get.

    Exact names and suffixes need no exception, so they are denied anywhere on the machine (`//**/`).
    Prefixes are denied in the project tree only (bare form), because only bare rules can take a `!`
    exception. An exception for a prefix drops the prefix's trailing dot, so `.env*.example` also
    covers `.env.example` itself.
    Returns (rules anywhere, [(prefix rule, [its exception rules])]).
    """
    anywhere, patterned = [], []
    for row in secret_file_guard.RULE_TABLE:
        anywhere += [f"Read(//**/{name})" for name in row.names + row.names_after_folder]
        anywhere += [f"Read(//**/*{suffix})" for suffix in row.suffixes]
        for prefix in row.prefixes:
            exceptions = [f"Read(!{prefix.rstrip('.')}*{suffix})" for suffix in row.except_suffixes]
            patterned.append((f"Read({prefix}*)", exceptions))
    return anywhere, patterned


class SettingsTest(unittest.TestCase):
    def settings(self):
        return json.loads(SETTINGS.read_text(encoding="utf-8"))

    def test_the_settings_file_is_valid_json_with_only_deny_rules_and_hooks(self):
        settings = self.settings()
        self.assertEqual(set(settings), {"permissions", "hooks"})
        self.assertEqual(set(settings["permissions"]), {"deny"})

    def test_the_hook_runs_the_launcher_on_both_shells_and_blocks_when_it_fails(self):
        entries = self.settings()["hooks"]["PreToolUse"]
        self.assertEqual(len(entries), 1)
        self.assertEqual(entries[0]["matcher"], "Bash|PowerShell")
        hook, = entries[0]["hooks"]
        self.assertEqual(hook["type"], "command")
        self.assertEqual(hook["shell"], "bash")
        self.assertEqual(hook["onFailure"], "block")
        self.assertEqual(hook["timeout"], 10)
        self.assertNotIn("args", hook)
        self.assertEqual(hook["command"], 'sh "${CLAUDE_PROJECT_DIR}/.claude/hooks/secret-file-guard.sh"')

    def test_every_name_in_the_rule_table_has_its_deny_rule_and_there_are_no_others(self):
        deny = self.settings()["permissions"]["deny"]
        anywhere, patterned = expected_deny_rules()
        expected = anywhere + [rule for prefix_rule, exceptions in patterned for rule in [prefix_rule] + exceptions]
        self.assertEqual(sorted(deny), sorted(expected))
        self.assertEqual(len(deny), len(set(deny)), "a rule is listed twice")

    def test_every_exception_comes_after_the_rule_it_carves_from(self):
        deny = self.settings()["permissions"]["deny"]
        for prefix_rule, exceptions in expected_deny_rules()[1]:
            for exception in exceptions:
                self.assertGreater(deny.index(exception), deny.index(prefix_rule), exception)

    def test_no_exception_carves_from_a_rule_anchored_at_the_root(self):
        for rule in self.settings()["permissions"]["deny"]:
            if rule.startswith("Read(!"):
                self.assertNotRegex(rule, r"^Read\(!(/|~/)", rule)


if __name__ == "__main__":
    unittest.main()
