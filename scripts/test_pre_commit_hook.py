"""Tests for the pre-commit hook in .githooks/pre-commit: which commits it refuses and what it prints.

Each test makes a throwaway repository in a temporary folder, copies the hook and the rules file
.gitleaks.toml into it, turns the hook on there alone, stages one file and tries to commit it.
No other repository's settings are touched.

The tests that scan need gitleaks on PATH; the secret-scan job in CI puts it there. Without it they fail,
they do not skip. The tests of a missing scanner hand the hook a PATH that has git and not gitleaks,
so they run anywhere git does.

    python3 test_pre_commit_hook.py

No file holds a value a scanner would match. Every canary is built from parts when the tests run,
and every line with a flag and a value is joined from a flag string and a value variable.
"""

import json
import os
import random
import re
import shlex
import shutil
import string
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path
from typing import NamedTuple

ROOT = Path(__file__).resolve().parent.parent
HOOK = ROOT / ".githooks" / "pre-commit"
RULES = ROOT / ".gitleaks.toml"
CUSTOM_RULE = "token-cli-argument"
NO_SCANNER = "gitleaks is not on PATH: these tests run in the secret-scan job, which installs it"
FIXED_SEED = 20261206
# Found before any test changes PATH, so every git call here runs the same git, whatever PATH a test hands down.
GIT = shutil.which("git")


def random_text(length, seed=FIXED_SEED):
    """Letters and digits, the same on every run for the same seed."""
    return "".join(random.Random(seed).choices(string.ascii_letters + string.digits, k=length))


def provider_shaped_canary():
    """Shaped like a GitHub classic personal access token: its four-character prefix, then 36 letters and digits."""
    return "gh" + "p_" + random_text(36)


def literal_value(length=16, seed=FIXED_SEED):
    return random_text(length, seed)


def flag_line(flag, value, separator=" "):
    return flag + separator + value


def finding_line(rule, file_name, line_number):
    """The form the hook prints for one finding: rule, file and line number, nothing else."""
    return f"{rule}  {file_name}:{line_number}"


class Commit(NamedTuple):
    status: int
    stdout: str
    stderr: str
    commits: int

    @property
    def output(self):
        return self.stdout + self.stderr


def git(repository, *arguments, env=None):
    return subprocess.run([GIT, "-C", str(repository), *arguments],
                          capture_output=True, text=True, encoding="utf-8", errors="replace", env=env)


def make_throwaway_repository(folder):
    """A new repository holding a copy of the hook and the rules file, with the hook turned on in it alone."""
    git(folder, "init", "--quiet")
    Path(folder, ".githooks").mkdir()
    shutil.copy2(HOOK, Path(folder, ".githooks", "pre-commit"))
    shutil.copy2(RULES, Path(folder, ".gitleaks.toml"))
    for name, value in (("core.hooksPath", ".githooks"), ("user.name", "Test"),
                        ("user.email", "test@example.invalid"), ("commit.gpgsign", "false")):
        git(folder, "config", name, value)


def count_commits(folder):
    if git(folder, "rev-parse", "--verify", "--quiet", "HEAD").returncode != 0:
        return 0
    return int(git(folder, "rev-list", "--count", "HEAD").stdout.strip())


def commit_one_file(name, line, env=None):
    """Stages one file holding one line in a throwaway repository, tries to commit it, and returns what happened."""
    with tempfile.TemporaryDirectory() as folder:
        make_throwaway_repository(folder)
        Path(folder, name).write_text(line + "\n", encoding="utf-8", newline="\n")
        git(folder, "add", name)
        done = git(folder, "commit", "--message", "Add one file", env=env)
        return Commit(done.returncode, done.stdout, done.stderr, count_commits(folder))


def write_git_wrapper(folder):
    """A script named git in the folder that runs the git found at the start, so a PATH can have git without
    the folder git was installed in. On the missing-scanner path the hook needs only git on its PATH (it stops
    before it uses mktemp or awk), plus on Windows the sh that git starts it with, so this one wrapper is enough."""
    wrapper = Path(folder, "git")
    wrapper.write_text("#!/bin/sh\nexec " + shlex.quote(Path(GIT).as_posix()) + ' "$@"\n',
                       encoding="utf-8", newline="\n")
    wrapper.chmod(0o755)


