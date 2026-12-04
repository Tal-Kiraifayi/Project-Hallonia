"""Tests for town_report.judge: what it passes and what it fails. No server is needed.

    python test_town_report.py
"""

import sys
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).parent))
import town_report  # noqa: E402  (the path line above has to come first)

TRADES = ["farmer", "mason"]
YARD = ["the world spawn is clear", "furnace at x 5, z -4"]
LOT = {"farmer": (31, -33), "mason": (-18, -56)}


def build_log(villagers=37, golems=1, yard_answers=(True, True), buildings=2, town=True):
    """A build log as the server writes one. A count of None leaves that answer out; 0 is "Test failed"."""
    lines = []
    if town:
        lines.append('System chat: Generated structure "hallonia:test_town" at 0, -60, 150')
    lines.extend(f"System chat: Generated jigsaw at {30 * lot}, -61, -30" for lot in range(buildings))
    for name in TRADES:
        x, z = LOT[name]
        lines.append(f"System chat: The nearest minecraft:{name} is at [{x}, ~, {z}] (3 blocks away)")
        lines.append(f"[Not Secure] [{name.title()}] TRADE {name}")
    lines.append("System chat: The nearest minecraft:meeting is at [-5, ~, 143] (8 blocks away)")
    lines.append("System chat: The nearest minecraft:home is at [6, ~, 143] (9 blocks away)")
    for count in (villagers, golems):
        if count is not None:
            lines.append(f"System chat: Test passed. Count: {count}" if count else "System chat: Test failed")
    lines.extend("System chat: Test passed" if passed else "System chat: Test failed" for passed in yard_answers)
    return "\n".join(lines)


def failures_for(**changes):
    return town_report.judge(build_log(**changes), TRADES, YARD)[1]


class JudgeTest(unittest.TestCase):
    def test_a_complete_town_passes(self):
        lines, failures = town_report.judge(build_log(), TRADES, YARD)
        self.assertEqual(failures, [])
        self.assertIn("  villagers: 37", lines)
        self.assertIn("  yard, furnace at x 5, z -4: yes", lines)

    def test_a_missing_answer_fails_and_no_answer_is_read_by_its_place(self):
        lines, failures = town_report.judge(build_log(yard_answers=(True,)), TRADES, YARD)
        self.assertEqual(failures, ["the console answered 3 of 4 tests, so no answer can be matched to its question"])
        self.assertIn("  yard, furnace at x 5, z -4: not answered", lines)

    def test_a_missing_count_does_not_shift_the_yard_answers(self):
        failures = failures_for(golems=None)
        self.assertEqual(len(failures), 1)
        self.assertIn("answered 3 of 4", failures[0])

    def test_an_extra_answer_fails(self):
        self.assertIn("answered 5 of 4", failures_for(yard_answers=(True, True, True))[0])

    def test_no_villagers_fails(self):
        self.assertEqual(failures_for(villagers=0), ["0 villagers, fewer than the 2 professions"])

    def test_fewer_villagers_than_professions_fails(self):
        self.assertEqual(failures_for(villagers=1), ["1 villagers, fewer than the 2 professions"])

    def test_no_iron_golem_fails(self):
        self.assertEqual(failures_for(golems=0), ["the town has no iron golem"])

    def test_a_building_that_was_not_placed_fails(self):
        self.assertEqual(failures_for(buildings=1), ["1 of 2 trade buildings were placed"])

    def test_a_failed_yard_test_names_what_is_missing(self):
        self.assertEqual(failures_for(yard_answers=(True, False)), ["yard: furnace at x 5, z -4 is missing"])

    def test_a_town_that_was_not_generated_fails(self):
        self.assertEqual(failures_for(town=False), ["the town was not generated"])


class TablesTest(unittest.TestCase):
    def test_the_generator_lists_thirteen_professions_and_a_yard(self):
        self.assertEqual(len(town_report.trade_names()), 13)
        self.assertIn("the world spawn is clear", town_report.yard_labels())


if __name__ == "__main__":
    unittest.main()
