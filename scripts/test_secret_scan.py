"""Tests for the secret scan rules in .gitleaks.toml at the repository root: what they find and what they leave.

Each test writes small files into a throwaway folder and runs gitleaks on it, so gitleaks must be on PATH.
The secret-scan job in CI puts it there and runs these tests before it scans the history.

    python3 test_secret_scan.py

No file holds a value a scanner would match. Every canary is built from parts when the tests run,
and every line with a flag and a value is joined from a flag string and a value variable.
"""

import json
import random
import shutil
import string
import subprocess
import sys
import tempfile
import tomllib
import unittest
from pathlib import Path
from typing import NamedTuple

RULES = Path(__file__).resolve().parent.parent / ".gitleaks.toml"
CUSTOM_RULE = "token-cli-argument"
LISTED_WORDS = ("token", "password", "secret", "apikey", "api-key", "api_key")
SCRIPT_ENDINGS = (".sh", ".ps1", ".py", ".bat", ".cmd", ".yml", ".yaml", ".gradle", ".kts")
# Values that are not literals, keyed by their first character; each is 8 or more characters long.
PLACEHOLDERS = {"$": "$DEPLOY_VALUE", "%": "%DEPLOY_VALUE%", "<": "<deploy-value>", "{": "{deploy_value}"}
# Names that go on after a listed word, and a flag that takes no value followed by a second flag.
NAME_GOING_ON_AFTER_THE_WORD = "--token-file"
NAME_GOING_ON_AS_A_PLURAL = "--max-tokens"
FLAG_TAKING_NO_VALUE = "--with-token"
SECOND_FLAG = "--hostname"
FIXED_SEED = 20261206


def random_text(length):
    """Letters and digits, the same on every run."""
    return "".join(random.Random(FIXED_SEED).choices(string.ascii_letters + string.digits, k=length))


def provider_shaped_canary():
    """Shaped like a GitHub classic personal access token: its four-character prefix, then 36 letters and digits."""
    return "gh" + "p_" + random_text(36)


def literal_value(length=16):
    return random_text(length)


def flag_line(flag, value, separator=" "):
    return flag + separator + value


def other_literal_value(length=16):
    """Letters and digits from a second seed, so it differs from literal_value()."""
    return "".join(random.Random(FIXED_SEED + 1).choices(string.ascii_letters + string.digits, k=length))


class Scan(NamedTuple):
    status: int
    rule_ids: list
    stdout: str
    stderr: str
    report: str


def scan(files):
    """Runs gitleaks on a new folder holding the given files (name to one line of text) and returns what it wrote."""
    with tempfile.TemporaryDirectory() as scanned, tempfile.TemporaryDirectory() as elsewhere:
        for name, line in files.items():
            Path(scanned, name).write_text(line + "\n", encoding="utf-8")
        report_path = Path(elsewhere, "report.json")
        done = subprocess.run(
            ["gitleaks", "dir", scanned, "--config", str(RULES), "--redact", "--no-banner", "--verbose",
             "--report-format", "json", "--report-path", str(report_path)],
            capture_output=True, text=True, cwd=elsewhere)
        report = report_path.read_text(encoding="utf-8") if report_path.exists() else ""
        rule_ids = [finding["RuleID"] for finding in json.loads(report)] if report.strip() else []
        return Scan(done.returncode, rule_ids, done.stdout, done.stderr, report)


def scan_as_the_ci_job_does(files):
    """Like scan(), with the flags of the CI job's history scan: no --verbose, and inline allow comments ignored.
    Returns the scan and the lines the job prints from the report: rule, file, line and commit."""
    with tempfile.TemporaryDirectory() as scanned, tempfile.TemporaryDirectory() as elsewhere:
        for name, line in files.items():
            Path(scanned, name).write_text(line + "\n", encoding="utf-8")
        report_path = Path(elsewhere, "report.json")
        done = subprocess.run(
            ["gitleaks", "dir", scanned, "--config", str(RULES), "--redact", "--no-banner", "--ignore-gitleaks-allow",
             "--report-format", "json", "--report-path", str(report_path)],
            capture_output=True, text=True, cwd=elsewhere)
        report = report_path.read_text(encoding="utf-8") if report_path.exists() else ""
        findings = json.loads(report) if report.strip() else []
        printed = "\n".join(f"{finding['RuleID']}  {finding['File']}:{finding['StartLine']}  commit {finding['Commit']}"
                            for finding in findings)
        found = Scan(done.returncode, [finding["RuleID"] for finding in findings], done.stdout, done.stderr, report)
        return found, printed