def folders_without_gitleaks():
    """The current PATH's folders, less every folder that holds gitleaks."""
    folders = os.environ.get("PATH", "").split(os.pathsep)
    return [folder for folder in folders if shutil.which("gitleaks", path=folder) is None]


STAND_IN_SCANNER = """#!/bin/sh
# A stand-in for gitleaks: records the report path it was given, whether that file existed while it ran and
# whether it lay in the folder TMPDIR names, writes the prepared report into it, and exits with the prepared
# status.
while [ $# -gt 0 ]; do
    if [ "$1" = "--report-path" ]; then report="$2"; fi
    shift
done
printf '%s\\n' "$report" > "$STAND_IN_RECORD"
if [ -f "$report" ]; then echo existed >> "$STAND_IN_RECORD"; else echo missing >> "$STAND_IN_RECORD"; fi
if [ "$(dirname "$report")" -ef "$TMPDIR" ]; then where=in-temp; else where=elsewhere; fi
echo "$where" >> "$STAND_IN_RECORD"
cat "$STAND_IN_REPORT" > "$report"
exit "$STAND_IN_STATUS"
"""
FINDING_LINE = re.compile(r"^(\S+)  (\S+):(\d+)\r?$")


class StandInRun(NamedTuple):
    commit: Commit
    recorded: list  # the report path the stand-in was given, "existed" or "missing", "in-temp" or "elsewhere"
    left_in_temp_folder: list  # names left in the hook's own TMPDIR after the hook returned


def commit_with_stand_in_scanner(report_text, status):
    """Stages one file in a throwaway repository and commits it with a stand-in named gitleaks first on PATH.
    The hook's TMPDIR is a folder of its own, so the report made by mktemp lands there; the stand-in's record
    is kept beside it, outside that folder."""
    with tempfile.TemporaryDirectory() as scratch:
        scratch = Path(scratch)
        repository, bin_folder, temp_folder = (scratch / name for name in ("repository", "bin", "temp"))
        for folder in (repository, bin_folder, temp_folder):
            folder.mkdir()
        make_throwaway_repository(repository)
        stand_in = bin_folder / "gitleaks"
        stand_in.write_text(STAND_IN_SCANNER, encoding="utf-8", newline="\n")
        stand_in.chmod(0o755)
        (scratch / "report.json").write_text(report_text, encoding="utf-8", newline="\n")
        env = dict(os.environ, PATH=os.pathsep.join([str(bin_folder), os.environ.get("PATH", "")]),
                   TMPDIR=temp_folder.as_posix(), STAND_IN_STATUS=str(status),
                   STAND_IN_RECORD=(scratch / "record.txt").as_posix(),
                   STAND_IN_REPORT=(scratch / "report.json").as_posix())
        Path(repository, "notes.txt").write_text("range\n", encoding="utf-8", newline="\n")
        git(repository, "add", "notes.txt")
        done = git(repository, "commit", "--message", "Add one file", env=env)
        commit = Commit(done.returncode, done.stdout, done.stderr, count_commits(repository))
        recorded = (scratch / "record.txt").read_text(encoding="utf-8").splitlines()
        return StandInRun(commit, recorded, sorted(path.name for path in temp_folder.iterdir()))


def pretty_report(findings):
    """A report the way gitleaks writes it: a JSON list, indented, one field per line."""
    return json.dumps(findings, indent=2) + "\n"


class HookTestCase(unittest.TestCase):
    def assert_refused(self, commit):
        self.assertNotEqual(commit.status, 0, "the commit went through")
        self.assertEqual(commit.commits, 0, "a commit exists after the refusal")

    def assert_text_absent_from_output(self, text, commit, what="the canary"):
        """No subtests: the first stream that shows the text ends the test, and its message names both."""
        for name in ("stdout", "stderr"):
            self.assertNotIn(text, getattr(commit, name), f"{what} is in {name}")

    def assert_finding_shown_as_rule_file_and_line(self, pattern, commit):
        self.assertRegex(commit.output, re.compile("^" + pattern + "\r?$", re.MULTILINE),
                         "no line in the form: rule, two spaces, file:line")


