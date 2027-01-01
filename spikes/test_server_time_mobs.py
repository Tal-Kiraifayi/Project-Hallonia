"""Tests for server_time_mobs: the judging of server-time step 3 (200 mobs near one companion, with the hunting rule and
without it), on ticks made up here. Every expected value is worked out by hand from the rules in the script's
documentation and the story S0.5.4, never from running the script. Each test names its rule.

    python test_server_time_mobs.py

Nothing here is a real measurement.
"""
import math
import pathlib
import sys
import unittest

sys.path.insert(0, str(pathlib.Path(__file__).parent))
import server_time_mobs as sm  # noqa: E402

TICKS = 20
GOOD_CLOCK = (10.0, 15.0, 5.0)


def rows(job, block, side, ticks=TICKS, whole=lambda t: 5.0, **bad):
    """The rows of one sound block; a keyword in `bad` replaces that column (a value or a function of the tick)."""
    out = []
    for tick in range(1, ticks + 1):
        def col(name, default):
            value = bad.get(name, default)
            return value(tick) if callable(value) else value
        rule = side == 'rule'
        out.append('\t'.join(str(x) for x in (
            job, 'mobs200', block, side, tick, 500000, '' if col('whole', whole(tick)) is None else col('whole', whole(tick)),
            col('aged', 1), col('opponent', 1 if rule else 0), 0, 0, 0, 0, 0, col('mobs', 200), col('carrying', 200 if rule else 0),
            col('targeting', (200 if tick > 2 else 0) if rule else 0), col('companion', 1), 1000, 0)))
    return out


def job_text(platform=None, job=1, sides=('rule', 'norule'), rehearsal=True, done=True, clock=GOOD_CLOCK, faults=(), ticks=TICKS,
             follow=35.0, spawned=200, commit='abc123', per_block=None, order=None):
    lines = ['# job\t%d' % job, '# commit\t%s' % commit] + (['# platform\t%s' % platform] if platform else [])
    lines += ['# step\t3', '# rehearsal\t%s' % str(rehearsal).lower(),
             '# scenes\tmobs200', '# block order\t%s' % ','.join(order or sides), '# block ticks\t%d' % ticks]
    if clock:
        lines.append('# clock test\t%s\t%s\t%s' % clock)
    for kind, text in faults:
        lines.append('# fault\t%s\t%s' % (kind, text))
    for number, side in enumerate(sides, start=1):
        lines += (per_block or {}).get(number) or rows(job, number, side, ticks)
        lines.append('# mobs\tmobs200\t%d\t%s\t%d\t%.1f' % (number, side, spawned, follow))
    if done is not None:
        lines.append('# done\t%s' % str(done).lower())
    return '\n'.join(lines)


def problems(text, rehearsal=True):
    job = sm.parse_job(text)
    return sm.job_problems(job, rehearsal)


class Numbers(unittest.TestCase):
    def test_percentile_95_rank_is_ceiling_of_95_percent(self):
        # Rule: the value at rank 0.95 times the count, rounded up, from the lowest.
        self.assertEqual(sm.percentile_95(list(range(1, 101))), 95)
        self.assertEqual(sm.percentile_95(list(range(1, 6001))), 5700)
        self.assertEqual(sm.percentile_95(list(range(1, 21))), 19)
        self.assertEqual(sm.percentile_95(list(range(1, 22))), 20)   # 19.95 rounds up to 20
        self.assertEqual(sm.percentile_95([7.0]), 7.0)

    def test_percentile_ignores_the_order_given(self):
        self.assertEqual(sm.percentile_95([5, 1, 4, 2, 3] * 4), 5)

    def test_spread_is_range_and_sample_standard_deviation(self):
        # 1 2 3 4: mean 2.5, squares 2.25+0.25+0.25+2.25 = 5, over n-1 = 3.
        found = sm.spread([1.0, 2.0, 3.0, 4.0])
        self.assertEqual((found.low, found.high), (1.0, 4.0))
        self.assertAlmostEqual(found.stdev, math.sqrt(5 / 3))

    def test_spread_of_one_value_has_no_deviation(self):
        self.assertIsNone(sm.spread([2.0]).stdev)

    def test_block_figures_mean_p95_longest_slow(self):
        parsed = sm.parse_job(job_text(per_block={1: rows(1, 1, 'rule', whole=lambda t: float(t)),
                                                   2: rows(1, 2, 'norule')}))
        mean, p95, longest, slow = sm.block_figures(sm.blocks_of(parsed)[1])
        self.assertEqual((mean, p95, longest, slow), (10.5, 19.0, 20.0, 0))

    def test_ticks_over_50_ms_are_counted(self):
        parsed = sm.parse_job(job_text(per_block={1: rows(1, 1, 'rule', whole=lambda t: 51.0 if t < 4 else 5.0),
                                                   2: rows(1, 2, 'norule')}))
        self.assertEqual(sm.block_figures(sm.blocks_of(parsed)[1])[3], 3)