class ScanTestCase(unittest.TestCase):
    def assert_found_by_custom_rule(self, found):
        self.assertIn(CUSTOM_RULE, found.rule_ids)
        self.assertEqual(found.status, 1)

    def assert_not_found_by_custom_rule(self, found):
        self.assertNotIn(CUSTOM_RULE, found.rule_ids)

    def assert_no_finding(self, found):
        self.assertEqual(found.rule_ids, [])
        self.assertEqual(found.status, 0)

    def assert_text_absent_from_output(self, text, found):
        for name in ("stdout", "stderr", "report"):
            with self.subTest(output=name):
                self.assertNotIn(text, getattr(found, name), f"the canary is in the scanner's {name}")


class ProviderShapedCanaryTest(ScanTestCase):
    def test_a_provider_shaped_canary_is_found_by_a_built_in_rule(self):  # (a)
        found = scan({"notes.txt": provider_shaped_canary()})
        self.assertTrue([rule for rule in found.rule_ids if rule != CUSTOM_RULE], found.rule_ids)
        self.assertEqual(found.status, 1)

    def test_the_provider_shaped_canary_is_not_in_the_scanners_output(self):  # (e)
        canary = provider_shaped_canary()
        found = scan({"notes.txt": canary})
        self.assertEqual(found.status, 1)
        self.assert_text_absent_from_output(canary, found)


class LiteralFlagValueTest(ScanTestCase):
    def test_a_listed_flag_with_a_literal_value_is_found_by_the_custom_rule(self):  # (b)
        self.assert_found_by_custom_rule(scan({"run.sh": flag_line("--token", literal_value())}))

    def test_the_literal_flag_value_is_not_in_the_scanners_output(self):  # (e)
        value = literal_value()
        found = scan({"run.sh": flag_line("--token", value)})
        self.assert_found_by_custom_rule(found)
        self.assert_text_absent_from_output(value, found)

    def test_a_kebab_name_ending_in_a_listed_word_is_found(self):  # (f)
        self.assert_found_by_custom_rule(scan({"run.sh": flag_line("--auth-token", literal_value())}))

    def test_a_single_dash_pascal_case_name_ending_in_a_listed_word_is_found(self):  # (f)
        self.assert_found_by_custom_rule(scan({"run.ps1": flag_line("-AccessToken", literal_value())}))

    def test_each_separator_is_found(self):  # (h)
        for separator in (" ", "\t", "=", ":"):
            with self.subTest(separator=separator):
                self.assert_found_by_custom_rule(scan({"run.sh": flag_line("--token", literal_value(), separator)}))

    def test_a_quoted_literal_is_found(self):  # (i)
        for quote in ('"', "'"):
            with self.subTest(quote=quote):
                quoted = quote + literal_value() + quote
                self.assert_found_by_custom_rule(scan({"run.sh": flag_line("--token", quoted)}))

    def test_each_listed_word_is_found(self):
        for word in LISTED_WORDS:
            with self.subTest(word=word):
                self.assert_found_by_custom_rule(scan({"run.sh": flag_line("--" + word, literal_value())}))

    def test_a_flag_name_in_upper_case_is_found(self):
        self.assert_found_by_custom_rule(scan({"run.sh": flag_line("--token".upper(), literal_value())}))

    def test_a_value_of_eight_characters_is_found(self):
        self.assert_found_by_custom_rule(scan({"run.sh": flag_line("--token", literal_value(8))}))

    def test_a_value_of_seven_characters_is_not_found(self):
        self.assert_not_found_by_custom_rule(scan({"run.sh": flag_line("--token", literal_value(7))}))


