"""Tests for the deploy rule, the run record the judge writes, and the redeploy script. No server, no Gradle.

    python test_deploy_gate.py

Decision record 3 (docs/decisions/0003-server-checks-stay-out-of-ci.md): "no build is deployed for testing unless
that command said AS EXPECTED on its commit"; its amendment of 2026-12-08 has the rule enforced by a script. The
expected lines below are the rule's table, word for word.
"""

import hashlib
import json
import os
import re
import shutil
import subprocess
import sys
import tempfile
import unittest
import unittest.mock
import zipfile
from pathlib import Path

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))
import check_results  # noqa: E402  (the path line above has to come first)
import deploy_gate  # noqa: E402
import run_record  # noqa: E402

C = "c0ffee" + "0" * 34
R = "beef00" + "1" * 34
OLDER = "dead00" + "2" * 34
PRUNED = "0dd000" + "3" * 34
TOP = "/work/tree"
TIME = "2026-12-08T10:00:00Z"
SUMMARY = "238 checks: 234 passed, 4 failed; 4 known gaps, 0 accepted either way"
PAPER = "spikes/body-paper"
NEOFORGE = "spikes/body-neoforge"

ROW_1 = f"refused: uncommitted changes in {TOP}; commit or discard them"
ROW_2 = "refused: cannot read commit {asked}"
ROW_2A = "refused: the newest run recorded on {c} FAILED ({time}); run gradlew headlessChecks on {c}"
ROW_3 = f"deploying {C}: checks AS EXPECTED on this commit, {TIME}, {SUMMARY}"
ROW_4 = "deploying {c}: checks AS EXPECTED on {r}, which differs only in documents ({n} files)"
ROW_5 = "deploying {c}: declared verified at {r}, which differs only in documents ({n} files)"
ROW_4_FORMS = "deploying {c}: checks AS EXPECTED on {r}, which differs only in documents and issue forms ({n} files)"
ROW_5_FORMS = "deploying {c}: declared verified at {r}, which differs only in documents and issue forms ({n} files)"
ROW_5_FAILED = ("refused: declared verified at {r}, but the newest run recorded on {r} FAILED ({time}); "
                "run gradlew headlessChecks on {c}")
ROW_6 = ("refused: no AS EXPECTED full run recorded for {c} or for a commit that differs from it only in documents "
         "or issue forms; run gradlew headlessChecks on {c}")
UNEXPECTED = "refused: the deploy rule could not be applied ({kind}); nothing was deployed"


def record(commit=C, clean=True, time=TIME, spike=PAPER, summary=SUMMARY, verdict="AS EXPECTED"):
    return json.dumps({"commit": commit, "clean": clean, "time": time, "spike": spike, "summary": summary,
                       "verdict": verdict})


def declaration(commit=R, full_runs=5, as_expected=5):
    return json.dumps({"paper": {"checks": {"commit": commit, "full_runs": full_runs, "as_expected": as_expected}}})


def commit_question(name):
    return ("rev-parse", "--verify", "--quiet", "--end-of-options", f"{name}^{{commit}}")


class FakeGit:
    """The rule's one git function, answering from a table the test fills in. A call it was not given fails, as git
    failing would; so does asking whether a commit in `missing` is a commit. The calls are kept so a test can see what
    was asked."""

    def __init__(self, record_folder, changes="", declared=None, diffs=None, missing=()):
        self.calls = []
        self.missing = {commit_question(commit) for commit in missing}
        self.answers = {
            ("rev-parse", "--show-toplevel"): TOP + "\n",
            ("status", "--porcelain", "--untracked-files=all"): changes,
            ("rev-parse", "--path-format=absolute", "--git-common-dir"): str(record_folder) + "\n",
            ("ls-tree", "-z", "--name-only", "--full-tree", C, "--", deploy_gate.DECLARATION):
                "" if declared is None else deploy_gate.DECLARATION + "\0",
            ("show", f"{C}:{deploy_gate.DECLARATION}"): declared,
        }
        for commit in (C, R, OLDER, PRUNED):
            self.answers[commit_question(commit)] = commit + "\n"
        for (older, newer), names in (diffs or {}).items():
            self.answers[("diff", "--name-only", "--no-renames", "--no-relative", "-z", older, newer, "--")] = \
                "".join(name + "\0" for name in names)

    def __call__(self, args):
        self.calls.append(tuple(args))
        if tuple(args) in self.missing:
            raise run_record.GitFailed("not a commit")
        answer = self.answers.get(tuple(args))
        if answer is None:
            raise run_record.GitFailed(f"no answer for git {' '.join(args)}")
        return answer


class RuleCase(unittest.TestCase):
    def setUp(self):
        self._tmp = tempfile.TemporaryDirectory()
        self.git_folder = Path(self._tmp.name)

    def tearDown(self):
        self._tmp.cleanup()

    def write_record(self, *lines):
        path = self.git_folder / "hallonia" / "run-record.jsonl"
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text("".join(line + "\n" for line in lines), encoding="utf-8")

    def decide(self, asked=C, **fake):
        self.git = FakeGit(self.git_folder, **fake)
        return deploy_gate.decide(asked, self.git)


class TableTest(RuleCase):
    """One test per row of the table, and the no-match case. Hit policy First."""

    def test_row_1_uncommitted_changes_refuse(self):
        self.write_record(record())
        answer = self.decide(changes=" M spikes/body-paper/src/A.java\n")
        self.assertEqual((answer.deploy, answer.line), (False, ROW_1))

    def test_row_2_a_commit_that_cannot_be_resolved_refuses(self):
        answer = self.decide(asked="no-such-branch")
        self.assertEqual((answer.deploy, answer.line), (False, ROW_2.format(asked="no-such-branch")))

    def test_row_2_a_name_that_is_no_commit_refuses(self):
        answer = self.decide(missing=(C,))
        self.assertEqual((answer.deploy, answer.line), (False, ROW_2.format(asked=C)))

    def test_row_2_git_failing_refuses(self):
        self.git = FakeGit(self.git_folder)
        del self.git.answers[("status", "--porcelain", "--untracked-files=all")]
        answer = deploy_gate.decide(C, self.git)
        self.assertEqual((answer.deploy, answer.line), (False, ROW_2.format(asked=C)))

    def test_row_2a_the_newest_run_on_the_commit_failed_refuses(self):
        self.write_record(record(), record(verdict="FAILED", time="2026-12-08T11:00:00Z"))
        answer = self.decide()
        self.assertEqual((answer.deploy, answer.line),
                         (False, ROW_2A.format(c=C, time="2026-12-08T11:00:00Z")))

    def test_row_3_a_clean_full_as_expected_run_on_the_commit_itself_deploys(self):
        self.write_record(record())
        answer = self.decide()
        self.assertEqual((answer.deploy, answer.line), (True, ROW_3))

    def test_row_4_a_run_on_a_commit_that_differs_only_in_documents_deploys(self):
        self.write_record(record(commit=R))
        answer = self.decide(diffs={(R, C): ["docs/known-issues.md", "spikes/body-paper/README.md",
                                             "verified-versions.json"]})
        self.assertEqual((answer.deploy, answer.line), (True, ROW_4.format(c=C, r=R, n=3)))

    def test_row_5_the_declaration_at_the_commit_names_a_run_that_differs_only_in_documents_deploys(self):
        answer = self.decide(declared=declaration(), diffs={(R, C): ["docs/known-issues.md", "README.md"]})
        self.assertEqual((answer.deploy, answer.line), (True, ROW_5.format(c=C, r=R, n=2)))

    def test_row_6_nothing_recorded_and_nothing_declared_refuses(self):
        answer = self.decide()
        self.assertEqual((answer.deploy, answer.line), (False, ROW_6.format(c=C)))


class HitPolicyTest(RuleCase):
    def test_row_1_comes_before_a_record_on_the_commit(self):
        self.write_record(record())
        self.assertEqual(self.decide(changes="?? new.txt\n").line, ROW_1)

    def test_row_2a_comes_before_row_4_and_row_5(self):
        self.write_record(record(commit=R), record(verdict="FAILED"))
        answer = self.decide(declared=declaration(), diffs={(R, C): ["docs/a.md"]})
        self.assertEqual(answer.line, ROW_2A.format(c=C, time=TIME))

    def test_row_3_comes_before_row_4_and_row_5(self):
        self.write_record(record(commit=R), record())
        answer = self.decide(declared=declaration(), diffs={(R, C): ["docs/a.md"]})
        self.assertEqual(answer.line, ROW_3)

    def test_row_4_comes_before_row_5(self):
        self.write_record(record(commit=R))
        answer = self.decide(declared=declaration(), diffs={(R, C): ["docs/a.md"]})
        self.assertEqual(answer.line, ROW_4.format(c=C, r=R, n=1))


class RecordLineTest(RuleCase):
    """What a line of the run record must be to count for rows 2a, 3 and 4."""

    def test_a_run_with_uncommitted_changes_never_counts(self):
        self.write_record(record(clean=False))
        self.assertEqual(self.decide().line, ROW_6.format(c=C))

    def test_a_failed_run_with_uncommitted_changes_does_not_hide_a_clean_pass(self):
        self.write_record(record(), record(clean=False, verdict="FAILED"))
        self.assertEqual(self.decide().line, ROW_3)

    def test_a_failed_run_then_a_pass_deploys(self):
        self.write_record(record(verdict="FAILED", time="2026-12-08T09:00:00Z"), record())
        self.assertEqual(self.decide().line, ROW_3)

    def test_a_neoforge_run_never_counts_for_paper(self):
        self.write_record(record(spike=NEOFORGE), record(commit=R, spike=NEOFORGE))
        self.assertEqual(self.decide(diffs={(R, C): ["docs/a.md"]}).line, ROW_6.format(c=C))

    def test_a_neoforge_failure_does_not_hide_a_paper_pass(self):
        self.write_record(record(), record(spike=NEOFORGE, verdict="FAILED"))
        self.assertEqual(self.decide().line, ROW_3)

    def test_row_3_names_the_newest_line_for_the_commit(self):
        self.write_record(record(time="2026-12-07T09:00:00Z"), record())
        self.assertEqual(self.decide().line, ROW_3)

    def test_row_4_takes_the_newest_record_that_fits_and_stops(self):
        self.write_record(record(commit=OLDER), record(commit=R))
        answer = self.decide(diffs={(R, C): ["docs/a.md"], (OLDER, C): ["docs/a.md", "docs/b.md"]})
        self.assertEqual(answer.line, ROW_4.format(c=C, r=R, n=1))
        self.assertNotIn(OLDER, " ".join(" ".join(call) for call in self.git.calls))

    def test_row_4_passes_over_a_newer_record_that_differs_in_code(self):
        self.write_record(record(commit=OLDER), record(commit=R))
        answer = self.decide(diffs={(R, C): ["spikes/body-paper/src/A.java"], (OLDER, C): ["docs/a.md"]})
        self.assertEqual(answer.line, ROW_4.format(c=C, r=OLDER, n=1))

    def test_row_4_passes_over_a_commit_whose_newest_run_failed(self):
        self.write_record(record(commit=OLDER), record(commit=R), record(commit=R, verdict="FAILED"))
        answer = self.decide(diffs={(R, C): ["docs/a.md"], (OLDER, C): ["docs/a.md"]})
        self.assertEqual(answer.line, ROW_4.format(c=C, r=OLDER, n=1))

    def test_row_4_alone_a_commit_whose_newest_run_failed_refuses(self):
        self.write_record(record(commit=R), record(commit=R, verdict="FAILED"))
        self.assertEqual(self.decide(diffs={(R, C): ["docs/a.md"]}).line, ROW_6.format(c=C))

    def test_row_4_passes_over_a_pruned_commit_and_counts_it(self):
        self.write_record(record(commit=R), record(commit=PRUNED))
        answer = self.decide(diffs={(R, C): ["docs/a.md"]}, missing=(PRUNED,))
        self.assertEqual((answer.deploy, answer.line, answer.skipped), (True, ROW_4.format(c=C, r=R, n=1), 1))

    def test_row_4_passes_over_a_commit_that_cannot_be_compared_and_counts_it(self):
        self.write_record(record(commit=OLDER), record(commit=R))
        answer = self.decide(diffs={(OLDER, C): ["docs/a.md"]})  # git has no answer for R against C
        self.assertEqual((answer.deploy, answer.line, answer.skipped), (True, ROW_4.format(c=C, r=OLDER, n=1), 1))

    def test_row_4_alone_a_commit_that_cannot_be_compared_refuses(self):
        self.write_record(record(commit=R))
        answer = self.decide()
        self.assertEqual((answer.deploy, answer.line, answer.skipped), (False, ROW_6.format(c=C), 1))

    def test_row_4_passes_over_a_commit_git_fails_on_and_counts_it(self):
        self.write_record(record(commit=OLDER), record(commit=R))
        self.git = FakeGit(self.git_folder, diffs={(R, C): ["docs/a.md"], (OLDER, C): ["docs/a.md"]})
        del self.git.answers[commit_question(R)]
        answer = deploy_gate.decide(C, self.git)
        self.assertEqual((answer.deploy, answer.line, answer.skipped), (True, ROW_4.format(c=C, r=OLDER, n=1), 1))

    def test_lines_it_cannot_read_are_skipped_and_counted(self):
        broken = ["not json", json.dumps({"commit": C, "clean": True}), "[]", record(clean="yes"),
                  record(commit="abc"), record(verdict="MAYBE")]
        self.write_record(*broken, record())
        answer = self.decide()
        self.assertEqual((answer.line, answer.skipped), (ROW_3, 6))

    def test_the_answer_never_rests_on_a_line_it_cannot_read(self):
        self.write_record(record()[:-1])
        answer = self.decide()
        self.assertEqual((answer.line, answer.skipped), (ROW_6.format(c=C), 1))

    def test_no_record_file_is_no_record(self):
        answer = self.decide()
        self.assertEqual((answer.line, answer.skipped), (ROW_6.format(c=C), 0))


