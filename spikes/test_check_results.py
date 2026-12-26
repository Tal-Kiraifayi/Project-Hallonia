"""Tests for check_results: which runs it accepts and which it fails. No server is needed.

    python test_check_results.py
"""

import contextlib
import io
import json
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path
from unittest import mock

sys.path.insert(0, str(Path(__file__).parent))
import check_results  # noqa: E402  (the path line above has to come first)

HEADER = "id\tresult\tclaim\tdetail"
EXPECTED = "# a comment\ntotal\t3\ngap\tFAIL\tno route in the API\nshaky\tEITHER\tone run in ten\n"


def results(**outcomes):
    return "\n".join([HEADER] + [f"{check}\t{result}\tclaim\tdetail" for check, result in outcomes.items()])


def problems_for(**outcomes):
    total, expected = check_results.read_expected(EXPECTED)
    return check_results.problems(check_results.read_results(results(**outcomes)), total, expected)


class ProblemsTest(unittest.TestCase):
    def test_a_run_as_expected_has_no_problems(self):
        self.assertEqual(problems_for(plain="PASS", gap="FAIL", shaky="PASS"), [])

    def test_a_shaky_check_may_fail(self):
        self.assertEqual(problems_for(plain="PASS", gap="FAIL", shaky="FAIL"), [])

    def test_an_unlisted_failure_is_a_problem(self):
        self.assertEqual(problems_for(plain="FAIL", gap="FAIL", shaky="PASS"), ["plain: failed"])

    def test_a_known_gap_that_passes_is_a_problem(self):
        self.assertEqual(problems_for(plain="PASS", gap="PASS", shaky="PASS"),
                         ["gap: passed, but is listed as a known gap; take it off the list"])

    def test_a_check_that_went_missing_is_a_problem(self):
        self.assertEqual(problems_for(gap="FAIL", shaky="PASS"), ["2 checks ran, 3 expected"])

    def test_a_listed_check_that_did_not_run_is_a_problem(self):
        self.assertEqual(problems_for(plain="PASS", other="PASS", shaky="PASS"),
                         ["gap: listed in the expected results but did not run"])

    def test_an_empty_run_is_a_problem(self):
        self.assertEqual(problems_for(), ["the run wrote no results"])

    def test_a_result_that_is_neither_pass_nor_fail_is_a_problem(self):
        self.assertEqual(problems_for(plain="MAYBE", gap="FAIL", shaky="PASS"),
                         ["plain: result 'MAYBE' is neither PASS nor FAIL"])

    def test_a_known_gap_that_threw_is_a_problem_and_not_its_expected_failure(self):
        self.assertEqual(problems_for(plain="PASS", gap="ERROR", shaky="PASS"),
                         ["gap: the check itself threw; see its detail in the results"])

    def test_a_shaky_check_that_threw_is_a_problem(self):
        self.assertEqual(problems_for(plain="PASS", gap="FAIL", shaky="ERROR"),
                         ["shaky: the check itself threw; see its detail in the results"])


class RepeatedIdTest(unittest.TestCase):
    TWICE = HEADER + "\nplain\tFAIL\tc\td\ngap\tFAIL\tc\td\nshaky\tPASS\tc\td\nplain\tPASS\tc\td"

    def test_an_id_that_is_there_twice_is_named(self):
        self.assertEqual(check_results.repeated_ids(self.TWICE), ["plain"])

    def test_a_later_pass_does_not_hide_an_earlier_failure(self):
        total, expected = check_results.read_expected(EXPECTED)
        found = check_results.problems(check_results.read_results(self.TWICE), total, expected,
                                       check_results.repeated_ids(self.TWICE))
        self.assertEqual(found, ["plain: is in the results more than once"])


