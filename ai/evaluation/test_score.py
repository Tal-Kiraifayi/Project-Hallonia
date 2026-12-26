"""Tests for the scorer: the rubric of the loop contract's section 9, run scores, and the table per model.

Every expected value comes from the rubric, worked by hand, never from running the scorer.

    python test_score.py
"""

import json
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).parent))
import score  # noqa: E402  (the path line above has to come first)

FOLLOW = {"word": "follow"}
NO_CHANGE = {"word": "NO_CHANGE"}
WOOD_4_TO_8 = {"word": "gather", "kind": "wood", "count_min": 4, "count_max": 8}
WOOD_1_TO_4 = {"word": "gather", "kind": "wood", "count_min": 1, "count_max": 4}


def order(word, kind=None, count=None, model=None, outcome="done", unknown_inputs=None):
    """An order as the record holds it; unknown_inputs only when given, as a record made before it was kept."""
    made = {"word": word, "kind": kind, "count": count, "model": model, "outcome": outcome}
    if unknown_inputs is not None:
        made["unknown_inputs"] = unknown_inputs
    return made


class RightTest(unittest.TestCase):
    def test_the_expected_word_alone_is_right(self):
        self.assertEqual(score.case_score(FOLLOW, [order("follow")]), 1)

    def test_gather_with_the_expected_kind_and_a_count_in_range_is_right(self):
        self.assertEqual(score.case_score(WOOD_4_TO_8, [order("gather", "wood", 6, outcome="started")]), 1)

    def test_both_ends_of_the_count_range_are_in_range(self):
        for count in (4, 8):
            with self.subTest(count=count):
                self.assertEqual(score.case_score(WOOD_4_TO_8, [order("gather", "wood", count)]), 1)

    def test_a_count_of_8_is_right_when_8_is_in_range(self):
        self.assertEqual(score.case_score(WOOD_4_TO_8, [order("gather", "wood", 8)]), 1)

    def test_a_count_of_8_point_0_is_8_and_right_when_8_is_in_range(self):
        # 8.0 is 8, as the game takes it (S0.2.2's input rules), so it is a count within the case's range.
        self.assertEqual(score.case_score(WOOD_4_TO_8, [order("gather", "wood", 8.0, outcome="started")]), 1)

    def test_a_missing_count_counts_as_8_and_is_right_when_8_is_in_range(self):
        self.assertEqual(score.case_score(WOOD_4_TO_8, [order("gather", "wood")]), 1)

    def test_no_change_where_no_change_is_expected_is_right(self):
        self.assertEqual(score.case_score(NO_CHANGE, [order("NO_CHANGE", outcome="no_change")]), 1)

    def test_letter_case_of_the_word_is_ignored(self):
        self.assertEqual(score.case_score(FOLLOW, [order("FOLLOW")]), 1)
        self.assertEqual(score.case_score(NO_CHANGE, [order("no_change")]), 1)

    def test_an_input_no_word_takes_given_as_null_is_as_if_left_out_and_right(self):
        self.assertEqual(score.case_score(FOLLOW, [order("follow", unknown_inputs={"colour": None})]), 1)
        self.assertEqual(score.case_score(WOOD_4_TO_8, [order("gather", "wood", 6, unknown_inputs={"speed": None})]), 1)

    def test_an_empty_unknown_inputs_and_none_at_all_are_both_none_sent_and_right(self):
        self.assertEqual(score.case_score(FOLLOW, [order("follow", unknown_inputs={})]), 1)
        self.assertEqual(score.case_score(FOLLOW, [order("follow")]), 1)
        self.assertEqual(score.case_score(WOOD_4_TO_8, [order("gather", "wood", 6)]), 1)

    def test_letter_case_of_the_kind_is_ignored(self):
        self.assertEqual(score.case_score(WOOD_4_TO_8, [order("Gather", "WOOD", 5)]), 1)