class ScanningHookTest(HookTestCase):
    def setUp(self):
        if shutil.which("gitleaks") is None:
            self.fail(NO_SCANNER)

    def test_a_staged_provider_shaped_canary_is_refused_and_not_shown(self):  # criterion 2
        canary = provider_shaped_canary()
        commit = commit_one_file("notes.txt", canary)
        # A value shown is checked first, so the first failure says whether one was shown.
        self.assert_text_absent_from_output(canary, commit)
        self.assert_refused(commit)
        self.assert_finding_shown_as_rule_file_and_line(r"[\w.-]+  " + re.escape("notes.txt:1"), commit)

    def test_a_staged_literal_flag_value_is_refused_and_not_shown(self):  # criterion 2
        value = literal_value()
        staged_line = flag_line("--token", value)
        commit = commit_one_file("run.sh", staged_line)
        self.assert_text_absent_from_output(value, commit, "the value")
        self.assert_refused(commit)
        self.assert_finding_shown_as_rule_file_and_line(re.escape(finding_line(CUSTOM_RULE, "run.sh", 1)), commit)
        # No line context: neither the staged line nor its flag, so not the line with its value replaced either.
        self.assertNotIn(staged_line, commit.output, "the staged line is in the output")
        self.assertNotIn("--token", commit.output, "the output holds the staged line around a finding")

    def test_two_values_on_one_staged_line_are_both_refused_and_neither_is_shown(self):  # criterion 2
        first_value = literal_value(seed=FIXED_SEED)
        second_value = literal_value(seed=FIXED_SEED + 1)
        self.assertNotEqual(first_value, second_value)
        first_flag = "--token"
        second_flag = "--password"
        staged_line = flag_line(first_flag, first_value) + " " + flag_line(second_flag, second_value)
        commit = commit_one_file("run.sh", staged_line)
        # A value shown is checked first, so the first failure says which value was shown, and where.
        self.assert_text_absent_from_output(first_value, commit, "the first value")
        self.assert_text_absent_from_output(second_value, commit, "the second value")
        self.assert_refused(commit)
        self.assert_finding_shown_as_rule_file_and_line(re.escape(finding_line(CUSTOM_RULE, "run.sh", 1)), commit)
        for flag in (first_flag, second_flag):
            self.assertNotIn(flag, commit.output, "the output holds the staged line around a finding")

    def test_an_ordinary_staged_file_is_committed(self):  # criterion 3
        commit = commit_one_file("run.sh", "echo building the project")
        self.assertEqual(commit.status, 0, commit.stderr)
        self.assertEqual(commit.commits, 1)