class DocumentsTest(RuleCase):
    """A document is a file under docs/, a file whose name ends .md and that is not under ai/ or under a folder named
    src, or verified-versions.json at the root. An issue form is a file under .github/ISSUE_TEMPLATE/, exactly so
    written. Nothing else differs without a run."""

    def answer_for(self, names):
        self.write_record(record(commit=R))
        return self.decide(diffs={(R, C): names})

    def test_documents(self):
        for name in ("docs/decisions/0003-server-checks-stay-out-of-ci.md", "docs/research/table.tsv", "README.md",
                     "spikes/body-paper/README.md", "CLAUDE.md", "verified-versions.json", "docs/src/a.md",
                     "spikes/srcs/a.md", "spikes/body-paper/test-world/README.md"):
            with self.subTest(name=name):
                answer = self.answer_for([name])
                self.assertEqual((answer.deploy, answer.line), (True, ROW_4.format(c=C, r=R, n=1)))

    def test_not_documents(self):
        for name in ("ai/loop-tools.json", "spikes/deploy_gate.py", "spikes/body-paper/redeploy.sh",
                     ".github/workflows/checks.yml", ".claude/settings.json", "spikes/body-paper/expected-results.tsv",
                     "spikes/body-paper/src/main/java/A.java", "notes.MD", "readme.md.bak", "src/docs/a.java",
                     "spikes/verified-versions.json", "ai/prompt.md", "ai/evaluation/notes.md", "src/a.md",
                     "spikes/body-paper/src/main/resources/lines.md", "core/src/a.md"):
            with self.subTest(name=name):
                answer = self.answer_for(["docs/a.md", name])
                self.assertEqual((answer.deploy, answer.line), (False, ROW_6.format(c=C)))

    def test_issue_forms_do_not_ask_for_a_run_and_the_line_names_them(self):
        form = ".github/ISSUE_TEMPLATE/bug.yml"
        for names in ([form], [form, ".github/ISSUE_TEMPLATE/config.yml"], ["docs/a.md", form]):
            with self.subTest(names=names):
                answer = self.answer_for(names)
                self.assertEqual((answer.deploy, answer.line), (True, ROW_4_FORMS.format(c=C, r=R, n=len(names))))

    def test_an_issue_form_takes_nothing_else_with_it(self):
        for name in (".github/workflows/checks.yml", ".github/dependabot.yml", ".github/ISSUE_TEMPLATE.yml",
                     ".github/issue_template/bug.yml", "spikes/.github/ISSUE_TEMPLATE/bug.yml",
                     ".github/ISSUE_TEMPLATES/bug.yml", ".github/ISSUE_TEMPLATE", "a-file-no-rule-knows"):
            with self.subTest(name=name):
                answer = self.answer_for([".github/ISSUE_TEMPLATE/bug.yml", name])
                self.assertEqual((answer.deploy, answer.line), (False, ROW_6.format(c=C)))

    def test_trees_that_are_the_same_count_as_differing_only_in_documents(self):
        self.write_record(record(commit=R))
        self.assertEqual(self.decide(diffs={(R, C): []}).line, ROW_4.format(c=C, r=R, n=0))


class DeclarationTest(RuleCase):
    """Row 5: verified-versions.json at the commit, paper.checks.commit with full_runs equal to as_expected, >= 1."""

    def test_what_does_not_count(self):
        cases = {
            "fewer as expected than full runs": declaration(full_runs=5, as_expected=4),
            "no runs": declaration(full_runs=0, as_expected=0),
            "runs as text": declaration(full_runs="5", as_expected="5"),
            "runs as true": declaration(full_runs=True, as_expected=True),
            "no commit": json.dumps({"paper": {"checks": {"full_runs": 5, "as_expected": 5}}}),
            "a commit that is not a commit name": declaration(commit=5),
            "not JSON": "{",
            "the NeoForge declaration": json.dumps({"neoforge": {"checks": {"commit": R, "full_runs": 5,
                                                                            "as_expected": 5}}}),
        }
        for name, text in cases.items():
            with self.subTest(case=name):
                answer = self.decide(declared=text, diffs={(R, C): ["docs/a.md"]})
                self.assertEqual(answer.line, ROW_6.format(c=C))

    def test_a_declared_run_that_differs_in_an_issue_form_counts(self):
        answer = self.decide(declared=declaration(), diffs={(R, C): ["docs/a.md", ".github/ISSUE_TEMPLATE/bug.yml"]})
        self.assertEqual((answer.deploy, answer.line), (True, ROW_5_FORMS.format(c=C, r=R, n=2)))

    def test_a_declared_run_that_differs_in_an_issue_form_and_a_workflow_does_not_count(self):
        answer = self.decide(declared=declaration(), diffs={(R, C): [".github/ISSUE_TEMPLATE/bug.yml",
                                                                     ".github/workflows/checks.yml"]})
        self.assertEqual(answer.line, ROW_6.format(c=C))

    def test_a_declared_run_that_differs_in_code_does_not_count(self):
        answer = self.decide(declared=declaration(), diffs={(R, C): ["docs/a.md", "ai/loop-tools.json"]})
        self.assertEqual(answer.line, ROW_6.format(c=C))

    def test_a_declared_commit_that_does_not_exist_falls_to_row_6(self):
        answer = self.decide(declared=declaration(commit=PRUNED), missing=(PRUNED,))
        self.assertEqual(answer.line, ROW_6.format(c=C))

    def test_git_failing_on_the_declared_commit_does_not_meet_row_5(self):
        self.git = FakeGit(self.git_folder, declared=declaration(), diffs={(R, C): ["docs/a.md"]})
        del self.git.answers[commit_question(R)]
        self.assertEqual(deploy_gate.decide(C, self.git).line, ROW_6.format(c=C))

    def test_a_declared_commit_that_cannot_be_compared_does_not_meet_row_5(self):
        answer = self.decide(declared=declaration())  # git has no answer for R against C
        self.assertEqual((answer.deploy, answer.line), (False, ROW_6.format(c=C)))

    def test_a_declared_commit_whose_newest_run_here_failed_refuses(self):
        for lines in ([record(commit=R, verdict="FAILED")],
                      [record(commit=R, time="2026-12-07T09:00:00Z"), record(commit=R, verdict="FAILED")]):
            with self.subTest(lines=len(lines)):
                self.write_record(*lines)
                answer = self.decide(declared=declaration(), diffs={(R, C): ["docs/a.md"]})
                self.assertEqual((answer.deploy, answer.line), (False, ROW_5_FAILED.format(r=R, time=TIME, c=C)))

    def test_a_declared_commit_whose_newest_run_here_passed_after_a_failure_deploys(self):
        self.write_record(record(commit=R, verdict="FAILED", time="2026-12-07T09:00:00Z"), record(commit=R))
        answer = self.decide(declared=declaration(), diffs={(R, C): ["docs/a.md"]})
        self.assertEqual(answer.line, ROW_4.format(c=C, r=R, n=1))

    def test_a_failed_run_on_a_declared_commit_that_differs_in_code_is_the_no_match_line(self):
        self.write_record(record(commit=R, verdict="FAILED"))
        answer = self.decide(declared=declaration(), diffs={(R, C): ["ai/loop-tools.json"]})
        self.assertEqual(answer.line, ROW_6.format(c=C))

    def test_a_failed_run_of_another_spike_or_a_dirty_build_does_not_stop_the_declaration(self):
        self.write_record(record(commit=R, verdict="FAILED", spike=NEOFORGE),
                          record(commit=R, verdict="FAILED", clean=False))
        answer = self.decide(declared=declaration(), diffs={(R, C): ["docs/a.md"]})
        self.assertEqual(answer.line, ROW_5.format(c=C, r=R, n=1))


class FlagTest(RuleCase):
    def test_the_declaration_only_is_one_flag(self):
        self.write_record(record(), record(verdict="FAILED"))
        self.git = FakeGit(self.git_folder)
        answer = deploy_gate.decide(C, self.git, local_record_counts=False)
        self.assertEqual(answer.line, ROW_6.format(c=C))
        self.git = FakeGit(self.git_folder, declared=declaration(), diffs={(R, C): ["docs/a.md"]})
        self.assertEqual(deploy_gate.decide(C, self.git, local_record_counts=False).line,
                         ROW_5.format(c=C, r=R, n=1))

    def test_with_the_flag_off_a_local_failure_does_not_stop_the_declaration(self):
        self.write_record(record(commit=R, verdict="FAILED"))
        self.git = FakeGit(self.git_folder, declared=declaration(), diffs={(R, C): ["docs/a.md"]})
        self.assertEqual(deploy_gate.decide(C, self.git, local_record_counts=False).line,
                         ROW_5.format(c=C, r=R, n=1))

    def test_the_flag_counts_the_local_record_as_built(self):
        self.assertIs(deploy_gate.LOCAL_RECORD_COUNTS, True)


class FailClosedTest(RuleCase):
    def test_an_error_it_does_not_expect_refuses_with_its_kind_only(self):
        def broken(args):
            raise RuntimeError("a message with /a/path in it")
        answer = deploy_gate.decide(C, broken)
        self.assertEqual((answer.deploy, answer.line), (False, UNEXPECTED.format(kind="RuntimeError")))

    def test_an_unreadable_record_refuses(self):
        (self.git_folder / "hallonia" / "run-record.jsonl").mkdir(parents=True)
        answer = self.decide(declared=declaration(), diffs={(R, C): ["docs/a.md"]})
        self.assertFalse(answer.deploy)
        self.assertRegex(answer.line, "^" + re.escape(UNEXPECTED).replace(r"\{kind\}", r"\w+") + "$")
        self.assertNotIn(str(self.git_folder), answer.line)