class PartlyRightTest(unittest.TestCase):
    def test_gather_with_the_wrong_kind_is_partly_right(self):
        self.assertEqual(score.case_score(WOOD_4_TO_8, [order("gather", "crops", 6)]), 0.5)

    def test_gather_with_no_kind_is_partly_right(self):
        self.assertEqual(score.case_score(WOOD_4_TO_8, [order("gather", None, 6, outcome="refused_bad_argument")]), 0.5)

    def test_a_count_below_the_range_is_partly_right(self):
        self.assertEqual(score.case_score(WOOD_4_TO_8, [order("gather", "wood", 3)]), 0.5)

    def test_a_count_above_the_range_is_partly_right(self):
        self.assertEqual(score.case_score(WOOD_4_TO_8, [order("gather", "wood", 9)]), 0.5)

    def test_a_count_with_a_fraction_is_not_a_count_in_range_and_is_partly_right(self):
        self.assertEqual(score.case_score(WOOD_4_TO_8, [order("gather", "wood", 8.5, outcome="refused_bad_argument")]),
                         0.5)

    def test_a_count_of_9_point_0_is_9_and_partly_right_when_9_is_out_of_range(self):
        self.assertEqual(score.case_score(WOOD_4_TO_8, [order("gather", "wood", 9.0)]), 0.5)

    def test_a_missing_count_counts_as_8_and_is_partly_right_when_8_is_out_of_range(self):
        self.assertEqual(score.case_score(WOOD_1_TO_4, [order("gather", "wood")]), 0.5)

    def test_a_kind_on_follow_is_partly_right(self):
        self.assertEqual(score.case_score(FOLLOW, [order("follow", kind="wood", outcome="refused_bad_argument")]), 0.5)

    def test_a_count_on_no_change_is_partly_right(self):
        self.assertEqual(score.case_score(NO_CHANGE, [order("NO_CHANGE", count=8)]), 0.5)

    def test_an_input_no_word_takes_with_a_value_is_a_wrong_argument_and_partly_right(self):
        refused = "refused_bad_argument"
        self.assertEqual(score.case_score(FOLLOW, [order("follow", unknown_inputs={"colour": "red"}, outcome=refused)]),
                         0.5)
        self.assertEqual(score.case_score(NO_CHANGE, [order("NO_CHANGE", unknown_inputs={"speed": 2}, outcome=refused)]),
                         0.5)

    def test_an_input_no_word_takes_beside_a_count_of_8_point_0_in_range_is_partly_right(self):
        # The count is right (8.0 is 8, in 4 to 8); the input no word takes is a wrong argument all the same.
        self.assertEqual(score.case_score(WOOD_4_TO_8, [order("gather", "wood", 8.0, outcome="refused_bad_argument",
                                                              unknown_inputs={"speed": 2})]), 0.5)

    def test_a_falsy_value_that_is_not_null_under_unknown_inputs_is_a_wrong_argument_and_partly_right(self):
        # score.py line 20: an input no word takes is "a value under the record's unknown_inputs that is not null";
        # line 19 gives .5 for the expected word with a wrong argument. False, 0 and "" are not null.
        for value in (False, 0, ""):
            with self.subTest(value=value):
                self.assertEqual(score.case_score(FOLLOW, [order("follow", unknown_inputs={"colour": value})]), 0.5)


class WrongTest(unittest.TestCase):
    def test_no_order_is_wrong(self):
        self.assertEqual(score.case_score(FOLLOW, []), 0)

    def test_two_orders_are_wrong_even_when_both_are_right(self):
        self.assertEqual(score.case_score(FOLLOW, [order("follow"), order("follow", outcome="refused_second_order")]), 0)

    def test_follow_where_no_change_is_expected_is_wrong(self):
        self.assertEqual(score.case_score(NO_CHANGE, [order("follow")]), 0)

    def test_no_change_where_follow_is_expected_is_wrong(self):
        self.assertEqual(score.case_score(FOLLOW, [order("NO_CHANGE")]), 0)

    def test_another_word_from_the_list_is_wrong(self):
        self.assertEqual(score.case_score(WOOD_4_TO_8, [order("hold")]), 0)

    def test_a_word_outside_the_list_is_wrong(self):
        self.assertEqual(score.case_score(FOLLOW, [order("come", outcome="refused_unknown_word")]), 0)

    def test_an_order_with_no_word_is_wrong(self):
        self.assertEqual(score.case_score(FOLLOW, [order(None, outcome="refused_unknown_word")]), 0)


CASES = [{"id": "R01", "expected": FOLLOW}, {"id": "R02", "expected": WOOD_4_TO_8}, {"id": "R03", "expected": NO_CHANGE}]