class StandInScannerHookTest(HookTestCase):
    """Written rules of the hook's report handling, proved with a stand-in scanner: no gitleaks is needed."""

    def finding_lines(self, commit):
        return [line for line in commit.stderr.splitlines() if FINDING_LINE.match(line)]

    def assert_report_removed(self, run):
        # Two things the removal check stands on: the report was there while the scanner ran, and it lay in the
        # hook's own temp folder, so the listing of that folder afterwards is the place to look for it.
        self.assertEqual(run.recorded[1:], ["existed", "in-temp"],
                         "the report did not exist while the scanner ran, or was not in the hook's temp folder")
        report_name = re.split(r"[\\/]", run.recorded[0])[-1]
        self.assertTrue(report_name, "the scanner was given no report path")
        self.assertNotIn(report_name, run.left_in_temp_folder, "the report is still there after the hook returned")

    def test_the_report_is_removed_on_exit_whether_the_scanner_passes_or_refuses(self):
        # .githooks/pre-commit:27: "The report holds each finding's matched text, so it is never printed
        # and is removed on exit." Checked on both exits: the scanner's 0, and its non-zero refusal.
        finding = dict([("RuleID", "toyA"), ("File", "blue.txt"), ("StartLine", 7)])
        for status, report in ((0, "[]\n"), (1, pretty_report([finding]))):
            with self.subTest(scanner_status=status):
                run = commit_with_stand_in_scanner(report, status)
                self.assertEqual(run.commit.status, status)
                self.assert_report_removed(run)

    def test_each_finding_is_printed_with_its_own_rule_file_and_line_in_whatever_field_order(self):
        # .githooks/pre-commit:4: "For each finding it prints only the rule, the file and the line number";
        # :36-37: "they are printed when the finding's object closes, whatever order they came in."
        first = dict([("RuleID", "toyA"), ("Description", "toy-text-one"), ("File", "blue.txt"),
                             ("StartLine", 7)])
        second = dict([("StartLine", 19), ("File", "green.txt"), ("Description", "toy-text-two"),
                              ("RuleID", "toyB")])
        run = commit_with_stand_in_scanner(pretty_report([first, second]), 1)
        triples = {FINDING_LINE.match(line).groups() for line in self.finding_lines(run.commit)}
        self.assertEqual(triples, {("toyA", "blue.txt", "7"), ("toyB", "green.txt", "19")},
                         "the finding lines are not the two findings' own rule, file and line")
        self.assertEqual(len(self.finding_lines(run.commit)), 2, "a finding is printed more or less than once")
        for text in ("toy-text-one", "toy-text-two"):
            self.assertNotIn(text, run.commit.output, "a field other than rule, file and line is in the output")

    def test_two_findings_with_one_rule_file_and_line_give_two_identical_lines(self):
        # .githooks/pre-commit:4: "For each finding it prints ...": two findings, so two lines, even when equal.
        first = dict([("RuleID", "toyA"), ("File", "blue.txt"), ("StartLine", 7), ("Description", "one")])
        second = dict([("RuleID", "toyA"), ("File", "blue.txt"), ("StartLine", 7), ("Description", "two")])
        run = commit_with_stand_in_scanner(pretty_report([first, second]), 1)
        self.assertEqual(self.finding_lines(run.commit), [finding_line("toyA", "blue.txt", 7)] * 2,
                         "two findings with one rule, file and line are not two identical lines")


class MissingScannerTest(HookTestCase):
    def setUp(self):
        self.assertIsNotNone(GIT, "git is not on PATH")
        self.wrapper_folder = tempfile.mkdtemp()
        self.addCleanup(shutil.rmtree, self.wrapper_folder)
        write_git_wrapper(self.wrapper_folder)

    def assert_refused_with_one_line_naming_gitleaks_and_the_readme(self, search_path):
        commit = commit_one_file("run.sh", "echo building the project", env=dict(os.environ, PATH=search_path))
        self.assert_refused(commit)
        lines = commit.stderr.strip().splitlines()
        self.assertEqual(len(lines), 1, commit.stderr)
        self.assertIn("gitleaks", lines[0])
        self.assertIn("README", lines[0])

    def test_without_gitleaks_the_commit_is_refused_with_one_line_naming_it_and_the_readme(self):  # criterion 4
        search_path = os.pathsep.join([self.wrapper_folder] + folders_without_gitleaks())
        self.assert_refused_with_one_line_naming_gitleaks_and_the_readme(search_path)

    def test_with_only_the_git_wrapper_on_path_the_commit_is_still_refused(self):  # criterion 4
        # As if git and gitleaks shared a folder: that folder is left out, and git is reached by the wrapper alone.
        # Git for Windows starts a hook's "#!/bin/sh" with the sh it finds on PATH, so there sh's folder is added.
        folders = [self.wrapper_folder]
        if os.name == "nt":
            folders.append(self.folder_of_the_sh_git_starts_hooks_with())
        self.assert_refused_with_one_line_naming_gitleaks_and_the_readme(os.pathsep.join(folders))

    def folder_of_the_sh_git_starts_hooks_with(self):
        sh = shutil.which("sh")
        if sh is None:
            self.fail("sh is not on PATH, so git cannot start the hook on Windows")
        folder = os.path.dirname(sh)
        if shutil.which("gitleaks", path=folder) is not None:
            self.fail("gitleaks shares a folder with sh, so it cannot be left off the hook's PATH on Windows")
        return folder


if __name__ == "__main__":
    if shutil.which("gitleaks") is None:
        sys.exit(NO_SCANNER)
    unittest.main()