class OptionalCheckTest(unittest.TestCase):
    EXPECTED_WITH_OPTIONAL = EXPECTED + "slow\tOPTIONAL\ttakes minutes\n"

    def problems_for(self, **outcomes):
        total, expected = check_results.read_expected(self.EXPECTED_WITH_OPTIONAL)
        return check_results.problems(check_results.read_results(results(**outcomes)), total, expected)

    def test_an_optional_check_may_be_left_out(self):
        self.assertEqual(self.problems_for(plain="PASS", gap="FAIL", shaky="PASS"), [])

    def test_an_optional_check_that_runs_is_not_counted_in_the_total(self):
        self.assertEqual(self.problems_for(plain="PASS", gap="FAIL", shaky="PASS", slow="PASS"), [])

    def test_an_optional_check_that_runs_must_pass(self):
        self.assertEqual(self.problems_for(plain="PASS", gap="FAIL", shaky="PASS", slow="FAIL"), ["slow: failed"])

    def test_an_optional_check_that_was_asked_for_must_have_run(self):
        total, expected = check_results.read_expected(self.EXPECTED_WITH_OPTIONAL)
        ran = check_results.read_results(results(plain="PASS", gap="FAIL", shaky="PASS"))
        self.assertEqual(check_results.problems(ran, total, expected, required=["slow"]),
                         ["slow: was asked for and did not run"])


class ExpectedFileTest(unittest.TestCase):
    def test_a_line_it_cannot_read_is_an_error_and_not_skipped(self):
        with self.assertRaises(ValueError):
            check_results.read_expected("gap\tSOMETIMES\twhy")

    def test_no_total_means_the_count_is_not_judged(self):
        total, expected = check_results.read_expected("gap\tFAIL\twhy")
        self.assertIsNone(total)
        self.assertEqual(check_results.problems({"gap": "FAIL", "plain": "PASS"}, total, expected), [])


class CommandLineTest(unittest.TestCase):
    def run_it(self, results_text, *ids):
        with tempfile.TemporaryDirectory() as folder:
            expected_path = Path(folder, "expected.tsv")
            expected_path.write_text(EXPECTED, encoding="utf-8")
            results_path = Path(folder, "results.tsv")
            if results_text is not None:
                results_path.write_text(results_text, encoding="utf-8")
            return subprocess.run([sys.executable, str(Path(__file__).with_name("check_results.py")),
                                   str(results_path), str(expected_path), *ids], capture_output=True, text=True)

    def test_exit_0_and_as_expected(self):
        done = self.run_it(results(plain="PASS", gap="FAIL", shaky="PASS"))
        self.assertEqual(done.returncode, 0)
        self.assertIn("AS EXPECTED", done.stdout)

    def test_exit_1_on_a_failure(self):
        done = self.run_it(results(plain="FAIL", gap="FAIL", shaky="PASS"))
        self.assertEqual(done.returncode, 1)
        self.assertIn("plain: failed", done.stdout)

    def test_exit_1_when_the_first_line_is_a_result_and_not_the_header(self):
        no_header = "plain\tFAIL\tc\td\n" + results(plain="PASS", gap="FAIL", shaky="PASS").split("\n", 1)[1]
        done = self.run_it(no_header)
        self.assertEqual(done.returncode, 1)
        self.assertIn("does not start with its header line", done.stdout)

    def test_exit_1_when_the_run_wrote_no_file(self):
        done = self.run_it(None)
        self.assertEqual(done.returncode, 1)
        self.assertIn("did not finish", done.stdout)

    def test_an_id_given_on_the_command_line_has_to_be_in_the_results(self):
        """check_results.py:36-37: "An id given on the command line has to be in the results"; the line's wording is
        check_results.py:94, "was asked for and did not run"."""
        passing = results(plain="PASS", gap="FAIL", shaky="PASS")
        self.assertEqual(self.run_it(passing, "plain").returncode, 0)
        done = self.run_it(passing, "plain", "not_in_the_results")
        self.assertEqual(done.returncode, 1)
        self.assertIn("not_in_the_results: was asked for and did not run", done.stdout)