class TwoValuesOnOneLineTest(ScanTestCase):
    def test_two_literal_flag_values_on_one_line_are_both_found_and_neither_is_shown(self):
        first_value, second_value = literal_value(), other_literal_value()
        self.assertNotEqual(first_value, second_value)
        line = flag_line("--token", first_value) + " " + flag_line("--password", second_value)
        found, printed = scan_as_the_ci_job_does({"run.sh": line})
        self.assertEqual(found.rule_ids, [CUSTOM_RULE, CUSTOM_RULE])
        self.assertEqual(found.status, 1)
        for value in (first_value, second_value):
            self.assert_text_absent_from_output(value, found)
            self.assertNotIn(value, printed, "a value is in the lines the CI job prints")


class NotALiteralTest(ScanTestCase):
    def test_a_variable_or_placeholder_value_is_not_found(self):  # (c)
        for first_character, placeholder in PLACEHOLDERS.items():
            with self.subTest(first_character=first_character):
                self.assert_no_finding(scan({"run.sh": flag_line("--token", placeholder)}))

    def test_a_quoted_variable_is_not_found(self):  # (i)
        for quote in ('"', "'"):
            with self.subTest(quote=quote):
                quoted = quote + PLACEHOLDERS["$"] + quote
                self.assert_not_found_by_custom_rule(scan({"run.sh": flag_line("--token", quoted)}))

    def test_a_value_starting_with_a_parenthesis_is_not_found(self):  # (j)
        self.assert_not_found_by_custom_rule(scan({"run.ps1": flag_line("-Token", "(Get-DeployValue)")}))

    def test_a_flag_that_takes_no_value_followed_by_a_second_flag_is_not_found(self):  # (k)
        self.assert_no_finding(scan({"run.sh": flag_line(FLAG_TAKING_NO_VALUE, SECOND_FLAG)}))


class NameThatGoesOnTest(ScanTestCase):
    def test_a_name_that_goes_on_after_the_listed_word_is_not_found(self):  # (g)
        for flag in (NAME_GOING_ON_AFTER_THE_WORD, NAME_GOING_ON_AS_A_PLURAL):
            with self.subTest(flag=flag):
                self.assert_not_found_by_custom_rule(scan({"run.sh": flag_line(flag, literal_value())}))


class FileEndingTest(ScanTestCase):
    def test_each_script_file_ending_is_found(self):
        for ending in SCRIPT_ENDINGS:
            with self.subTest(ending=ending):
                self.assert_found_by_custom_rule(scan({"example" + ending: flag_line("--token", literal_value())}))

    def test_a_script_file_ending_in_upper_case_is_found(self):
        for ending in (".PS1", ".BAT", ".CMD"):
            with self.subTest(ending=ending):
                self.assert_found_by_custom_rule(scan({"EXAMPLE" + ending: flag_line("--token", literal_value())}))

    def test_a_text_or_markdown_file_is_not_found_by_the_custom_rule(self):
        for ending in (".txt", ".md"):
            with self.subTest(ending=ending):
                self.assert_not_found_by_custom_rule(scan({"example" + ending: flag_line("--token", literal_value())}))


class CleanFolderTest(ScanTestCase):
    def test_an_ordinary_file_with_no_secret_gives_no_finding(self):  # (d)
        self.assert_no_finding(scan({"run.sh": "echo building the project"}))


class RulesFileTest(unittest.TestCase):
    def setUp(self):
        self.rules = tomllib.loads(RULES.read_text(encoding="utf-8"))

    def test_the_rules_file_extends_the_built_in_rules_and_disables_none(self):
        self.assertEqual(self.rules.get("extend"), {"useDefault": True})

    def test_the_rules_file_has_no_allowlist(self):
        for table in [self.rules] + self.rules.get("rules", []):
            with self.subTest(table=table.get("id", "top level")):
                self.assertNotIn("allowlist", table)
                self.assertNotIn("allowlists", table)

    def test_no_ignore_file_lies_beside_the_rules_file(self):
        self.assertFalse(RULES.with_name(".gitleaksignore").exists())


if __name__ == "__main__":
    if shutil.which("gitleaks") is None:
        sys.exit("gitleaks is not on PATH: these tests run in the secret-scan job, which installs it")
    unittest.main()
