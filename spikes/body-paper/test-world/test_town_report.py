"""Tests for town_report.judge: what it passes and what it fails. No server is needed.

    python test_town_report.py
"""

import sys
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).parent))
import town_report  # noqa: E402  (the path line above has to come first)

TRADES = ["farmer", "mason"]
YARD = [("the world spawn is clear", "yard_spawn_clear"), ("furnace at x 5, z -4", "yard_furnace_5_-4")]
LOT = {"farmer": (31, -33), "mason": (-18, -56)}


def stored(name, number):
    return f"System chat: {name} has {number} [hallonia_ask]"


def build_log(villagers=37, golems=1, yard_answers=(True, True), buildings=2, town=True):
    """A build log as the server writes one. A count of None leaves that test's result out.

    Each entry of yard_answers is the result of one yard test: True, False, None for no result at all, or a
    tuple for several results under one name.
    """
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
    for name, count in (("villagers", villagers), ("iron_golems", golems)):
        if count is not None:
            lines.append(stored(name, count))
    for (_, name), given in zip(YARD, yard_answers):
        several = given if isinstance(given, tuple) else () if given is None else (given,)
        lines.extend(stored(name, 1 if there else 0) for there in several)
    # What the console also prints for each test, with no name on it. The report must not lean on these.
    lines.extend(["System chat: Test passed"] * 4)
    return "\n".join(lines)


def failures_for(**changes):
    return town_report.judge(build_log(**changes), TRADES, YARD)[1]


class JudgeTest(unittest.TestCase):
    def test_a_complete_town_passes(self):
        lines, failures = town_report.judge(build_log(), TRADES, YARD)
        self.assertEqual(failures, [])
        self.assertIn("  villagers: 37", lines)
        self.assertIn("  yard, furnace at x 5, z -4: yes", lines)

    def test_a_test_with_no_answer_fails_and_is_named(self):
        lines, failures = town_report.judge(build_log(yard_answers=(True, None)), TRADES, YARD)
        self.assertEqual(failures, ['the console gave 0 results for the test "yard_furnace_5_-4", not 1'])
        self.assertIn("  yard, furnace at x 5, z -4: not answered", lines)

    def test_a_missing_count_does_not_shift_the_yard_answers(self):
        lines, failures = town_report.judge(build_log(golems=None), TRADES, YARD)
        self.assertEqual(failures, ['the console gave 0 results for the test "iron_golems", not 1'])
        self.assertIn("  yard, furnace at x 5, z -4: yes", lines)

    def test_one_answer_missing_and_another_given_twice_fails_both(self):
        failures = failures_for(yard_answers=((True, True), None))
        self.assertEqual(failures, ['the console gave 2 results for the test "yard_spawn_clear", not 1',
                                    'the console gave 0 results for the test "yard_furnace_5_-4", not 1'])

    def test_a_result_for_a_place_the_table_no_longer_names_is_not_read_for_the_new_place(self):
        moved = [("the world spawn is clear", "yard_spawn_clear"), ("furnace at x 9, z -4", "yard_furnace_9_-4")]
        failures = town_report.judge(build_log(), TRADES, moved)[1]
        self.assertEqual(failures, ['the console gave 0 results for the test "yard_furnace_9_-4", not 1'])

    def test_a_log_with_unnamed_answers_only_fails_every_test(self):
        unnamed = "\n".join(["System chat: Test passed. Count: 37", "System chat: Test passed. Count: 1",
                             "System chat: Test passed", "System chat: Test passed"])
        failures = town_report.judge(unnamed, [], YARD)[1]
        self.assertIn('the console gave 0 results for the test "villagers", not 1', failures)
        self.assertIn('the console gave 0 results for the test "yard_furnace_5_-4", not 1', failures)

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

    def test_a_profession_with_no_villager_of_its_own_is_flagged_though_the_total_is_enough(self):
        # town_report.py lines 5-7: every profession has "a villager of that profession". The log keeps its 37
        # villagers and both job blocks; only the mason's TRADE line is taken out.
        log = "\n".join(line for line in build_log().splitlines() if "TRADE mason" not in line)
        lines, failures = town_report.judge(log, TRADES, YARD)
        self.assertEqual(len(failures), 1)
        self.assertIn("mason", failures[0])
        self.assertIn("villager", failures[0])
        self.assertIn("  villagers: 37", lines)


class TablesTest(unittest.TestCase):
    def test_the_generator_lists_thirteen_professions_and_a_yard(self):
        self.assertEqual(len(town_report.trade_names()), 13)
        self.assertIn(("the world spawn is clear", "yard_spawn_clear"), town_report.yard_tests())


if __name__ == "__main__":
    unittest.main()