class CommandLineTest(RuleCase):
    def test_the_line_is_printed_once_and_the_exit_status_says_the_answer(self):
        for deploy, status in ((True, 0), (False, 1)):
            with self.subTest(deploy=deploy):
                printed = []
                code = deploy_gate.report(deploy_gate.Answer(deploy, "the line", 0), printed.append)
                self.assertEqual((code, printed), (status, ["the line"]))

    def test_the_count_of_skipped_lines_comes_after_the_answer(self):
        printed = []
        deploy_gate.report(deploy_gate.Answer(False, "the line", 2), printed.append)
        self.assertEqual(printed, ["the line", "2 lines of the run record could not be read and were skipped"])

    def test_the_wrong_count_of_arguments_is_status_2(self):
        for argv in (["deploy_gate.py"], ["deploy_gate.py", "HEAD"], ["deploy_gate.py", "HEAD", ".", "extra"]):
            with self.subTest(count=len(argv) - 1):
                done = subprocess.run([sys.executable, str(HERE / "deploy_gate.py"), *argv[1:]],
                                      capture_output=True, text=True)
                self.assertEqual((done.returncode, done.stdout), (2, ""))
                self.assertIn("deploy_gate.py <commit>", done.stderr)


# ---- the installed jar: the built one, stamped with the approved commit (TD-10) ----

def plugin_yml(stamp):
    return f"name: Hallonia\nversion: 0.0.1+{stamp}\nmain: dev.hallonia.spike.paper.SpikePlugin\n"


class InstalledJarTest(unittest.TestCase):
    """Small jars made in a temporary folder. The rule: the SHA-256 of the two files is the same, and plugin.yml's
    version in the installed jar ends +<the first 7 characters of the approved commit>, with nothing after them."""

    def setUp(self):
        self._tmp = tempfile.TemporaryDirectory()
        self.tmp = Path(self._tmp.name)

    def tearDown(self):
        self._tmp.cleanup()

    def jar(self, name, stamp=C[:7], entries=None):
        path = self.tmp / name
        with zipfile.ZipFile(path, "w") as archive:
            for entry, text in (entries if entries is not None else {"plugin.yml": plugin_yml(stamp)}).items():
                archive.writestr(entry, text)
        return path

    def pair(self, **jar_arguments):
        """The same bytes in two places: the built jar and the installed copy of it."""
        built = self.jar("built.jar", **jar_arguments)
        installed = self.tmp / "installed.jar"
        shutil.copy(built, installed)
        return installed, built

    def check(self, installed, built, commit=C):
        return deploy_gate.check_installed_jar(installed, built, commit)

    def assert_refused(self, answer, *words):
        self.assertFalse(answer.deploy, answer.line)
        self.assertTrue(answer.line.startswith("refused: "), answer.line)
        self.assertNotIn("\n", answer.line)
        for word in words:
            self.assertIn(word, answer.line)

    def test_the_built_jar_with_the_approved_clean_stamp_is_verified(self):
        answer = self.check(*self.pair())
        self.assertEqual((answer.deploy, answer.line),
                         (True, f"verified: the installed jar is the built one and is stamped {C[:7]}, "
                                f"the approved commit {C}"))

    def test_a_pinned_hash_stands_in_for_the_built_jar_and_a_changed_file_cannot_pass_it(self):
        installed, built = self.pair()
        pin = "sha256:" + hashlib.sha256(built.read_bytes()).hexdigest()
        self.assertTrue(self.check(installed, pin).deploy)
        built.unlink()  # the pin does not depend on the build folder
        self.assertTrue(self.check(installed, pin).deploy)
        other = self.jar("other.jar", entries={"plugin.yml": plugin_yml(C[:7]), "extra.txt": "x"})
        self.assert_refused(self.check(other, pin), "differs", "SHA-256")

    def test_other_bytes_refuse_even_when_the_stamp_is_right(self):
        built = self.jar("built.jar")
        installed = self.jar("installed.jar", entries={"plugin.yml": plugin_yml(C[:7]), "extra.txt": "x"})
        self.assert_refused(self.check(installed, built), "differs", "SHA-256")

    def test_right_bytes_with_another_commit_in_the_stamp_refuse(self):
        self.assert_refused(self.check(*self.pair(stamp=R[:7])), R[:7], C[:7])

    def test_a_dirty_stamp_refuses(self):
        self.assert_refused(self.check(*self.pair(stamp=C[:7] + "-dirty")), "uncommitted")

    def test_an_unknown_stamp_refuses(self):
        self.assert_refused(self.check(*self.pair(stamp="unknown")), "unknown")

    def test_no_stamp_refuses(self):
        for name, entries in (("no plugin.yml", {"other.txt": "x"}),
                              ("no version line", {"plugin.yml": "name: Hallonia\n"}),
                              ("a version without a stamp", {"plugin.yml": "version: 0.0.1\n"})):
            with self.subTest(name):
                self.assert_refused(self.check(*self.pair(entries=entries)), "no stamp")

    def test_line_endings_and_a_byte_order_mark_do_not_matter(self):
        for name, text in (("LF", plugin_yml(C[:7])), ("CRLF", plugin_yml(C[:7]).replace("\n", "\r\n")),
                           ("CR", plugin_yml(C[:7]).replace("\n", "\r")), ("BOM", "\ufeff" + plugin_yml(C[:7])),
                           ("BOM and CRLF", "\ufeff" + plugin_yml(C[:7]).replace("\n", "\r\n"))):
            with self.subTest(name):
                self.assertTrue(self.check(*self.pair(entries={"plugin.yml": text})).deploy)

    def test_a_dirty_mark_a_missing_stamp_or_another_commit_still_refuse_with_crlf(self):
        for stamp, word in ((C[:7] + "-dirty", "uncommitted"), (R[:7], R[:7]), ("unknown", "unknown")):
            with self.subTest(stamp):
                text = plugin_yml(stamp).replace("\n", "\r\n")
                self.assert_refused(self.check(*self.pair(entries={"plugin.yml": text})), word)
        text = "name: Hallonia\r\nversion: 0.0.1\r\n"
        self.assert_refused(self.check(*self.pair(entries={"plugin.yml": text})), "no stamp")

    def test_a_missing_installed_jar_refuses(self):
        built = self.jar("built.jar")
        self.assert_refused(self.check(self.tmp / "absent.jar", built), "installed jar is missing")

    def test_a_missing_built_jar_refuses(self):
        installed, built = self.pair()
        built.unlink()
        self.assert_refused(self.check(installed, built), "built jar is missing")

    def test_a_jar_that_is_not_a_zip_refuses(self):
        built = self.tmp / "built.jar"
        built.write_text("not a zip\n", encoding="utf-8")
        installed = self.tmp / "installed.jar"
        shutil.copy(built, installed)
        self.assert_refused(self.check(installed, built), "not a readable jar")

    def test_a_folder_in_place_of_a_jar_refuses(self):
        built = self.jar("built.jar")
        folder = self.tmp / "folder"
        folder.mkdir()
        self.assert_refused(self.check(folder, built), "missing")

    def test_a_commit_that_is_not_a_full_name_refuses(self):
        installed, built = self.pair()
        for commit in ("", C[:7], C[:-1], "HEAD", C.upper(), C + "\n"):
            with self.subTest(commit=commit):
                self.assert_refused(self.check(installed, built, commit), "full commit name")

    def test_the_stamp_is_the_first_seven_characters_only(self):
        # Two commits that share their first 7 characters cannot be told apart by the stamp: the rule's limit.
        sibling = C[:7] + "9" * 33
        self.assertTrue(self.check(*self.pair(), sibling).deploy)

    def test_the_command_line_says_the_answer_in_its_exit_status(self):
        installed, built = self.pair()
        absent = self.tmp / "absent.jar"
        for jars, commit, status, start in (((installed, built), C, 0, "verified: "),
                                            ((installed, built), R, 1, "refused: "),
                                            ((absent, built), C, 1, "refused: ")):
            with self.subTest(commit=commit, installed=jars[0].name):
                done = subprocess.run([sys.executable, str(HERE / "deploy_gate.py"), "verify-jar",
                                       str(jars[0]), str(jars[1]), commit], capture_output=True, text=True)
                self.assertEqual(done.returncode, status, done.stdout + done.stderr)
                self.assertTrue(done.stdout.startswith(start), done.stdout)
                self.assertEqual(done.stdout.count("\n"), 1, done.stdout)

    def test_the_wrong_count_of_arguments_for_it_is_status_2(self):
        done = subprocess.run([sys.executable, str(HERE / "deploy_gate.py"), "verify-jar", "a", "b"],
                              capture_output=True, text=True)
        self.assertEqual((done.returncode, done.stdout), (2, ""))


# ---- with real git: the judge writes the record, the rule reads it ----

def without_inherited_git_variables(test):
    """GIT_DIR, GIT_INDEX_FILE and the like (set inside a commit hook) override `git -C`: for this test's length the
    environment has none, so no git call of a case can land in the repository that runs the tests."""
    patcher = unittest.mock.patch.dict(os.environ)
    patcher.start()
    test.addCleanup(patcher.stop)
    for name in [name for name in os.environ if name.startswith("GIT_")]:
        del os.environ[name]


def git(folder, *args):
    return subprocess.run(["git", "-C", str(folder), "-c", "user.name=test", "-c", "user.email=test@example.invalid",
                           "-c", "commit.gpgsign=false", *args],
                          capture_output=True, text=True, check=True).stdout


HEADER = "id\tresult\tclaim\tdetail"
EXPECTED = "total\t3\ngap\tFAIL\tno route\n"
AS_EXPECTED_RESULTS = HEADER + "\nplain\tPASS\tc\td\ngap\tFAIL\tc\td\nother\tPASS\tc\td\n"
AS_EXPECTED_STDOUT = "3 checks: 2 passed, 1 failed; 1 known gaps, 0 accepted either way\nAS EXPECTED\n"
HEAD_STAMP = object()  # the judge is handed the stamp of the repository's head, clean


class RealGitCase(unittest.TestCase):
    """A repository made for the test, with the two spike folders and their expected files, committed."""

    def setUp(self):
        if shutil.which("git") is None:
            self.skipTest("no git on this machine")
        without_inherited_git_variables(self)
        self._tmp = tempfile.TemporaryDirectory()
        self.tmp = Path(self._tmp.name)
        self.repo = self.tmp / "repo"
        self.repo.mkdir()
        git(self.repo, "init", "-q")
        for spike in (PAPER, NEOFORGE):
            (self.repo / spike).mkdir(parents=True)
            (self.repo / spike / "expected-results.tsv").write_text(EXPECTED, encoding="utf-8")
        (self.repo / "docs").mkdir()
        (self.repo / "docs" / "a.md").write_text("one\n", encoding="utf-8")
        (self.repo / PAPER / "A.java").write_text("class A {}\n", encoding="utf-8")
        self.commit("first")

    def tearDown(self):
        self._tmp.cleanup()

    def commit(self, message):
        git(self.repo, "add", "-A")
        git(self.repo, "commit", "-q", "-m", message)
        return self.head()

    def head(self):
        return git(self.repo, "rev-parse", "HEAD").strip()

    def judge(self, results=AS_EXPECTED_RESULTS, spike=PAPER, expected_folder=None, stamp=HEAD_STAMP):
        results_path = self.tmp / "spike-results.tsv"
        results_path.write_text(results, encoding="utf-8")
        expected = (expected_folder or self.repo / spike) / "expected-results.tsv"
        stamp = self.head() if stamp is HEAD_STAMP else stamp
        given = [] if stamp is None else [f"--stamp={stamp}"]
        return subprocess.run([sys.executable, str(HERE / "check_results.py"), str(results_path), str(expected),
                               *given], capture_output=True, text=True)

    def record_lines(self):
        path = self.repo / ".git" / "hallonia" / "run-record.jsonl"
        if not path.exists():
            return []
        return [json.loads(line) for line in path.read_text(encoding="utf-8").splitlines()]

    def rule(self, asked="HEAD"):
        return deploy_gate.decide(asked, lambda args: run_record.run_git(args, self.repo))