class SoundRun(unittest.TestCase):
    def test_a_sound_job_has_no_problem(self):
        self.assertEqual(problems(job_text()), [])

    def test_report_prints_figures_of_each_side(self):
        # rule whole = tick (mean 10.5, p95 19), norule whole = 2 (mean 2, p95 2); difference 8.5 and 17.
        text = job_text(per_block={1: rows(1, 1, 'rule', whole=lambda t: float(t)),
                                   2: rows(1, 2, 'norule', whole=lambda t: 2.0)})
        out, found = sm.report({1: sm.parse_job(text)}, True)
        self.assertEqual(found, [])
        self.assertIn('| rule | 1 | 20 | 10.5000 | 19.0000 |', out)
        self.assertIn('| norule | 1 | 20 | 2.0000 | 2.0000 |', out)
        self.assertIn('mean +8.5000 ms, 95th percentile +17.0000 ms', out)
        self.assertIn('No pass line', out)

    def test_counted_order_for_job_1_is_rule_norule_norule_rule(self):
        # Step 1's rule: odd jobs run with, without, without, with; "with" is "rule".
        job = sm.parse_job(job_text(job=1, rehearsal=False, ticks=sm.BLOCK_TICKS,
                                    sides=('rule', 'norule', 'norule', 'rule'), per_block={
                                        n: rows(1, n, s, sm.BLOCK_TICKS) for n, s in
                                        enumerate(('rule', 'norule', 'norule', 'rule'), 1)}))
        self.assertEqual(sm.expected_order(job), ('rule', 'norule', 'norule', 'rule'))
        self.assertEqual(sm.job_problems(job, False), [])

    def test_counted_order_for_job_6_is_the_same_as_job_1_and_job_5_the_reverse(self):
        # Jobs 5 to 8 run the other way round (design, section 5): job 5 is norule first, job 6 rule first.
        five = sm.parse_job(job_text(job=5, rehearsal=False))
        six = sm.parse_job(job_text(job=6, rehearsal=False))
        self.assertEqual(sm.expected_order(five)[0], 'norule')
        self.assertEqual(sm.expected_order(six)[0], 'rule')