class RunRecordStampTest(unittest.TestCase):
    def test_a_64_character_stamp_is_recorded_whole_and_one_of_63_is_refused(self):
        """run_record.py:31 "64 for SHA-256" (a full commit is 40 or 64 hex digits) and :14 "clean    false when the
        stamp ends "-dirty"". Only run_record.run_git is replaced, so no live git is used and nothing reaches the real
        run record; append and the stamp parsing are the real ones. A stamp of 63 is refused for being no full commit
        (run_record.py:67, "the build's stamp is not a full commit"), not for any other failure, and the record's
        bytes stay as they were."""
        with tempfile.TemporaryDirectory() as folder:
            def git_says(args, _folder):
                if "--show-prefix" in args:
                    return "spikes/body-paper/\n"
                if "--git-common-dir" in args:
                    return folder + "\n"
                raise AssertionError(f"unexpected git call: {args}")

            record = Path(folder, "hallonia", "run-record.jsonl")
            with mock.patch.object(check_results.run_record, "run_git", git_says), \
                    contextlib.redirect_stderr(io.StringIO()) as warned:
                check_results.record_the_run(Path(folder), ["a" * 64 + "-dirty"], "summary", "AS EXPECTED")
                self.assertEqual(warned.getvalue(), "")
                lines = record.read_text(encoding="utf-8").splitlines()
                self.assertEqual(len(lines), 1)
                written = json.loads(lines[0])
                self.assertEqual(written["commit"], "a" * 64)
                self.assertIs(written["clean"], False)

                before = record.read_bytes()
                check_results.record_the_run(Path(folder), ["a" * 63], "summary", "AS EXPECTED")
                self.assertEqual(warned.getvalue().count("\n"), 1)
                self.assertIn("not a full commit", warned.getvalue())
                self.assertEqual(record.read_bytes(), before)


class RunRecordRulesTest(unittest.TestCase):
    """Which stamps are recorded. Only run_record.run_git is replaced, with the answers a clone gives, so a call that
    reaches git is seen and nothing reaches a real run record."""

    def record_with(self, stamps):
        """(the git calls made, what went to the error output, whether a record was written)."""
        calls = []
        with tempfile.TemporaryDirectory() as folder:
            def git_says(args, _folder):
                calls.append(args)
                if "--show-prefix" in args:
                    return "spikes/body-paper/\n"
                if "--git-common-dir" in args:
                    return folder + "\n"
                raise AssertionError(f"unexpected git call: {args}")

            with mock.patch.object(check_results.run_record, "run_git", git_says), \
                    contextlib.redirect_stderr(io.StringIO()) as warned:
                check_results.record_the_run(Path(folder), stamps, "summary", "AS EXPECTED")
            return calls, warned.getvalue(), Path(folder, "hallonia", "run-record.jsonl").exists()

    def test_a_stamp_given_more_than_once_is_not_chosen_between_and_nothing_is_recorded(self):
        """check_results.py:9-10: "A stamp given more than once is not chosen between: the run is not recorded"; and
        line 13: when it is not recorded, "one line on the error output says the run was not recorded"."""
        calls, warned, written = self.record_with(["a" * 40, "b" * 40])
        self.assertEqual(calls, [])
        self.assertFalse(written)
        self.assertEqual(len(warned.splitlines()), 1, warned)
        self.assertIn("not recorded", warned)

    def test_without_a_stamp_nothing_is_recorded_and_no_failed_record_is_reported(self):
        """check_results.py:11-12: "Without a stamp, as when a results file is judged by hand, nothing is recorded".
        The line that says a run was not recorded is for a record that could not be written (line 13), not for this."""
        calls, warned, written = self.record_with([])
        self.assertEqual(calls, [])
        self.assertFalse(written)
        self.assertNotIn("not recorded", warned)


class SplitArgumentsTest(unittest.TestCase):
    def test_the_stamp_option_may_stand_between_the_two_files(self):
        """check_results.py:5-6: --stamp= "as any one of the arguments, before the two files, between them or after
        them"; line 135: (the arguments without the stamp option, every stamp given)."""
        stamp = "a" * 40
        self.assertEqual(check_results.split_arguments(["r", "--stamp=" + stamp, "e", "extra"]),
                         (["r", "e", "extra"], [stamp]))


if __name__ == "__main__":
    unittest.main()