class JudgeWritesTheRecordTest(RealGitCase):
    def test_a_clean_as_expected_run_is_recorded_and_the_output_is_unchanged(self):
        done = self.judge()
        self.assertEqual((done.returncode, done.stdout, done.stderr), (0, AS_EXPECTED_STDOUT, ""))
        [line] = self.record_lines()
        self.assertEqual(line["commit"], self.head())
        self.assertEqual((line["clean"], line["spike"], line["verdict"]), (True, PAPER, "AS EXPECTED"))
        self.assertEqual(line["summary"], AS_EXPECTED_STDOUT.splitlines()[0])
        self.assertRegex(line["time"], r"^\d{4}-\d\d-\d\dT\d\d:\d\d:\d\dZ$")

    def test_the_record_holds_these_fields_and_nothing_else(self):
        self.judge()
        [line] = self.record_lines()
        self.assertEqual(sorted(line), sorted(["commit", "clean", "time", "spike", "summary", "verdict"]))
        text = json.dumps(line)
        self.assertNotIn(str(self.tmp), text)
        self.assertNotIn(self.tmp.as_posix(), text)

    def test_without_a_stamp_the_run_is_judged_as_before_and_nothing_is_recorded(self):
        for results, status in ((AS_EXPECTED_RESULTS, 0), (HEADER + "\nplain\tFAIL\tc\td\n", 1)):
            with self.subTest(status=status):
                done = self.judge(results, stamp=None)
                self.assertEqual((done.returncode, done.stderr), (status, ""))
                self.assertEqual(self.record_lines(), [])

    def test_a_dirty_stamp_is_recorded_as_not_clean(self):
        self.judge(stamp=self.head() + "-dirty")
        [line] = self.record_lines()
        self.assertEqual((line["commit"], line["clean"]), (self.head(), False))

    def test_the_stamps_commit_is_recorded_even_when_the_head_has_moved(self):
        built = self.head()
        (self.repo / "docs" / "a.md").write_text("two\n", encoding="utf-8")
        self.commit("after the build")
        self.judge(stamp=built)
        self.assertEqual(self.record_lines()[0]["commit"], built)

    def test_a_stamp_that_is_not_a_commit_is_not_recorded_and_one_line_says_so(self):
        for stamp in ("unknown", "abc1234", "abc1234-dirty", ""):
            with self.subTest(stamp=stamp):
                done = self.judge(stamp=stamp)
                self.assertEqual((done.returncode, done.stdout), (0, AS_EXPECTED_STDOUT))
                self.assertEqual(len(done.stderr.splitlines()), 1, done.stderr)
                self.assertIn("not recorded", done.stderr)
        self.assertEqual(self.record_lines(), [])

    def test_a_stamp_with_more_after_the_commit_or_in_upper_case_is_not_recorded(self):
        head = self.head()
        for stamp in (head + "x", head + "-dirty-x", head + "-dirtyx", head + " extra", head + "0", head.upper(),
                      head.upper() + "-dirty", head + "-DIRTY", "-dirty"):
            with self.subTest(stamp=stamp.replace(head, "<head>").replace(head.upper(), "<HEAD>")):
                done = self.judge(stamp=stamp)
                self.assertEqual((done.returncode, done.stdout), (0, AS_EXPECTED_STDOUT))
                self.assertEqual(len(done.stderr.splitlines()), 1, done.stderr)
                self.assertIn("not recorded", done.stderr)
        self.assertEqual(self.record_lines(), [])

    def run_judge_with(self, *arguments):
        results_path = self.tmp / "spike-results.tsv"
        results_path.write_text(AS_EXPECTED_RESULTS, encoding="utf-8")
        expected = self.repo / PAPER / "expected-results.tsv"
        given = [str(results_path) if a == "<results>" else str(expected) if a == "<expected>" else a
                 for a in arguments]
        return subprocess.run([sys.executable, str(HERE / "check_results.py"), *given], capture_output=True,
                              text=True)

    def test_a_stamp_given_twice_is_not_recorded_and_one_line_says_so(self):
        head = self.head()
        for second in (head, head + "-dirty"):
            with self.subTest(second=second.replace(head, "<head>")):
                done = self.run_judge_with("<results>", "<expected>", f"--stamp={head}", f"--stamp={second}")
                self.assertEqual((done.returncode, done.stdout), (0, AS_EXPECTED_STDOUT))
                self.assertEqual(len(done.stderr.splitlines()), 1, done.stderr)
                self.assertIn("not recorded", done.stderr)
                self.assertIn("more than once", done.stderr)
        self.assertEqual(self.record_lines(), [])

    def test_a_stamp_before_the_two_files_is_read_the_same(self):
        done = self.run_judge_with(f"--stamp={self.head()}-dirty", "<results>", "<expected>")
        self.assertEqual((done.returncode, done.stdout, done.stderr), (0, AS_EXPECTED_STDOUT, ""))
        [line] = self.record_lines()
        self.assertEqual((line["commit"], line["clean"]), (self.head(), False))

    def test_a_run_that_was_not_as_expected_is_recorded_as_failed(self):
        done = self.judge(HEADER + "\nplain\tFAIL\tc\td\ngap\tFAIL\tc\td\nother\tPASS\tc\td\n")
        self.assertEqual(done.returncode, 1)
        self.assertEqual(self.record_lines()[0]["verdict"], "FAILED")

    def test_a_run_of_fewer_checks_than_the_expected_file_lists_is_recorded_as_failed(self):
        done = self.judge(HEADER + "\nplain\tPASS\tc\td\ngap\tFAIL\tc\td\n")
        self.assertEqual(done.returncode, 1)
        self.assertEqual(self.record_lines()[0]["verdict"], "FAILED")

    def test_a_neoforge_run_is_recorded_under_its_own_spike(self):
        self.judge(spike=NEOFORGE)
        self.assertEqual(self.record_lines()[0]["spike"], NEOFORGE)

    def test_when_the_record_cannot_be_written_the_verdict_stands_and_one_line_says_so(self):
        (self.repo / ".git" / "hallonia").write_text("a file where the folder would go\n", encoding="utf-8")
        done = self.judge()
        self.assertEqual((done.returncode, done.stdout), (0, AS_EXPECTED_STDOUT))
        self.assertEqual(len(done.stderr.splitlines()), 1, done.stderr)
        self.assertIn("not recorded", done.stderr)

    def test_with_no_git_folder_the_verdict_stands_and_one_line_says_so(self):
        outside = self.tmp / "outside"
        outside.mkdir()
        (outside / "expected-results.tsv").write_text(EXPECTED, encoding="utf-8")
        for results, status in ((AS_EXPECTED_RESULTS, 0), (HEADER + "\nplain\tFAIL\tc\td\n", 1)):
            with self.subTest(status=status):
                done = self.judge(results, expected_folder=outside)
                self.assertEqual(done.returncode, status)
                self.assertEqual(len(done.stderr.splitlines()), 1, done.stderr)
                self.assertIn("not recorded", done.stderr)

    def test_the_usage_text_is_its_own_constant(self):
        done = subprocess.run([sys.executable, str(HERE / "check_results.py")], capture_output=True, text=True)
        self.assertEqual((done.returncode, done.stdout, done.stderr), (1, "", check_results.USAGE + "\n"))
        self.assertTrue(check_results.USAGE.startswith("Says whether a headless run of a spike came out as expected."))


class RuleWithRealGitTest(RealGitCase):
    def test_a_judged_run_lets_its_own_commit_deploy(self):
        self.judge()
        answer = self.rule()
        self.assertTrue(answer.deploy, answer.line)
        self.assertIn("on this commit", answer.line)

    def test_a_documents_only_commit_after_the_run_deploys(self):
        tested = self.head()
        self.judge()
        (self.repo / "docs" / "a.md").write_text("two\n", encoding="utf-8")
        head = self.commit("documents")
        self.assertEqual(self.rule().line, ROW_4.format(c=head, r=tested, n=1))

    def test_a_merge_whose_tree_is_the_tested_tree_deploys(self):
        git(self.repo, "checkout", "-q", "-b", "feature")
        (self.repo / PAPER / "B.java").write_text("class B {}\n", encoding="utf-8")
        tested = self.commit("code")
        self.judge()
        git(self.repo, "checkout", "-q", "-")
        git(self.repo, "merge", "-q", "--no-ff", "-m", "merge", "feature")
        self.assertEqual(self.rule().line, ROW_4.format(c=self.head(), r=tested, n=0))

    def test_a_code_file_renamed_into_docs_is_not_a_document(self):
        self.judge()
        git(self.repo, "mv", f"{PAPER}/A.java", "docs/A.java")
        head = self.commit("rename")
        self.assertEqual(self.rule().line, ROW_6.format(c=head))

    def test_an_issue_form_after_the_run_deploys(self):
        tested = self.head()
        self.judge()
        self.issue_forms().joinpath("bug.yml").write_text("name: Bug\n", encoding="utf-8")
        head = self.commit("an issue form")
        self.assertEqual(self.rule().line, ROW_4_FORMS.format(c=head, r=tested, n=1))

    def test_a_code_file_renamed_into_the_issue_forms_is_not_one(self):
        self.judge()
        self.issue_forms()
        git(self.repo, "mv", f"{PAPER}/A.java", ".github/ISSUE_TEMPLATE/A.java")
        head = self.commit("rename")
        self.assertEqual(self.rule().line, ROW_6.format(c=head))

    def issue_forms(self):
        folder = self.repo / ".github" / "ISSUE_TEMPLATE"
        folder.mkdir(parents=True)
        return folder

    def test_a_code_change_after_the_run_refuses(self):
        self.judge()
        (self.repo / PAPER / "A.java").write_text("class A { int x; }\n", encoding="utf-8")
        head = self.commit("code")
        self.assertEqual(self.rule().line, ROW_6.format(c=head))

    def test_a_record_of_a_commit_that_no_longer_exists_is_skipped_and_counted(self):
        tested = self.head()
        self.judge()
        self.judge(stamp="ab" * 20)
        (self.repo / "docs" / "a.md").write_text("two\n", encoding="utf-8")
        head = self.commit("documents")
        answer = self.rule()
        self.assertEqual((answer.line, answer.skipped), (ROW_4.format(c=head, r=tested, n=1), 1))

    def test_the_declaration_is_found_when_the_rule_is_asked_from_the_spike_folder(self):
        """The redeploy script asks the rule from the Paper spike's folder; the declaration is at the root."""
        tested = self.head()
        (self.repo / deploy_gate.DECLARATION).write_text(declaration(commit=tested), encoding="utf-8")
        (self.repo / "docs" / "a.md").write_text("two\n", encoding="utf-8")
        head = self.commit("declared")
        answer = deploy_gate.decide("HEAD", lambda args: run_record.run_git(args, self.repo / PAPER))
        self.assertEqual(answer.line, ROW_5.format(c=head, r=tested, n=2))

    def test_a_record_naming_a_tree_and_not_a_commit_is_skipped_and_counted(self):
        tree = git(self.repo, "rev-parse", "HEAD^{tree}").strip()
        self.judge(stamp=tree)
        answer = self.rule()
        self.assertEqual((answer.line, answer.skipped), (ROW_6.format(c=self.head()), 1))

    def test_a_file_named_like_a_commit_does_not_confuse_the_diff(self):
        tested = self.head()
        self.judge()
        (self.repo / tested).write_text("a file named as the tested commit\n", encoding="utf-8")
        (self.repo / "docs" / "a.md").write_text("two\n", encoding="utf-8")
        head = self.commit("a file named like a commit")
        self.assertEqual(self.rule().line, ROW_6.format(c=head))

    def test_a_neoforge_run_on_the_commit_refuses(self):
        self.judge(spike=NEOFORGE)
        self.assertEqual(self.rule().line, ROW_6.format(c=self.head()))

    def test_uncommitted_changes_refuse_with_the_worktree_named(self):
        self.judge()
        (self.repo / "new.txt").write_text("x\n", encoding="utf-8")
        top = git(self.repo, "rev-parse", "--show-toplevel").strip()
        self.assertEqual(self.rule().line, f"refused: uncommitted changes in {top}; commit or discard them")

    def test_a_name_that_is_not_a_commit_refuses(self):
        self.assertEqual(self.rule("--no-such-thing").line, ROW_2.format(asked="--no-such-thing"))

    def test_the_command_line_answers_for_a_folder_in_the_worktree(self):
        self.judge()
        head = self.head()
        for folder, status, starts in ((self.repo / PAPER, 0, f"deploying {head}: checks AS EXPECTED on this commit"),
                                       (self.tmp, 1, "refused: cannot read commit HEAD")):
            with self.subTest(status=status):
                done = subprocess.run([sys.executable, str(HERE / "deploy_gate.py"), "HEAD", str(folder)],
                                      capture_output=True, text=True)
                self.assertEqual(done.returncode, status, done.stderr)
                self.assertEqual(len(done.stdout.splitlines()), 1, done.stdout)
                self.assertTrue(done.stdout.startswith(starts), done.stdout)


