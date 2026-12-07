"""Tests for the pre-commit hook in .githooks/pre-commit: which commits it refuses and what it prints.

Each test makes a throwaway repository in a temporary folder, copies the hook and the rules file
.gitleaks.toml into it, turns the hook on there alone, stages one file and tries to commit it.
No other repository's settings are touched.

The tests that scan need gitleaks on PATH; the secret-scan job in CI puts it there. Without it they fail,
they do not skip. The test of a missing scanner takes gitleaks off PATH itself, so it runs anywhere git does.

    python3 test_pre_commit_hook.py

No file holds a value a scanner would match. Every canary is built from parts when the tests run,
and every line with a flag and a value is joined from a flag string and a value variable.
"""

import os
import random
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
NO_SCANNER = "gitleaks is not on PATH: these tests run in the secret-scan job, which installs it"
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


def path_without_gitleaks():
    """The current PATH with every folder that holds gitleaks left out."""
    folders = os.environ.get("PATH", "").split(os.pathsep)
    return os.pathsep.join(folder for folder in folders if shutil.which("gitleaks", path=folder) is None)


class Commit(NamedTuple):
    status: int
    stdout: str
    stderr: str
    commits: int


def git(repository, *arguments, env=None):
    return subprocess.run(["git", "-C", str(repository), *arguments],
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


class HookTestCase(unittest.TestCase):
    def assert_refused(self, commit):
        self.assertNotEqual(commit.status, 0, "the commit went through")
        self.assertEqual(commit.commits, 0, "a commit exists after the refusal")

    def assert_text_absent_from_output(self, text, commit):
        for name in ("stdout", "stderr"):
            with self.subTest(output=name):
                self.assertNotIn(text, getattr(commit, name), f"the canary is in the commit's {name}")


class ScanningHookTest(HookTestCase):
    def setUp(self):
        if shutil.which("gitleaks") is None:
            self.fail(NO_SCANNER)

    def test_a_staged_provider_shaped_canary_is_refused_and_not_shown(self):  # criterion 2
        canary = provider_shaped_canary()
        commit = commit_one_file("notes.txt", canary)
        self.assert_refused(commit)
        self.assert_text_absent_from_output(canary, commit)

    def test_a_staged_literal_flag_value_is_refused_and_not_shown(self):  # criterion 2
        value = literal_value()
        commit = commit_one_file("run.sh", flag_line("--token", value))
        self.assert_refused(commit)
        self.assert_text_absent_from_output(value, commit)

    def test_an_ordinary_staged_file_is_committed(self):  # criterion 3
        commit = commit_one_file("run.sh", "echo building the project")
        self.assertEqual(commit.status, 0, commit.stderr)
        self.assertEqual(commit.commits, 1)


class MissingScannerTest(HookTestCase):
    def test_without_gitleaks_the_commit_is_refused_with_one_line_naming_it_and_the_readme(self):  # criterion 4
        search_path = path_without_gitleaks()
        if shutil.which("git", path=search_path) is None:
            self.fail("git shares a folder with gitleaks, so gitleaks cannot be taken off PATH for this test")
        commit = commit_one_file("run.sh", "echo building the project", env=dict(os.environ, PATH=search_path))
        self.assert_refused(commit)
        lines = commit.stderr.strip().splitlines()
        self.assertEqual(len(lines), 1, commit.stderr)
        self.assertIn("gitleaks", lines[0])
        self.assertIn("README", lines[0])


if __name__ == "__main__":
    if shutil.which("gitleaks") is None:
        sys.exit(NO_SCANNER)
    unittest.main()