class Guards(unittest.TestCase):
    def has(self, found, text):
        self.assertTrue(any(text in p for p in found), found)

    def test_fewer_than_200_mobs_in_one_tick_is_invalid(self):
        bad = rows(1, 1, 'rule', mobs=lambda t: 199 if t == 7 else 200)
        found = problems(job_text(per_block={1: bad}))
        self.has(found, 'fewer than 200 mobs alive and within reach in 1 tick(s), the first at tick 7')

    def test_companion_gone_is_invalid_on_the_plain_side_too(self):
        bad = rows(1, 2, 'norule', companion=lambda t: 0 if t > 15 else 1)
        self.has(problems(job_text(per_block={2: bad})), 'the companion dead or gone in 5 tick(s), the first at tick 16')

    def test_body_that_did_not_age_is_invalid(self):
        bad = rows(1, 1, 'rule', aged=lambda t: 0 if t == 3 else 1)
        self.has(problems(job_text(per_block={1: bad})), 'the body did not grow one tick older')

    def test_rule_side_needs_all_200_to_carry_the_rule(self):
        bad = rows(1, 1, 'rule', carrying=199)
        self.has(problems(job_text(per_block={1: bad})), 'not all 200 mobs carry the rule')

    def test_plain_side_must_carry_the_rule_in_no_mob(self):
        bad = rows(1, 2, 'norule', carrying=lambda t: 1 if t == 5 else 0)
        self.has(problems(job_text(per_block={2: bad})), 'a mob carries the rule in 1 tick(s)')

    def test_plain_side_must_have_no_target(self):
        bad = rows(1, 2, 'norule', targeting=lambda t: 1 if t == 9 else 0)
        self.has(problems(job_text(per_block={2: bad})), 'has the companion\'s body as target in 1 tick(s)')

    def test_rule_side_where_no_mob_ever_targets_is_invalid(self):
        bad = rows(1, 1, 'rule', targeting=0)
        self.has(problems(job_text(per_block={1: bad})), 'not 200')

    def test_rule_side_median_of_targets_is_judged_on_both_sides_of_the_limit(self):
        # 20 ticks; the median of an even count is the mean of the 10th and 11th lowest.
        # Ticks 1-9 at 0 and 10-20 at 200: 10th and 11th lowest are 200 -> median 200, valid.
        ok = rows(1, 1, 'rule', targeting=lambda t: 0 if t <= 9 else 200)
        self.assertEqual(problems(job_text(per_block={1: ok})), [])
        # Ticks 1-10 at 0 and 11-20 at 200: 10th lowest 0, 11th 200 -> median 100, invalid, lowest 0.
        low = rows(1, 1, 'rule', targeting=lambda t: 0 if t <= 10 else 200)
        found = problems(job_text(per_block={1: low}))
        self.has(found, 'median of the mobs that have the body as target is 100.0, not 200')
        self.has(found, 'the lowest is 0')

    def test_one_target_for_one_tick_no_longer_passes(self):
        bad = rows(1, 1, 'rule', targeting=lambda t: 1 if t == 5 else 0)
        self.has(problems(job_text(per_block={1: bad})), 'not 200')

    def test_files_from_two_commits_are_refused(self):
        a = sm.parse_job(job_text(job=1, commit='aaa'))
        b = sm.parse_job(job_text(job=2, commit='bbb', sides=('norule', 'rule')))
        out, found = sm.report({1: a, 2: b}, True)
        self.has(found, '2 different commits')
        self.assertIn('INVALID', out)

    def test_files_from_one_commit_are_not_refused_for_it(self):
        a = sm.parse_job(job_text(job=1, commit='aaa'))
        self.assertFalse(any('commits' in p for p in sm.report({1: a}, True)[1]))

    def test_block_table_has_own_time_and_collection_ms_per_block(self):
        # own_ns is 500000 in every row: 0.5 ms. gc_ms is 0 in every row here: 0 ms of collection.
        text = job_text(per_block={1: rows(1, 1, 'rule', whole=lambda t: float(t)), 2: rows(1, 2, 'norule')})
        out = sm.report({1: sm.parse_job(text)}, True)[0]
        self.assertIn('| 1 | 1 | rule | 10.5000 | 19.0000 | 20.0000 | 0 | 0 | 200.0 | 0 | 0.5000 | 0 |', out)

    def test_collection_ms_is_last_tick_less_first_tick(self):
        def make(tick, gc):
            return sm.Row(1, 'mobs200', 1, 'rule', tick, 0.5, 5.0, 1, 0, 0, 0, 0, 0, gc, 200, 200, 200, 1, 0.0, 0.0)
        self.assertEqual(sm.collection_ms([make(1, 40), make(2, 55), make(3, 70)]), 30)

    def test_missing_tick_is_invalid(self):
        bad = rows(1, 1, 'rule')[:-1]
        self.has(problems(job_text(per_block={1: bad})), 'ticks missing, doubled or out of range')

    def test_missing_whole_tick_time_is_invalid(self):
        bad = rows(1, 1, 'rule', whole=lambda t: None if t == 4 else 5.0)
        self.has(problems(job_text(per_block={1: bad})), 'a time that is missing')

    def test_unfinished_file_is_invalid(self):
        self.has(problems(job_text(done=None)), 'does not end with "done true"')
        self.has(problems(job_text(done=False)), 'does not end with "done true"')

    def test_fault_line_is_invalid(self):
        self.has(problems(job_text(faults=[('scene mobs200 1', 'putAt did not succeed')])), 'putAt did not succeed')

    def test_failed_clock_test_is_invalid(self):
        self.has(problems(job_text(clock=(10.0, 12.0, 5.0))), 'clock test')

    def test_follow_range_under_reach_is_invalid(self):
        self.has(problems(job_text(follow=16.0)), 'follow range')

    def test_fewer_than_200_made_is_invalid(self):
        self.has(problems(job_text(spawned=199)), '199 mobs were made')

    def test_dirty_commit_is_invalid(self):
        self.has(problems(job_text(commit='abc-dirty')), 'no clean commit')

    def test_counted_block_must_be_6000_ticks(self):
        self.has(problems(job_text(rehearsal=False), rehearsal=False), 'a block of 20 ticks')

    def test_a_lost_job_fails_the_counted_report_and_prints_no_figure(self):
        out, found = sm.report({1: sm.parse_job(job_text(rehearsal=False))}, False)
        self.assertTrue(any('job 2 is lost' in p for p in found))
        self.assertIn('INVALID', out)
        self.assertNotIn('| rule |', out)

    def test_rehearsal_file_is_refused_by_a_counted_judging(self):
        self.has(problems(job_text(), rehearsal=False), 'rehearsal is True')