# ---- the redeploy script, with the rule and Gradle stubbed ----

REFUSAL = "refused: a stand-in refusal from the stubbed rule"
DEPLOY_C = f"deploying {C}: a stand-in answer"
DEPLOY_R = f"deploying {R}: a stand-in answer"
# The stub rule gives the next of its answers each time it is asked, and keeps count in a file beside it.
# Asked to verify-jar, it keeps the arguments in a file and answers from verify.json, a pass when there is none.
STUB_RULE = """import json, pathlib, sys
here = pathlib.Path(__file__).resolve().parent
if sys.argv[1] == "verify-jar":
    (here / "verify-args").write_text(json.dumps(sys.argv[2:]))
    # Each question is counted; verify.json is [line, status, first question it applies from] (1 when absent).
    asked_count = here / "verify-count"
    call = int(asked_count.read_text()) + 1 if asked_count.exists() else 1
    asked_count.write_text(str(call))
    verify = here / "verify.json"
    line, status, *from_call = json.loads(verify.read_text()) if verify.exists() else ("verified: a stand-in answer", 0)
    if call < (from_call[0] if from_call else 1):
        line, status = "verified: a stand-in answer", 0
    print(line)
    sys.exit(status)
answers = json.loads((here / "answers.json").read_text())
count = here / "asked"
n = int(count.read_text()) if count.exists() else 0
count.write_text(str(n + 1))
line, status = answers[min(n, len(answers) - 1)]
# A file rewrite-built makes the second answer come after a rewrite of the built jar (the window of TD-10).
rewrite = here / "body-paper" / "rewrite-built"
if n == 1 and rewrite.exists():
    pathlib.Path((here.parent / "marks" / "built-jar").read_text().strip()).write_bytes(rewrite.read_bytes())
# A file edit-after-check makes the first answer come before an edit of the working folder (window 1 of TD-10):
# the jar the build would leave there changes to the bytes in the file, after the check and before the build.
edit = here / "body-paper" / "edit-after-check"
if n == 0 and edit.exists():
    (here / "body-paper" / "new.jar").write_bytes(edit.read_bytes())
print(line)
sys.exit(status)
"""
# The stub gradlew adds one line per run: its arguments, separated by tabs.
# The marks go to a folder outside the build's worktree, which is removed when the script ends.
STUB_GRADLEW = """#!/usr/bin/env bash
printf '%s\\t' "$@" >> "MARKS/gradle-was-run"
echo >> "MARKS/gradle-was-run"
# The jar task leaves the built jar, as the file new.jar says (built-jar bytes by default). installPlugin, which the
# script must not run (TD-10), would install other bytes: a jar rebuilt after the rule was asked.
if [ "$1" = jar ]; then
  mkdir -p "$(dirname "$0")/build/libs"
  echo "$(cd "$(dirname "$0")" && { pwd -W 2>/dev/null || pwd; })/build/libs/hallonia.jar" > "MARKS/built-jar"
  if [ -f "$(dirname "$0")/new.jar" ]; then cat "$(dirname "$0")/new.jar" > "$(dirname "$0")/build/libs/hallonia.jar"
  else printf 'built jar\\n' > "$(dirname "$0")/build/libs/hallonia.jar"; fi
fi
if [ "$1" = installPlugin ]; then
  printf 'rebuilt jar\\n' > "${2#-PserverDir=}/plugins/hallonia.jar"
fi
"""
# A git for the one job the script gives it (TD-10, window 1): a detached worktree of the checked commit, in a folder
# of the script's choosing. The stand-in makes it from SNAPSHOT, the folder as it was when the script started, which is
# what the commit holds; edits made to the working folder afterwards are not in it. The file git-mode says
# "no-worktree" when the worktree cannot be made. Every call is logged.
STAND_IN_GIT = """#!/usr/bin/env bash
[ "$1" = -C ] && shift 2
echo "$*" >> "GIT_LOG"
case "$1 $2" in
  "rev-parse --show-prefix") echo "spikes/body-paper/" ;;
  "worktree add")
    (cd "$(dirname "$4")" && { pwd -W 2>/dev/null || pwd; }) >> "GIT_FOLDERS"
    if [ -f "GIT_MODE" ] && [ "$(cat "GIT_MODE")" = no-worktree ]; then echo "fatal: stand-in" >&2; exit 128; fi
    mkdir -p "$4/spikes/body-paper" && "REAL_CP" -r "SNAPSHOT/." "$4/spikes/body-paper" ;;
  "worktree remove") "REAL_RM" -rf "$4" ;;
  "worktree prune") ;;
  *) echo "the stand-in git was asked: $*" >&2; exit 1 ;;
esac
"""
NO_PYTHON = "#!/usr/bin/env bash\nexit 9\n"
# A cp that, for the copy of the built jar into the plugins folder, fails (before copying: "fail"), copies and then
# fails ("copy-fail"), or is interrupted halfway ("partial": half the bytes, then TERM to the script), as the file
# cp-mode says; every other copy is the real one.
FAILING_INSTALL_CP = """#!/usr/bin/env bash
echo "$*" >> "CP_LOG"
case "$1:$2" in
  */libs/hallonia.jar:*hallonia.jar*)
    mode=$(cat "CP_MODE")
    if [ "$mode" = fail ]; then exit 1; fi
    if [ "$mode" = corrupt ]; then printf 'corrupt' > "$2"; exit 0; fi
    if [ "$mode" = partial ]; then
      head -c 4 "$1" > "$2"
      kill -TERM $PPID
      sleep 5
      exit 1
    fi
    if [ "$mode" = copy-fail ]; then "REAL_CP" "$@"; exit 1; fi ;;
esac
exec "REAL_CP" "$@"
"""
# An mv that logs, and as the file cp-mode says: "mv-fail" fails the rename of the staged file onto the installed jar
# before touching either; "restore-fail" fails the rename of the kept jar back; "term-after" renames the staged file in
# and then sends TERM to the script (the gap right after the rename).
STAND_IN_MV = """#!/usr/bin/env bash
echo "$*" >> "MV_LOG"
mode=$(cat "CP_MODE")
case "$mode:$3" in
  mv-fail:*/hallonia.jar) exit 1 ;;
  mv-reports-fail:*/hallonia.jar)
    case "$2" in *.new.*) "REAL_MV" "$@"; exit 1 ;; esac ;;
  restore-fail:*/hallonia.jar) case "$2" in *.old.*) exit 1 ;; esac ;;
  restore-reports-fail:*/hallonia.jar)
    case "$2" in *.old.*) "REAL_MV" "$@"; exit 1 ;; esac ;;
  restore-loses:*/hallonia.jar)
    case "$2" in *.old.*) "REAL_MV" "$2" "$2.elsewhere"; exit 1 ;; esac ;;
  term-before:*/hallonia.jar) kill -TERM $PPID; sleep 5; exit 1 ;;
  term-after:*/hallonia.jar)
    case "$2" in *.new.*) "REAL_MV" "$@"; kill -TERM $PPID; sleep 5; exit 0 ;; esac ;;
esac
exec "REAL_MV" "$@"
"""
# An rm that cannot remove the installed jar when the mode is "rm-fail".
STAND_IN_RM = """#!/usr/bin/env bash
mode=$(cat "CP_MODE")
case "$mode:$1:$2" in
  rm-fail:*:*/hallonia.jar) exit 1 ;;
  rm-tree-fail:-rf:*) exit 1 ;;
esac
exec "REAL_RM" "$@"
"""
# A chmod that logs what it was asked.
STAND_IN_CHMOD = """#!/usr/bin/env bash
echo "$*" >> "CHMOD_LOG"
exec "REAL_CHMOD" "$@"
"""
FAILING_RESTORE_CP = """#!/usr/bin/env bash
case "$2" in
  *hallonia.jar) case "$1" in */libs/*) ;; *) exit 1 ;; esac ;;
esac
exec "REAL_CP" "$@"
"""

# The matrix of the install step: the installer fails before copying, copies then fails, or the check refuses, each
# with and without a jar installed before; and the install that succeeds.
INSTALL_MATRIX = {
    "copy fails before copying, prior jar": "test_a_copy_that_fails_before_copying_leaves_the_prior_jar",
    "copy fails before copying, no prior jar":
        "test_a_copy_that_fails_before_copying_with_no_prior_jar_leaves_none",
    "copy fails after copying, prior jar": "test_a_copy_that_fails_after_copying_restores_the_prior_jar",
    "copy fails after copying, no prior jar":
        "test_a_copy_that_fails_after_copying_with_no_prior_jar_leaves_none",
    "copy checked and refused, prior jar": "test_a_refused_check_of_the_copy_leaves_the_prior_jar_untouched",
    "copy checked and refused, no prior jar": "test_a_refused_check_of_the_copy_with_no_prior_jar_leaves_none",
    "installed jar refused, prior jar": "test_a_refused_check_of_the_installed_jar_restores_the_prior_jar",
    "installed jar refused, no prior jar": "test_a_refused_check_of_the_installed_jar_with_no_prior_jar_leaves_none",
    "built jar rewritten after the build": "test_a_built_jar_rewritten_after_it_was_tested_is_not_installed",
    "interrupted in the middle of the copy": "test_an_interruption_in_the_middle_of_the_copy_leaves_the_prior_jar_whole",
    "success": "test_a_good_install_replaces_the_prior_jar",
}



