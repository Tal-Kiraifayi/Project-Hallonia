"""Tests for the evaluation set: its shape follows open points b and g, and its page is the render of the JSON file.

    python test_set.py
"""

import contextlib
import io
import json
import sys
import tempfile
import unittest
from pathlib import Path
from unittest import mock

sys.path.insert(0, str(Path(__file__).parent))
import render_set  # noqa: E402  (the path line above has to come first)

ORDER_WORDS = {"follow", "hold", "gather", "resume", "NO_CHANGE"}
SET_SIZE = 20  # open point g, Confirmed
LONGEST_WORDS = 256  # the loop contract, section 2


def the_set():
    return json.loads(render_set.SET_FILE.read_text(encoding="utf-8"))


class SetShapeTest(unittest.TestCase):
    def setUp(self):
        self.cases = the_set()["cases"]

    def test_the_set_holds_twenty_requests(self):
        self.assertEqual(len(self.cases), SET_SIZE)

    def test_every_case_id_is_used_once(self):
        ids = [case["id"] for case in self.cases]
        self.assertEqual(len(ids), len(set(ids)))

    def test_every_expected_word_is_one_of_the_five(self):
        for case in self.cases:
            with self.subTest(case=case["id"]):
                self.assertIn(case["expected"]["word"], ORDER_WORDS)

    def test_each_of_the_five_words_is_expected_somewhere(self):
        self.assertEqual({case["expected"]["word"] for case in self.cases}, ORDER_WORDS)

    def test_a_gather_names_a_kind_and_a_count_range_within_the_limits(self):
        for case in self.cases:
            expected = case["expected"]
            with self.subTest(case=case["id"]):
                if expected["word"] == "gather":
                    self.assertIn(expected["kind"], ("wood", "crops"))
                    self.assertTrue(1 <= expected["count_min"] <= expected["count_max"] <= 256)
                else:
                    self.assertEqual(set(expected), {"word"})

    def test_requests_with_and_without_a_number_are_both_in_the_set(self):
        gathers = [case["expected"] for case in self.cases if case["expected"]["word"] == "gather"]
        self.assertTrue(any(e["count_min"] == e["count_max"] == 8 for e in gathers), "no request without a number")
        self.assertTrue(any(e["count_min"] == e["count_max"] != 8 for e in gathers), "no request with a number")

    def test_every_request_fits_the_longest_words_and_says_why(self):
        for case in self.cases:
            with self.subTest(case=case["id"]):
                self.assertTrue(0 < len(case["words"]) <= LONGEST_WORDS)
                self.assertTrue(case["why"].strip())

    def test_every_snapshot_has_the_companion_and_its_owner(self):
        for case in self.cases:
            with self.subTest(case=case["id"]):
                self.assertEqual(case["snapshot"]["companion"]["name"], "Ranger")
                self.assertIn(case["snapshot"]["companion"]["order"], ("follow", "hold"))
                self.assertIn("owner", case["snapshot"])

    def test_the_cases_outside_the_list_exist(self):
        ids = {case["id"] for case in self.cases}
        self.assertTrue(set(render_set.OUTSIDE_THE_LIST) <= ids)


class PageTest(unittest.TestCase):
    def test_the_committed_page_is_the_render_of_the_set(self):
        page = render_set.PAGE.read_text(encoding="utf-8")
        self.assertEqual(page, render_set.render(the_set()), "run ai/evaluation/render_set.py")

    def test_a_count_range_is_written_as_a_range_and_a_single_count_as_one_number(self):
        self.assertEqual(render_set.expected_order({"word": "gather", "kind": "wood", "count_min": 8, "count_max": 32}),
                         "`gather` `wood`, count 8 to 32")
        self.assertEqual(render_set.expected_order({"word": "gather", "kind": "crops", "count_min": 8, "count_max": 8}),
                         "`gather` `crops`, count 8")


class CheckTest(unittest.TestCase):
    def test_check_exits_1_when_the_committed_page_differs_and_writes_nothing(self):
        # render_set.py line 7: "--check exits 1 if the committed page differs".
        stale = "an old page\n"
        with tempfile.TemporaryDirectory() as folder:
            page = Path(folder, "page.md")
            page.write_text(stale, encoding="utf-8")
            arguments = ["render_set.py", "--check"]
            with mock.patch.object(render_set, "PAGE", page), mock.patch.object(sys, "argv", arguments):
                with contextlib.redirect_stderr(io.StringIO()):
                    status = render_set.main()
            self.assertEqual(status, 1)
            self.assertEqual(page.read_text(encoding="utf-8"), stale)
            self.assertEqual([path.name for path in Path(folder).iterdir()], ["page.md"])


if __name__ == "__main__":
    unittest.main()