class Opponent(unittest.TestCase):
    """Rule: on the side "rule" at most 1% of a block's ticks may lack an opponent (NO_OPPONENT_SHARE)."""

    def test_no_opponent_in_a_fifth_of_the_ticks_is_invalid(self):
        text = job_text(ticks=100, per_block={1: rows(1, 1, 'rule', ticks=100, opponent=lambda t: 0 if t > 80 else 1)})
        self.assertTrue(any('no opponent in 20 of 100' in p for p in problems(text)))

    def test_one_tick_in_a_hundred_is_allowed(self):
        text = job_text(ticks=100, per_block={1: rows(1, 1, 'rule', ticks=100, opponent=lambda t: 0 if t == 5 else 1)})
        self.assertFalse(any('no opponent' in p for p in problems(text)))

    def test_no_opponent_in_two_of_a_hundred_ticks_is_invalid(self):
        text = job_text(ticks=100, per_block={1: rows(1, 1, 'rule', ticks=100, opponent=lambda t: 0 if t > 98 else 1)})
        self.assertTrue(any('no opponent in 2 of 100' in p for p in problems(text)))

    def test_the_norule_side_needs_no_opponent(self):
        self.assertFalse(any('no opponent' in p for p in problems(job_text())))

    def test_the_block_table_shows_the_ticks_without_one(self):
        text = job_text(ticks=100, per_block={1: rows(1, 1, 'rule', ticks=100, opponent=lambda t: 0 if t == 1 else 1)})
        out = sm.report({1: sm.parse_job(text)}, True)[0]
        self.assertIn('No opponent (ticks)', out)


class Platforms(unittest.TestCase):
    """One judge reads both platforms' files, and says which, and never mixes them (rule: the whole tick of the two is
    not one measurement, design section 5c)."""

    def report(self, *jobs):
        return sm.report({i: sm.parse_job(text) for i, text in enumerate(jobs, start=1)}, True)

    def test_a_file_with_no_platform_line_is_paper_s(self):
        self.assertEqual(sm.parse_job(job_text()).platform, 'paper')

    def test_the_platform_line_is_read(self):
        self.assertEqual(sm.parse_job(job_text(platform='neoforge')).platform, 'neoforge')

    def test_a_neoforge_file_is_judged_by_the_same_rules_and_named(self):
        out, found = self.report(job_text(platform='neoforge'))
        self.assertEqual(found, [])
        self.assertIn('on NeoForge', out)
        self.assertIn('ServerTickEvent.Pre', out)
        self.assertIn('not comparable', out)

    def test_a_paper_file_is_named_paper(self):
        out, found = self.report(job_text())
        self.assertEqual(found, [])
        self.assertIn('on Paper', out)
        self.assertIn('ServerTickEndEvent', out)

    def test_a_neoforge_file_that_is_not_what_it_claims_is_invalid_as_a_paper_file_is(self):
        text = job_text(platform='neoforge', per_block={1: rows(1, 1, 'rule', mobs=lambda t: 199 if t == 3 else 200)})
        self.has_problem(text, 'fewer than 200 mobs alive')

    def has_problem(self, text, part):
        out, found = self.report(text)
        self.assertTrue(any(part in p for p in found), found)
        self.assertIn('INVALID', out)

    def test_files_of_two_platforms_are_not_judged_together(self):
        out, found = self.report(job_text(platform='neoforge'), job_text(job=2, sides=('norule', 'rule')))
        self.assertTrue(any('2 platforms' in p for p in found), found)
        self.assertIn('INVALID', out)

    def test_an_unknown_platform_is_invalid(self):
        self.has_problem(job_text(platform='fabric'), 'fabric')


if __name__ == '__main__':
    unittest.main()