class RedeployWithRealGitTest(unittest.TestCase):
    """The script in a real temporary repository: a real detached worktree is made and removed, a stub gradlew builds."""

    def setUp(self):
        if shutil.which("bash") is None or shutil.which("git") is None:
            self.skipTest("no bash or git on this machine")
        without_inherited_git_variables(self)
        self._tmp = tempfile.TemporaryDirectory()
        self.tmp = Path(self._tmp.name)
        self.repo = self.tmp / "repo"
        self.spike = self.repo / "spikes" / "body-paper"
        self.spike.mkdir(parents=True)
        for name in ("redeploy.sh", "earlier_jars.py"):
            shutil.copy(HERE / "body-paper" / name, self.spike)
        (self.tmp / "marks").mkdir()
        gradlew = STUB_GRADLEW.replace("MARKS", (self.tmp / "marks").as_posix())
        (self.spike / "gradlew").write_text(gradlew, encoding="utf-8", newline="\n")
        (self.spike / "new.jar").write_bytes(b"committed jar\n")
        (self.repo / "spikes" / "deploy_gate.py").write_text(STUB_RULE, encoding="utf-8")
        self.git("init", "-q")
        self.git("add", "-A")
        self.git("update-index", "--chmod=+x", "spikes/body-paper/gradlew")
        self.git("commit", "-q", "-m", "files")
        self.commit = self.git("rev-parse", "HEAD").strip()
        self.server = self.tmp / "server"
        (self.server / "plugins").mkdir(parents=True)

    def tearDown(self):
        self._tmp.cleanup()

    def git(self, *args):
        done = subprocess.run(["git", "-c", "user.name=t", "-c", "user.email=t@example.invalid", "-C", str(self.repo),
                               *args], capture_output=True, text=True, check=True)
        return done.stdout

    def worktree_folders(self):
        return [line.split(" ", 1)[1] for line in self.git("worktree", "list", "--porcelain").splitlines()
                if line.startswith("worktree ")]

    def test_a_real_worktree_is_made_and_removed_and_another_sessions_entry_is_left_alone(self):
        other = self.tmp / "other"
        self.git("worktree", "add", "--detach", str(other), self.commit)
        shutil.rmtree(other)  # another session's entry whose folder is missing: a prune would drop it
        before = self.worktree_folders()
        line = f"deploying {self.commit}: a stand-in answer"
        (self.repo / "spikes" / "answers.json").write_text(json.dumps([[line, 0], [line, 0]]), encoding="utf-8")
        done = subprocess.run([shutil.which("bash"), str(self.spike / "redeploy.sh"), str(self.server)],
                              capture_output=True, text=True, timeout=60)
        self.assertEqual(done.returncode, 0, done.stdout + done.stderr)
        # Git may change the line ending of a checked-out text file; the committed bytes are the ones built.
        self.assertEqual((self.server / "plugins" / "hallonia.jar").read_bytes().strip(), b"committed jar")
        self.assertEqual(self.worktree_folders(), before)
        self.assertEqual(len(before), 2, before)


class InheritedGitVariablesTest(unittest.TestCase):
    """Run from a commit hook, git's own variables point at the hook's repository: the cases must not follow them."""

    def test_the_cases_with_a_real_git_leave_the_repository_the_variables_name_untouched(self):
        if shutil.which("git") is None:
            self.skipTest("no git on this machine")
        with tempfile.TemporaryDirectory() as tmp:
            decoy = Path(tmp) / "decoy"
            clean = {k: v for k, v in os.environ.items() if not k.startswith("GIT_")}
            subprocess.run(["git", "init", "-q", str(decoy)], check=True, env=clean)
            hooked = dict(clean, GIT_DIR=str(decoy / ".git"), GIT_INDEX_FILE=str(decoy / ".git" / "index"))
            ran = subprocess.run([sys.executable, "-m", "unittest", "test_deploy_gate.RedeployWithRealGitTest",
                                  "test_deploy_gate.JudgeWritesTheRecordTest"], cwd=HERE, env=hooked,
                                 capture_output=True, text=True, timeout=300)
            self.assertIn("OK", ran.stderr, ran.stderr)
            after = subprocess.run(["git", "-C", str(decoy), "log", "--oneline"], env=clean, capture_output=True,
                                   text=True)
            self.assertEqual((after.stdout, after.returncode == 0 or "does not have any commits" in after.stderr),
                             ("", True), after.stderr)
            staged = subprocess.run(["git", "-C", str(decoy), "status", "--porcelain"], env=clean,
                                    capture_output=True, text=True)
            self.assertEqual(staged.stdout, "")