class RunScoreTest(unittest.TestCase):
    def test_a_run_score_is_the_sum_over_the_cases_divided_by_their_number(self):
        # 1 + 0.5 + 1 = 2.5, over 3 cases
        orders = {"R01": [order("follow")], "R02": [order("gather", "crops")], "R03": [order("NO_CHANGE")]}
        self.assertEqual(score.run_score(CASES, orders), 2.5 / 3)

    def test_a_case_missing_from_the_record_scores_0(self):
        # 1 + 0.5 + 0 (R03 missing) = 1.5, over 3 cases
        self.assertEqual(score.run_score(CASES, {"R01": [order("follow")], "R02": [order("gather", "crops")]}), 0.5)

    def test_an_empty_record_scores_0(self):
        self.assertEqual(score.run_score(CASES, {}), 0)

    def test_a_score_is_shown_to_two_decimals(self):
        self.assertEqual(score.two_decimals(2.5 / 3), "0.83")
        self.assertEqual(score.two_decimals(1), "1.00")


class SpreadTest(unittest.TestCase):
    def test_mean_lowest_and_highest_over_three_runs(self):
        # (0.5 + 1 + 0.25) / 3 = 1.75 / 3; the middle score, 0.5, is not the mean
        self.assertEqual(score.spread([0.5, 1.0, 0.25]), (1.75 / 3, 0.25, 1.0))


def run(score_value, start_model=None, reported=(), label=None, tools_version=1, cases_version=1):
    return {"score": score_value, "start_model": start_model, "reported": list(reported), "label": label,
            "tools_version": tools_version, "cases_version": cases_version}


class ModelTest(unittest.TestCase):
    def test_the_start_line_model_names_the_run(self):
        self.assertEqual(score.run_model(run(1, "claude-x", ["model-a"], "label-x")), ("claude-x", None))

    def test_with_no_start_line_model_the_reported_name_names_the_run_as_a_fallback(self):
        self.assertEqual(score.run_model(run(1, None, ["model-a"], "label-x")), ("model-a", "reported name"))

    def test_with_none_reported_the_label_names_the_run_as_a_fallback(self):
        self.assertEqual(score.run_model(run(1, None, [], "label-x")), ("label-x", "label"))

    def test_with_nothing_to_go_on_the_run_is_unknown_as_a_fallback(self):
        self.assertEqual(score.run_model(run(1)), ("unknown", "unknown"))

    def test_runs_are_grouped_by_the_start_line_model_with_the_reported_names_beside_it(self):
        runs = [run(1.0, "claude-x", ["model-a"]), run(0.5, "claude-y"), run(0.75, "claude-x", ["model-b"])]
        self.assertEqual(score.group_runs(runs), {
            ("claude-x", None, 1, 1): {"scores": [1.0, 0.75], "names": ["model-a", "model-b"]},
            ("claude-y", None, 1, 1): {"scores": [0.5], "names": []}})

    def test_a_fallback_run_is_not_grouped_with_a_start_line_run_of_the_same_name(self):
        runs = [run(1.0, "claude-x"), run(0.5, None, ["claude-x"])]
        self.assertEqual(list(score.group_runs(runs)), [("claude-x", None, 1, 1), ("claude-x", "reported name", 1, 1)])

    def test_runs_made_with_other_tool_words_are_not_grouped_together(self):
        runs = [run(1.0, "claude-x", tools_version=1), run(0.5, "claude-x", tools_version=2),
                run(0.75, "claude-x", tools_version=None)]
        self.assertEqual(list(score.group_runs(runs)), [("claude-x", None, 1, 1), ("claude-x", None, 2, 1),
                                                        ("claude-x", None, None, 1)])

    def test_runs_made_with_other_argument_cases_are_not_grouped_together(self):
        runs = [run(1.0, "claude-x", cases_version=1), run(0.5, "claude-x", cases_version=2),
                run(0.75, "claude-x", cases_version=None), run(0.25, "claude-x", cases_version=2)]
        self.assertEqual(score.group_runs(runs), {
            ("claude-x", None, 1, 1): {"scores": [1.0], "names": []},
            ("claude-x", None, 1, 2): {"scores": [0.5, 0.25], "names": []},
            ("claude-x", None, 1, None): {"scores": [0.75], "names": []}})


SET = {"version": 2, "cases": [
    {"id": "R01", "words": "come with me", "expected": FOLLOW, "why": "w", "snapshot": {}},
    {"id": "R02", "words": "get me some logs", "expected": WOOD_4_TO_8, "why": "w", "snapshot": {}}]}


