"""Tests for check_results: which runs it accepts and which it fails. No server is needed.

    python test_check_results.py
"""

import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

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


class ExpectedFileTest(unittest.TestCase):
    def test_a_line_it_cannot_read_is_an_error_and_not_skipped(self):
        with self.assertRaises(ValueError):
            check_results.read_expected("gap\tSOMETIMES\twhy")

    def test_no_total_means_the_count_is_not_judged(self):
        total, expected = check_results.read_expected("gap\tFAIL\twhy")
        self.assertIsNone(total)
        self.assertEqual(check_results.problems({"gap": "FAIL", "plain": "PASS"}, total, expected), [])


class CommandLineTest(unittest.TestCase):
    def run_it(self, results_text):
        with tempfile.TemporaryDirectory() as folder:
            expected_path = Path(folder, "expected.tsv")
            expected_path.write_text(EXPECTED, encoding="utf-8")
            results_path = Path(folder, "results.tsv")
            if results_text is not None:
                results_path.write_text(results_text, encoding="utf-8")
            return subprocess.run([sys.executable, str(Path(__file__).with_name("check_results.py")),
                                   str(results_path), str(expected_path)], capture_output=True, text=True)

    def test_exit_0_and_as_expected(self):
        done = self.run_it(results(plain="PASS", gap="FAIL", shaky="PASS"))
        self.assertEqual(done.returncode, 0)
        self.assertIn("AS EXPECTED", done.stdout)

    def test_exit_1_on_a_failure(self):
        done = self.run_it(results(plain="FAIL", gap="FAIL", shaky="PASS"))
        self.assertEqual(done.returncode, 1)
        self.assertIn("plain: failed", done.stdout)

    def test_exit_1_when_the_run_wrote_no_file(self):
        done = self.run_it(None)
        self.assertEqual(done.returncode, 1)
        self.assertIn("did not finish", done.stdout)


if __name__ == "__main__":
    unittest.main()