class RedeployScriptTest(unittest.TestCase):
    """The script copied into a folder of its own, beside a stub rule and a stub gradlew that leaves a mark if run."""

    def setUp(self):
        if shutil.which("bash") is None:
            self.skipTest("no bash on this machine")
        self._tmp = tempfile.TemporaryDirectory()
        self.tmp = Path(self._tmp.name)
        self.spike = self.tmp / "spikes" / "body-paper"
        self.spike.mkdir(parents=True)
        shutil.copy(HERE / "body-paper" / "redeploy.sh", self.spike)
        shutil.copy(HERE / "body-paper" / "earlier_jars.py", self.spike)
        self.write_stub_gradlew()
        (self.spike.parent / "deploy_gate.py").write_text(STUB_RULE, encoding="utf-8")
        self.server = self.make_server("server")
        (self.tmp / "marks").mkdir()
        self.git_stand_in = self.tmp / "git-stand-in"
        self.git_stand_in.mkdir()

    def write_stub_gradlew(self, extra=""):
        text = (STUB_GRADLEW + extra).replace("MARKS", (self.tmp / "marks").as_posix())
        self.write_executable(self.spike / "gradlew", text)

    def put_git_stand_in_first(self, env):
        """The environment with the stand-in git first on the path; the folder as it is now is what the commit holds."""
        snapshot = self.tmp / "commit"
        shutil.rmtree(snapshot, ignore_errors=True)
        shutil.copytree(self.spike, snapshot, ignore=shutil.ignore_patterns("build"))
        fill = lambda text: (text.replace("REAL_CP", shutil.which("cp")).replace("REAL_RM", shutil.which("rm"))
                             .replace("GIT_LOG", (self.tmp / "git-log").as_posix())
                             .replace("GIT_FOLDERS", (self.tmp / "git-folders").as_posix())
                             .replace("GIT_MODE", (self.tmp / "git-mode").as_posix())
                             .replace("SNAPSHOT", (snapshot).as_posix()))
        self.write_executable(self.git_stand_in / "git", fill(STAND_IN_GIT))
        env = dict(os.environ if env is None else env)
        env["PATH"] = str(self.git_stand_in) + os.pathsep + env.get("PATH", "")
        return env

    def tearDown(self):
        self._tmp.cleanup()

    @staticmethod
    def write_executable(path, text):
        path.write_text(text, encoding="utf-8", newline="\n")
        os.chmod(path, 0o755)

    def make_server(self, name):
        server = self.tmp / name
        (server / "plugins").mkdir(parents=True)
        (server / "plugins" / "old.jar").write_text("old\n", encoding="utf-8")
        return server

    def run_script(self, *answers, args=None, env=None):
        env = self.put_git_stand_in_first(env if env is not None else getattr(self, "env", None))
        (self.spike.parent / "answers.json").write_text(json.dumps(answers), encoding="utf-8")
        args = [str(self.server)] if args is None else args
        return subprocess.run([shutil.which("bash"), str(self.spike / "redeploy.sh"), *args],
                              capture_output=True, text=True, timeout=60, env=env)

    def gradle_runs(self):
        marks = self.tmp / "marks" / "gradle-was-run"
        if not marks.exists():
            return []
        return [line.rstrip("\t").split("\t") for line in marks.read_text(encoding="utf-8").splitlines()]

    def times_asked(self):
        count = self.spike.parent / "asked"
        return int(count.read_text()) if count.exists() else 0

    def assert_server_unchanged(self, server=None):
        server = server or self.server
        self.assertEqual(sorted(p.name for p in server.rglob("*")), ["old.jar", "plugins"])

    def test_a_refusal_builds_nothing_exits_non_zero_and_prints_the_line_once(self):
        done = self.run_script((REFUSAL, 1))
        self.assertNotEqual(done.returncode, 0)
        self.assertEqual((done.stdout + done.stderr).count(REFUSAL), 1, done.stdout + done.stderr)
        self.assertEqual((self.gradle_runs(), self.times_asked()), ([], 1))
        self.assert_server_unchanged()

    def test_a_deploy_line_with_a_failing_status_is_a_refusal(self):
        done = self.run_script((DEPLOY_C, 1))
        self.assertNotEqual(done.returncode, 0)
        self.assertEqual(self.gradle_runs(), [])

    def test_a_success_status_without_a_deploy_line_is_a_refusal(self):
        done = self.run_script(("anything else", 0))
        self.assertNotEqual(done.returncode, 0)
        self.assertEqual(self.gradle_runs(), [])

    def test_two_deploy_answers_for_the_same_commit_build_then_install(self):
        done = self.run_script((DEPLOY_C, 0), (DEPLOY_C, 0))
        self.assertEqual(done.returncode, 0, done.stdout + done.stderr)
        self.assertEqual(done.stdout.count(DEPLOY_C), 2)
        self.assertEqual(self.times_asked(), 2)
        runs = self.gradle_runs()
        self.assertEqual([run[0] for run in runs], ["jar"])
        self.assertEqual((self.server / "plugins" / "hallonia.jar").read_bytes(), b"built jar\n")

    def temporary_folders_for_worktrees(self):
        """The temporary folders the script asked git to make a detached worktree in."""
        return [Path(folder.rstrip("\r")) for folder in self.logged("git-folders")]

    def test_a_file_edited_in_the_working_folder_after_the_check_is_not_in_the_installed_jar(self):
        """TD-10, window 1: the rule said deploy; the working folder changes; the build must still be the commit's."""
        (self.spike / "new.jar").write_bytes(b"committed jar\n")
        (self.spike / "edit-after-check").write_bytes(b"edited jar\n")
        done = self.run_script((DEPLOY_C, 0), (DEPLOY_C, 0))
        self.assertEqual(done.returncode, 0, done.stdout + done.stderr)
        self.assertEqual(self.installed_jar(), b"committed jar\n")

    def test_the_build_is_made_once_in_a_detached_worktree_at_the_checked_commit(self):
        done = self.run_script((DEPLOY_C, 0), (DEPLOY_C, 0))
        self.assertEqual(done.returncode, 0, done.stdout + done.stderr)
        added = [line.split() for line in self.logged("git-log") if line.startswith("worktree add")]
        self.assertEqual([(words[:3], words[-1]) for words in added], [(["worktree", "add", "--detach"], C)])
        self.assertEqual([run[0] for run in self.gradle_runs()], ["jar"])

    def test_the_worktree_is_removed_after_an_install(self):
        done = self.run_script((DEPLOY_C, 0), (DEPLOY_C, 0))
        self.assertEqual(done.returncode, 0, done.stdout + done.stderr)
        self.assert_the_worktrees_are_gone()

    def assert_the_worktrees_are_gone(self):
        folders = self.temporary_folders_for_worktrees()
        self.assertEqual(len(folders), 1, folders)
        self.assertFalse(folders[0].exists(), folders[0])
        self.assertTrue(any("worktree remove" in line for line in self.logged("git-log")))

    def test_the_worktree_is_removed_when_the_build_fails(self):
        self.write_stub_gradlew('if [ "$1" = jar ]; then exit 1; fi\n')
        done = self.run_script((DEPLOY_C, 0), (DEPLOY_C, 0))
        self.assertNotEqual(done.returncode, 0)
        self.assert_the_worktrees_are_gone()

    def test_the_worktree_is_removed_when_the_second_answer_refuses(self):
        done = self.run_script((DEPLOY_C, 0), (REFUSAL, 1))
        self.assertNotEqual(done.returncode, 0)
        self.assert_the_worktrees_are_gone()

    def test_a_worktree_that_cannot_be_made_is_said_so_and_nothing_is_built_or_installed(self):
        (self.tmp / "git-mode").write_text("no-worktree", encoding="utf-8")
        done = self.run_script((DEPLOY_C, 0), (DEPLOY_C, 0))
        self.assertNotEqual(done.returncode, 0)
        self.assertIn(f"refused: a clean copy of commit {C} could not be made", done.stdout + done.stderr)
        self.assertEqual((self.gradle_runs(), self.times_asked()), ([], 1))
        self.assert_server_unchanged()
        folders = self.temporary_folders_for_worktrees()
        self.assertEqual(len(folders), 1, folders)
        self.assertFalse(folders[0].exists(), folders[0])

    def test_a_clean_up_that_fails_does_not_change_the_exit_status_of_a_good_install(self):
        self.setup_install("rm-tree-fail", b"prior good jar\n")
        done = self.run_script((DEPLOY_C, 0), (DEPLOY_C, 0))
        self.assertEqual(done.returncode, 0, done.stdout + done.stderr)
        self.assertEqual(self.installed_jar(), b"new jar\n")
        self.assertIn("could not be removed; left at", done.stderr)

    def test_a_clean_up_that_fails_does_not_change_the_exit_status_of_a_refusal(self):
        self.setup_install("rm-tree-fail", b"prior good jar\n")
        done = self.run_script((DEPLOY_C, 0), (REFUSAL, 1))
        self.assertEqual(done.returncode, 1, done.stdout + done.stderr)
        self.assertIn("could not be removed; left at", done.stderr)
        self.assertEqual(self.installed_jar(), b"prior good jar\n")

    def test_the_installed_jar_is_the_built_one_never_one_gradle_installs_afterwards(self):
        """TD-10, window 2: installPlugin would write a rebuilt jar (the stub does); the script must not ask it."""
        done = self.run_script((DEPLOY_C, 0), (DEPLOY_C, 0))
        self.assertEqual(done.returncode, 0, done.stdout + done.stderr)
        self.assertNotIn("installPlugin", [run[0] for run in self.gradle_runs()])
        self.assertEqual(self.installed_jar(), b"built jar\n")

    def test_a_refusal_after_the_build_installs_nothing(self):
        done = self.run_script((DEPLOY_C, 0), (REFUSAL, 1))
        self.assertNotEqual(done.returncode, 0)
        self.assertEqual(done.stdout.count(REFUSAL), 1)
        self.assertEqual([run[0] for run in self.gradle_runs()], ["jar"])
        self.assert_server_unchanged()

    def test_a_second_answer_for_another_commit_installs_nothing(self):
        done = self.run_script((DEPLOY_C, 0), (DEPLOY_R, 0))
        self.assertNotEqual(done.returncode, 0)
        self.assertIn("refused", done.stdout + done.stderr)
        self.assertEqual([run[0] for run in self.gradle_runs()], ["jar"])

    def test_a_jar_that_fails_to_build_installs_nothing(self):
        self.write_stub_gradlew('if [ "$1" = jar ]; then exit 1; fi\n')
        done = self.run_script((DEPLOY_C, 0), (DEPLOY_C, 0))
        self.assertNotEqual(done.returncode, 0)
        self.assertEqual(([run[0] for run in self.gradle_runs()], self.times_asked()), (["jar"], 1))
        self.assertNotIn("installed into", done.stdout + done.stderr)
        self.assert_server_unchanged()

    def test_a_server_folder_with_a_space_in_its_path_is_passed_whole(self):
        spaced = self.make_server("test server")
        done = self.run_script((DEPLOY_C, 0), (DEPLOY_C, 0), args=[str(spaced)])
        self.assertEqual(done.returncode, 0, done.stdout + done.stderr)
        self.assertEqual((spaced / "plugins" / "hallonia.jar").read_bytes(), b"built jar\n")

    def test_a_missing_folder_is_refused_before_the_rule_is_asked(self):
        shutil.rmtree(self.server)
        done = self.run_script((DEPLOY_C, 0))
        self.assertNotEqual(done.returncode, 0)
        self.assertEqual((self.gradle_runs(), self.times_asked()), ([], 0))

    def test_the_wrong_count_of_arguments_is_the_usage_line(self):
        for args in ([], [str(self.server), "extra"], [""]):
            with self.subTest(count=len(args)):
                done = self.run_script((DEPLOY_C, 0), args=args)
                self.assertEqual(done.returncode, 2)
                self.assertIn("usage: bash redeploy.sh", done.stderr)
                self.assertEqual((self.gradle_runs(), self.times_asked()), ([], 0))

    def test_no_python_that_runs_is_a_refusal(self):
        stand_ins = self.tmp / "no-python"
        stand_ins.mkdir()
        for name in ("python3", "python"):
            self.write_executable(stand_ins / name, NO_PYTHON)
        env = dict(os.environ, PATH=str(stand_ins) + os.pathsep + os.environ.get("PATH", ""))
        done = self.run_script((DEPLOY_C, 0), env=env)
        self.assertNotEqual(done.returncode, 0)
        self.assertIn("refused: no Python", done.stderr)
        self.assertEqual((self.gradle_runs(), self.times_asked()), ([], 0))
        self.assert_server_unchanged()

    def asked_to_verify(self):
        args = self.spike.parent / "verify-args"
        return json.loads(args.read_text()) if args.exists() else None

    def test_the_install_is_verified_against_the_built_jar_and_the_first_commit(self):
        done = self.run_script((DEPLOY_C, 0), (DEPLOY_C, 0))
        self.assertEqual(done.returncode, 0, done.stdout + done.stderr)
        installed, built, commit = self.asked_to_verify()
        self.assertEqual(commit, C)
        self.assertEqual(built, "sha256:" + hashlib.sha256(b"built jar\n").hexdigest())
        self.assertTrue(installed.replace("\\", "/").endswith("server/plugins/hallonia.jar"), installed)
        self.assertLess(done.stdout.index("verified:"), done.stdout.index("installed into"))

    JAR = "hallonia.jar"

    def installed_jar(self):
        path = self.server / "plugins" / self.JAR
        return path.read_bytes() if path.exists() else None

    def setup_install(self, mode, prior, refuse_check=False, refuse_from=1):
        """The installer's mode, the jar it would install, the jar installed before (None for none), the check."""
        (self.spike / "new.jar").write_bytes(b"new jar\n")
        if mode != "copy":
            stand_ins = self.tmp / "install-cp"
            stand_ins.mkdir()
            mode_file = (self.tmp / "cp-mode")
            mode_file.write_text(mode, encoding="utf-8")
            fill = lambda text: (text.replace("REAL_CP", shutil.which("cp")).replace("REAL_MV", shutil.which("mv"))
                                 .replace("REAL_RM", shutil.which("rm")).replace("CP_MODE", mode_file.as_posix())
                                 .replace("CP_LOG", (self.tmp / "cp-log").as_posix())
                                 .replace("MV_LOG", (self.tmp / "mv-log").as_posix())
                                 .replace("CHMOD_LOG", (self.tmp / "chmod-log").as_posix())
                                 .replace("REAL_CHMOD", shutil.which("chmod")))
            self.write_executable(stand_ins / "cp", fill(FAILING_INSTALL_CP))
            self.write_executable(stand_ins / "mv", fill(STAND_IN_MV))
            self.write_executable(stand_ins / "rm", fill(STAND_IN_RM))
            self.write_executable(stand_ins / "chmod", fill(STAND_IN_CHMOD))
            self.env = dict(os.environ, PATH=str(stand_ins) + os.pathsep + os.environ.get("PATH", ""))
        if prior is not None:
            (self.server / "plugins" / self.JAR).write_bytes(prior)
        if refuse_check:
            (self.spike.parent / "verify.json").write_text(json.dumps(["refused: a stand-in reason", 1, refuse_from]),
                                                           encoding="utf-8")

    def assert_failed_and_restored(self, prior, reason=None):
        done = self.run_script((DEPLOY_C, 0), (DEPLOY_C, 0))
        self.assertNotEqual(done.returncode, 0, done.stdout + done.stderr)
        self.assertNotIn("installed into", done.stdout + done.stderr)
        self.assertEqual(self.installed_jar(), prior)
        self.assertEqual(sorted(p.name for p in (self.server / "plugins").iterdir()),
                         sorted(["old.jar"] + ([self.JAR] if prior is not None else [])))
        if reason:
            self.assertEqual(done.stdout.count(reason), 1)
        return done

    def test_a_copy_that_fails_after_copying_restores_the_prior_jar(self):
        self.setup_install("copy-fail", b"prior good jar\n")
        done = self.assert_failed_and_restored(b"prior good jar\n")
        self.assertIsNone(self.asked_to_verify())
        self.assertIn("nothing is deployed", done.stdout + done.stderr)

    def test_a_copy_that_fails_before_copying_with_no_prior_jar_leaves_none(self):
        self.setup_install("fail", None)
        self.assert_failed_and_restored(None)

    def logged(self, name):
        log = self.tmp / name
        return log.read_text(encoding="utf-8").splitlines() if log.exists() else []

    def test_a_failed_restore_keeps_a_whole_backup_and_names_where(self):
        """The install succeeds, the check of the installed jar refuses, and putting the old jar back fails."""
        self.setup_install("restore-fail", b"prior good jar\n", refuse_check=True, refuse_from=2)
        done = self.run_script((DEPLOY_C, 0), (DEPLOY_C, 0))
        self.assertNotEqual(done.returncode, 0)
        self.assertNotIn("installed into", done.stdout + done.stderr)
        # The new jar went in (so it is the restore that failed, not the install) and is said to be still there.
        self.assertEqual(self.installed_jar(), b"new jar\n")
        named = re.search(r"^restore failed: the jar installed before is kept whole at (.+?); it is not the one "
                          r"installed$", done.stderr, re.MULTILINE)
        self.assertIsNotNone(named, done.stderr)
        kept = subprocess.run([shutil.which("bash"), "-c", 'cat "$1"', "_", named.group(1).rstrip("\r")],
                              capture_output=True)
        self.assertEqual((kept.returncode, kept.stdout), (0, b"prior good jar\n"))

    def test_a_restore_that_reports_failure_after_it_took_effect_says_the_old_jar_is_back(self):
        self.setup_install("restore-reports-fail", b"prior good jar\n", refuse_check=True, refuse_from=2)
        done = self.assert_failed_and_restored(b"prior good jar\n")
        self.assertIn("reported failure", done.stderr)
        self.assertIn("was put back", done.stderr)
        self.assertNotIn("restore failed", done.stderr)

    def test_a_restore_that_leaves_neither_file_as_the_old_jar_says_so(self):
        """The kept copy is gone from its path and the new jar is still installed: nothing is claimed of either."""
        self.setup_install("restore-loses", b"prior good jar\n", refuse_check=True, refuse_from=2)
        done = self.run_script((DEPLOY_C, 0), (DEPLOY_C, 0))
        self.assertNotEqual(done.returncode, 0)
        self.assertEqual(self.installed_jar(), b"new jar\n")
        self.assertRegex(done.stderr, r"restore failed: neither .+ nor .+ could be shown to be the jar installed before")
        self.assertNotIn("kept whole", done.stderr)
        self.assertNotIn("was put back", done.stderr)

    def test_a_failed_rename_leaves_the_installed_jar_untouched_and_is_never_restored_over(self):
        self.setup_install("mv-fail", b"prior good jar\n")
        done = self.assert_failed_and_restored(b"prior good jar\n")
        self.assertIn("rename reported failure", done.stdout + done.stderr)
        # No copy was ever made onto the installed jar's own name.
        self.assertEqual([line for line in self.logged("cp-log") if line.endswith("/plugins/" + self.JAR)], [])

    def test_a_rename_that_reports_failure_after_it_took_effect_puts_the_old_jar_back(self):
        self.setup_install("mv-reports-fail", b"prior good jar\n")
        done = self.assert_failed_and_restored(b"prior good jar\n")
        self.assertIn("rename reported failure", done.stdout + done.stderr)
        self.assertIn("put back", done.stdout + done.stderr)
        self.assertNotIn("was not touched", done.stdout + done.stderr)

    def test_a_rename_that_reports_failure_after_it_took_effect_with_no_prior_jar_leaves_none(self):
        self.setup_install("mv-reports-fail", None)
        done = self.assert_failed_and_restored(None)
        self.assertIn("none is left", done.stdout + done.stderr)

    def mode_of_installed_jar(self):
        done = subprocess.run([shutil.which("bash"), "-c", 'stat -c %a "$1"', "_",
                               (self.server / "plugins" / self.JAR).as_posix()], capture_output=True, text=True)
        return done.stdout.strip()

    def set_prior_mode(self, mode):
        (self.server / "plugins" / self.JAR).chmod(mode)
        if self.mode_of_installed_jar() != format(mode, "o"):
            self.skipTest("this file system does not keep file modes")

    def test_a_good_install_keeps_the_prior_jars_readable_mode(self):
        self.setup_install("copy", b"prior good jar\n")
        self.set_prior_mode(0o640)
        done = self.run_script((DEPLOY_C, 0), (DEPLOY_C, 0))
        self.assertEqual(done.returncode, 0, done.stdout + done.stderr)
        self.assertEqual(self.mode_of_installed_jar(), "640")

    def test_a_good_install_with_no_prior_jar_is_readable_by_others(self):
        self.setup_install("copy", None)
        done = self.run_script((DEPLOY_C, 0), (DEPLOY_C, 0))
        self.assertEqual(done.returncode, 0, done.stdout + done.stderr)
        self.assertEqual(self.mode_of_installed_jar(), "644")

    def test_a_put_back_jar_keeps_its_readable_mode(self):
        self.setup_install("copy", b"prior good jar\n", refuse_check=True, refuse_from=2)
        self.set_prior_mode(0o640)
        self.assert_failed_and_restored(b"prior good jar\n")
        self.assertEqual(self.mode_of_installed_jar(), "640")

    # Where a file system keeps no modes (Windows), the same is shown by what the script asked for.
    def test_the_staged_and_kept_copies_are_given_the_prior_jars_mode_by_what_the_script_asks(self):
        self.setup_install("log-only", b"prior good jar\n")
        done = self.run_script((DEPLOY_C, 0), (DEPLOY_C, 0))
        self.assertEqual(done.returncode, 0, done.stdout + done.stderr)
        preserving = [line for line in self.logged("cp-log") if line.startswith("-p ") and "/plugins/" + self.JAR in line]
        self.assertEqual(len(preserving), 2, preserving)  # one to the kept copy, one to the staged file
        self.assertEqual(self.logged("chmod-log"), [])

    def test_a_staged_file_with_no_prior_jar_is_made_readable_by_others(self):
        self.setup_install("log-only", None)
        done = self.run_script((DEPLOY_C, 0), (DEPLOY_C, 0))
        self.assertEqual(done.returncode, 0, done.stdout + done.stderr)
        self.assertEqual([line.split(" ")[0] for line in self.logged("chmod-log")], ["644"])

    def test_the_readme_lists_the_scripts_steps_once(self):
        readme = (HERE / "body-paper" / "README.md").read_text(encoding="utf-8")
        step = next(line for line in readme.splitlines() if line.startswith("3. `bash redeploy.sh"))
        self.assertEqual((step.count("builds the jar"), step.count("asks the rule")), (1, 1))

    def test_a_signal_before_the_rename_happened_never_rewrites_the_untouched_jar(self):
        self.setup_install("term-before", b"prior good jar\n")
        self.assert_failed_and_restored(b"prior good jar\n")
        self.assertEqual([line for line in self.logged("mv-log") if ".old." in line], [])

    def test_a_signal_right_after_the_rename_puts_the_old_jar_back(self):
        self.setup_install("term-after", b"prior good jar\n")
        done = self.assert_failed_and_restored(b"prior good jar\n")
        self.assertIn("put back", done.stdout + done.stderr)

    def test_a_signal_right_after_the_rename_with_no_prior_jar_leaves_none(self):
        self.setup_install("term-after", None)
        self.assert_failed_and_restored(None)

    def test_a_folder_with_the_jars_name_is_refused_before_the_rename(self):
        self.setup_install("log-only", None)
        (self.server / "plugins" / self.JAR).mkdir()
        done = self.run_script((DEPLOY_C, 0), (DEPLOY_C, 0))
        self.assertNotEqual(done.returncode, 0)
        self.assertIn("is a folder", done.stdout + done.stderr)
        self.assertEqual(list((self.server / "plugins" / self.JAR).iterdir()), [])
        self.assertEqual(self.logged("mv-log"), [])

    def test_no_prior_jar_and_a_removal_that_fails_is_not_reported_as_none_left(self):
        self.setup_install("rm-fail", None, refuse_check=True, refuse_from=2)
        done = self.run_script((DEPLOY_C, 0), (DEPLOY_C, 0))
        self.assertNotEqual(done.returncode, 0)
        self.assertNotIn("none is left", done.stdout + done.stderr)
        self.assertIn("could not be removed", done.stderr)

    def test_a_staged_copy_that_is_not_the_build_is_never_renamed_in(self):
        """Even with the rule's verify-jar stubbed to pass, the script's own hash check stops a bad staged copy."""
        self.setup_install("corrupt", b"prior good jar\n")
        self.assert_failed_and_restored(b"prior good jar\n")
        self.assertEqual([line for line in self.logged("mv-log") if line.endswith("/plugins/" + self.JAR)], [])

    def test_a_copy_that_fails_before_copying_leaves_the_prior_jar(self):
        self.setup_install("fail", b"prior good jar\n")
        self.assert_failed_and_restored(b"prior good jar\n")

    def test_a_copy_that_fails_after_copying_with_no_prior_jar_leaves_none(self):
        self.setup_install("copy-fail", None)
        self.assert_failed_and_restored(None)

    def test_a_refused_check_of_the_copy_leaves_the_prior_jar_untouched(self):
        self.setup_install("copy", b"prior good jar\n", refuse_check=True)
        self.assert_failed_and_restored(b"prior good jar\n", "refused: a stand-in reason")

    def test_a_refused_check_of_the_copy_with_no_prior_jar_leaves_none(self):
        self.setup_install("copy", None, refuse_check=True)
        self.assert_failed_and_restored(None, "refused: a stand-in reason")

    def test_a_refused_check_of_the_installed_jar_restores_the_prior_jar(self):
        self.setup_install("copy", b"prior good jar\n", refuse_check=True, refuse_from=2)
        done = self.assert_failed_and_restored(b"prior good jar\n", "refused: a stand-in reason")
        self.assertIn("put back", done.stdout + done.stderr)

    def test_a_refused_check_of_the_installed_jar_with_no_prior_jar_leaves_none(self):
        self.setup_install("copy", None, refuse_check=True, refuse_from=2)
        self.assert_failed_and_restored(None, "refused: a stand-in reason")

    def test_a_built_jar_rewritten_after_it_was_tested_is_not_installed(self):
        """TD-10: the jar in the build folder changes between the build and the copy; the pinned hash refuses it."""
        self.setup_install("copy", b"prior good jar\n")
        (self.spike / "rewrite-built").write_bytes(b"a different jar\n")
        done = self.assert_failed_and_restored(b"prior good jar\n")
        self.assertIn("differs from the jar this run built", done.stdout + done.stderr)

    def test_an_interruption_in_the_middle_of_the_copy_leaves_the_prior_jar_whole(self):
        self.setup_install("partial", b"prior good jar\n")
        done = self.assert_failed_and_restored(b"prior good jar\n")
        self.assertEqual(self.logged("mv-log"), [])

    def test_a_good_install_replaces_the_prior_jar(self):
        self.setup_install("copy", b"prior good jar\n")
        done = self.run_script((DEPLOY_C, 0), (DEPLOY_C, 0))
        self.assertEqual(done.returncode, 0, done.stdout + done.stderr)
        self.assertEqual(self.installed_jar(), b"new jar\n")
        self.assertIn("installed into", done.stdout)

    def test_a_verification_that_passes_in_words_only_is_a_refusal(self):
        for line, status in (("verified: but a failing status", 1), ("something else", 0)):
            with self.subTest(line=line, status=status):
                (self.spike.parent / "verify.json").write_text(json.dumps([line, status]), encoding="utf-8")
                done = self.run_script((DEPLOY_C, 0), (DEPLOY_C, 0))
                self.assertNotEqual(done.returncode, 0)
                self.assertNotIn("installed into", done.stdout + done.stderr)

    def test_an_earlier_builds_jars_are_kept_outside_the_plugins_folder_before_the_new_one_is_put_in(self):
        for name in ("hallonia-body-spike.jar", "hallonia-body-spike-checks.jar"):
            (self.server / "plugins" / name).write_text("earlier\n", encoding="utf-8")
        done = self.run_script((DEPLOY_C, 0), (DEPLOY_C, 0))
        self.assertEqual(done.returncode, 0, done.stdout + done.stderr)
        self.assertEqual(sorted(p.name for p in (self.server / "plugins").iterdir()), ["hallonia.jar", "old.jar"])
        self.assertEqual(sorted(p.name for p in (self.server / "earlier-plugins").iterdir()),
                         ["hallonia-body-spike-checks.jar", "hallonia-body-spike.jar"])

    def test_a_later_failure_puts_the_earlier_jar_back_and_says_so(self):
        (self.server / "plugins" / "hallonia-body-spike.jar").write_text("earlier\n", encoding="utf-8")
        (self.spike.parent / "verify.json").write_text(json.dumps(["not verified", 1, 2]), encoding="utf-8")
        done = self.run_script((DEPLOY_C, 0), (DEPLOY_C, 0))
        self.assertNotEqual(done.returncode, 0)
        self.assertIn("the earlier build's jar was put back at", done.stderr)

    def assert_earlier_jar_is_back_and_the_new_one_is_not_beside_it(self, done):
        self.assertNotEqual(done.returncode, 0, done.stdout + done.stderr)
        plugins = self.server / "plugins"
        self.assertEqual((plugins / "hallonia-body-spike.jar").read_text(encoding="utf-8"), "earlier\n")
        self.assertEqual(sorted(p.name for p in plugins.iterdir()), ["hallonia-body-spike.jar", "hallonia.jar", "old.jar"])
        self.assertEqual(self.installed_jar(), b"prior good jar\n")
        self.assertEqual(list((self.server / "earlier-plugins").iterdir()), [])

    def test_a_failing_rename_puts_the_earlier_jars_back_too(self):
        self.setup_install("mv-fail", b"prior good jar\n")
        (self.server / "plugins" / "hallonia-body-spike.jar").write_text("earlier\n", encoding="utf-8")
        self.assert_earlier_jar_is_back_and_the_new_one_is_not_beside_it(
            self.run_script((DEPLOY_C, 0), (DEPLOY_C, 0)))

    def test_a_failing_verification_puts_the_earlier_jars_back_too(self):
        self.setup_install("copy", b"prior good jar\n", refuse_check=True, refuse_from=2)
        (self.server / "plugins" / "hallonia-body-spike.jar").write_text("earlier\n", encoding="utf-8")
        self.assert_earlier_jar_is_back_and_the_new_one_is_not_beside_it(
            self.run_script((DEPLOY_C, 0), (DEPLOY_C, 0)))

    def test_an_earlier_jar_that_cannot_be_taken_out_deploys_nothing(self):
        (self.server / "plugins" / "hallonia-body-spike.jar").write_text("earlier\n", encoding="utf-8")
        (self.server / "earlier-plugins").write_text("a file where the folder should be", encoding="utf-8")
        done = self.run_script((DEPLOY_C, 0), (DEPLOY_C, 0))
        self.assertNotEqual(done.returncode, 0)
        self.assertIn("an earlier build's jar is still in", done.stderr)
        self.assertFalse((self.server / "plugins" / "hallonia.jar").exists())

    def test_the_install_matrix_is_complete(self):
        for case, name in INSTALL_MATRIX.items():
            with self.subTest(case):
                self.assertTrue(callable(getattr(self, name, None)), name)

    def test_the_script_names_no_settings_file(self):
        text = (HERE / "body-paper" / "redeploy.sh").read_text(encoding="utf-8")
        self.assertNotIn("properties", text)


if __name__ == "__main__":
    unittest.main()