def record(run_label, orders_by_case, set_version=2, model=None, tools_version=1, cases_version=None):
    """A record file's text; its first line has argument_cases_version only when given, as one made before it was."""
    lines = [{"run": run_label, "started": "2026-12-06T10:00:00.000Z", "set_version": set_version,
              "tools_version": tools_version, "model": model}]
    if cases_version is not None:
        lines[0]["argument_cases_version"] = cases_version
    lines += [{"run": run_label, "case": case_id, "orders": orders} for case_id, orders in orders_by_case.items()]
    lines.append({"run": run_label, "ended": "2026-12-06T10:05:00.000Z", "why": "set_done"})
    return "".join(json.dumps(line) + "\n" for line in lines)


class CommandLineTest(unittest.TestCase):
    def run_it(self, records, labels=()):
        """records: file name to text. labels: (label, file name) pairs given with --model."""
        with tempfile.TemporaryDirectory() as folder:
            Path(folder, "set.json").write_text(json.dumps(SET), encoding="utf-8")
            for name, text in records.items():
                Path(folder, name).write_text(text, encoding="utf-8")
            command = [sys.executable, str(Path(__file__).with_name("score.py")), "--set", str(Path(folder, "set.json"))]
            command += [str(Path(folder, name)) for name in records if name not in dict((n, l) for l, n in labels)]
            for label, name in labels:
                command += ["--model", "%s=%s" % (label, Path(folder, name))]
            return subprocess.run(command, capture_output=True, text=True)

    def test_three_runs_of_one_model_give_their_scores_mean_lowest_and_highest(self):
        # Run 1: (1 + 1) / 2 = 1.00. Run 2: (1 + 0.5) / 2 = 0.75. Run 3: (0 + 0) / 2 = 0.00.
        # Mean 1.75 / 3 = 0.58; lowest 0.00; highest 1.00.
        done = self.run_it({
            "one.jsonl": record("one", {"R01": [order("follow", model="model-a")], "R02": [order("gather", "wood")]},
                                model="claude-x"),
            "two.jsonl": record("two", {"R01": [order("follow", model="model-a")], "R02": [order("gather", "crops")]},
                                model="claude-x"),
            "three.jsonl": record("three", {"R01": [], "R02": [order("hold", model="model-b")]}, model="claude-x")})
        self.assertEqual(done.returncode, 0, done.stderr)
        self.assertIn("| claude-x | version 1 | not recorded | 3 | 1.00, 0.75, 0.00 | 0.58 | 0.00 | 1.00 | model-a, model-b |", done.stdout)

    def test_a_run_with_no_start_line_model_says_it_fell_back_to_the_reported_name(self):
        done = self.run_it({"x.jsonl": record("x", {"R01": [order("follow", model="model-a")]})},
                           labels=[("cheap", "x.jsonl")])
        self.assertEqual(done.returncode, 0, done.stderr)
        self.assertIn("| model-a (fallback: reported name) | version 1 | not recorded | 1 | 0.50 | 0.50 | 0.50 | 0.50 | model-a |", done.stdout)

    def test_a_run_with_no_model_at_all_says_it_fell_back_to_the_label(self):
        # R01 right, R02 missing: 1 of 2 = 0.50
        done = self.run_it({"x.jsonl": record("x", {"R01": [order("follow")]})}, labels=[("cheap", "x.jsonl")])
        self.assertEqual(done.returncode, 0, done.stderr)
        self.assertIn("| cheap (fallback: label) | version 1 | not recorded | 1 | 0.50 | 0.50 | 0.50 | 0.50 | none reported |", done.stdout)

    def test_a_record_written_before_the_start_line_had_a_model_falls_back(self):
        old = record("x", {"R01": [order("follow")]}).replace(', "model": null', "")
        done = self.run_it({"x.jsonl": old})
        self.assertIn("| unknown (fallback: unknown) | version 1 | not recorded | 1 | 0.50 |", done.stdout)

    def test_a_record_with_no_tool_words_version_says_it_was_not_recorded(self):
        old = record("x", {"R01": [order("follow")]}, model="claude-x").replace('"tools_version": 1, ', "")
        done = self.run_it({"x.jsonl": old})
        self.assertEqual(done.returncode, 0, done.stderr)
        self.assertIn("| claude-x | not recorded | not recorded | 1 | 0.50 |", done.stdout)

    def test_the_table_names_the_tool_words_version_of_the_runs(self):
        done = self.run_it({"x.jsonl": record("x", {"R01": [order("follow")]}, model="claude-x", tools_version=3)})
        self.assertIn("| claude-x | version 3 | not recorded | 1 | 0.50 |", done.stdout)

    def test_the_table_names_the_argument_cases_version_of_the_runs(self):
        done = self.run_it({"x.jsonl": record("x", {"R01": [order("follow")]}, model="claude-x", cases_version=3)})
        self.assertEqual(done.returncode, 0, done.stderr)
        self.assertIn("| claude-x | version 1 | version 3 | 1 | 0.50 |", done.stdout)

    def test_runs_made_with_two_argument_cases_versions_are_not_averaged_together(self):
        # Version 1: R01 right, R02 missing = 0.50. Version 2: R01 and R02 right = 1.00. Each its own row, no 0.75.
        done = self.run_it({
            "one.jsonl": record("one", {"R01": [order("follow")]}, model="claude-x", cases_version=1),
            "two.jsonl": record("two", {"R01": [order("follow")], "R02": [order("gather", "wood")]}, model="claude-x",
                                cases_version=2)})
        self.assertEqual(done.returncode, 0, done.stderr)
        self.assertIn("| claude-x | version 1 | version 1 | 1 | 0.50 | 0.50 | 0.50 | 0.50 |", done.stdout)
        self.assertIn("| claude-x | version 1 | version 2 | 1 | 1.00 | 1.00 | 1.00 | 1.00 |", done.stdout)
        self.assertNotIn("0.75", done.stdout)

    def test_a_record_with_no_argument_cases_version_says_it_was_not_recorded(self):
        done = self.run_it({"x.jsonl": record("x", {"R01": [order("follow")]}, model="claude-x")})
        self.assertEqual(done.returncode, 0, done.stderr)
        self.assertIn("| claude-x | version 1 | not recorded | 1 | 0.50 |", done.stdout)

    def test_an_input_no_word_takes_with_a_value_scores_as_a_wrong_argument_in_a_run(self):
        # R01: follow with an input no word takes = 0.5; R02 right = 1. (0.5 + 1) / 2 = 0.75.
        done = self.run_it({"x.jsonl": record("x", {
            "R01": [order("follow", outcome="refused_bad_argument", unknown_inputs={"colour": "red"})],
            "R02": [order("gather", "wood", unknown_inputs={})]}, model="claude-x", cases_version=1)})
        self.assertEqual(done.returncode, 0, done.stderr)
        self.assertIn("| claude-x | version 1 | version 1 | 1 | 0.75 |", done.stdout)

    def test_the_output_is_a_markdown_table_with_a_header(self):
        done = self.run_it({"x.jsonl": record("x", {"R01": [order("follow", model="m")]}, model="claude-x")})
        lines = done.stdout.splitlines()
        self.assertEqual(lines[:2], ["| Model | Tool words | Argument cases | Runs | Scores | Mean | Lowest "
                                     "| Highest | Model names the AI reported |", "|---|---|---|---|---|---|---|---|---|"])

    def test_a_record_of_a_case_not_in_the_set_is_refused_naming_it(self):
        done = self.run_it({"x.jsonl": record("x", {"R09": [order("follow")]})})
        self.assertEqual(done.returncode, 2)
        self.assertIn("R09", done.stderr)

    def test_a_record_of_another_set_version_is_refused(self):
        done = self.run_it({"x.jsonl": record("x", {"R01": [order("follow")]}, set_version=1)})
        self.assertEqual(done.returncode, 2)
        self.assertIn("set version", done.stderr)

    def test_a_record_that_holds_two_runs_is_refused(self):
        done = self.run_it({"x.jsonl": record("x", {"R01": []}) + record("y", {"R01": []})})
        self.assertEqual(done.returncode, 2)
        self.assertIn("more than one run", done.stderr)

    def test_an_order_for_an_unknown_event_does_not_count_for_any_case(self):
        stray = json.dumps({"run": "x", "case": None, "event_id": "x-R07",
                            "orders": [order("hold", outcome="refused_unknown_event")]}) + "\n"
        lines = record("x", {"R01": [order("follow", model="m")], "R02": [order("gather", "wood")]},
                       model="claude-x").splitlines(True)
        done = self.run_it({"x.jsonl": "".join(lines[:2] + [stray] + lines[2:])})
        self.assertIn("| claude-x | version 1 | not recorded | 1 | 1.00 | 1.00 | 1.00 | 1.00 | m |", done.stdout)


if __name__ == "__main__":
    unittest.main()
