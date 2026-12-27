"""Tests for server_time: the verdict of the server-time measurement, step 1 (companions at rest, on Paper), on
ticks made up here. The expected values are worked out by hand from the rules of the design (pull request #429,
sections 2 to 5), never from running the script. Each test names the rule it holds.

    python test_server_time.py

Nothing here is a real measurement.
"""
import pathlib
import sys
import unittest
from unittest import mock

sys.path.insert(0, str(pathlib.Path(__file__).parent))
import server_time as st  # noqa: E402  (the path line above has to come first)


def setUpModule():
    # Most tests look at count 25 alone; the tests of completeness ask for all four (FULL_COUNTS).
    st.REQUIRED_COUNTS = (25,)


def tearDownModule():
    st.REQUIRED_COUNTS = st.BASE_COUNTS

TICKS = 600
ORDER_ODD = ['with', 'without', 'without', 'with']
ORDER_EVEN = ['without', 'with', 'with', 'without']
GOOD_CLOCK = (10.0, 15.0, 5.0)


def const(value):
    return lambda tick: value


def block_lines(job, count, block, side, own_ms=const(0.5), whole_ms=const(10.0), ticks=range(1, TICKS + 1), **bad):
    """The rows of one block. A field in `bad` replaces that column for every tick (a number, or a function of tick)."""
    lines = []
    for tick in ticks:
        def column(name, default):
            value = bad.get(name, default)
            return value(tick) if callable(value) else value
        whole = column('whole', whole_ms(tick))
        lines.append('\t'.join(str(x) for x in (
            job, count, block, side, tick, int(round(own_ms(tick) * 1e6)), '' if whole is None else whole,
            column('aged', count), column('opponent', 0), column('walking', 0), column('searched', 0),
            column('searching', 0), column('said', 0), 0)))
    return lines


def job_text(job, counts=(25,), clock=GOOD_CLOCK, done=True, faults=(), blocks=None, order=None, commit='abc',
             **per_block):
    """A whole file. `blocks` maps (count, block no) to extra keyword arguments for that block's rows; `per_block` is
    for every block. By default each block's own time is 0.5 ms and its whole tick 10 ms."""
    order = order or (ORDER_ODD if st.abba(job) else ORDER_EVEN)
    lines = [f'# job\t{job}', f'# commit\t{commit}', '# clock test\t' + '\t'.join(str(c) for c in clock)]
    lines += [f'# fault\t{kind}\t{text}' for kind, text in faults]
    for count in counts:
        for number, side in enumerate(order, start=1):
            extra = dict(per_block)
            extra.update((blocks or {}).get((count, number), {}))
            lines += block_lines(job, count, number, side, **extra)
    if done:
        lines.append('# done\ttrue')
    return '\n'.join(lines) + '\n'


def parsed(job, **kw):
    return st.parse_job(job_text(job, **kw))


def whole_by_side(with_ms, without_ms):
    """whole_ms for a block, by its side, so that a job's blocks differ as a test needs."""
    return with_ms, without_ms


_WHOLE = {}


def whole_jobs():
    """Twelve complete jobs with all four counts, parsed once and shared: a test changes them with `_replace`."""
    if not _WHOLE:
        _WHOLE.update({n: st.parse_job(job_text(n, counts=st.BASE_COUNTS)) for n in range(1, 13)})
    return dict(_WHOLE)


def twelve(**kw):
    return {n: parsed(n, **kw) for n in range(1, 13)}


class RankTests(unittest.TestCase):
    def test_median_of_odd_and_even(self):
        # Rule: median is the middle value, or the mean of the two middle ones.
        self.assertEqual(st.median([3.0, 1.0, 2.0]), 2.0)
        self.assertEqual(st.median([4.0, 1.0, 2.0, 3.0]), 2.5)

    def test_p99_rank_is_ceiling_of_0_99_n_from_the_lowest(self):
        # Rule (section 4): rank 0.99 times the counted ticks, rounded up, counted from the lowest.
        # n=100: rank 99 -> the 99th lowest (98). n=101: ceil(99.99)=100 -> 100th lowest. n=600: ceil(594)=594.
        self.assertEqual(st.percentile_99(list(range(1, 101))), 99)
        self.assertEqual(st.percentile_99(list(range(1, 102))), 100)
        self.assertEqual(st.percentile_99(list(range(600, 0, -1))), 594)
        self.assertEqual(st.percentile_99([7]), 7)

    def test_interval_of_12_is_third_lowest_to_third_highest(self):
        # Rule: twelve values -> 3rd lowest and 3rd highest.
        values = list(range(12, 0, -1))
        self.assertEqual(st.interval(values), (3, 10))

    def test_interval_of_9_to_11_is_second_lowest_to_second_highest(self):
        # Rule: nine to eleven values -> 2nd lowest to 2nd highest.
        self.assertEqual(st.interval(list(range(11, 0, -1))), (2, 10))
        self.assertEqual(st.interval(list(range(1, 11))), (2, 9))
        self.assertEqual(st.interval(list(range(1, 10))), (2, 8))

    def test_interval_below_9_values_is_none(self):
        # Rule: with fewer than nine values there is no interval, and none is made up.
        self.assertIsNone(st.interval(list(range(1, 9))))
        self.assertIsNone(st.interval([]))


class ValueTests(unittest.TestCase):
    def blocks_of(self, job_number, **kw):
        job = parsed(job_number, **kw)
        return st.judge_blocks(job, 25)

    def test_typical_tick_is_with_less_without_per_half_then_mean(self):
        # Rule (section 4, Typical tick): median of each block; "with" less "without" in each half; mean of the halves.
        # Odd job: blocks with, without | without, with. Whole ticks: with 12 and 13, without 10 and 9.
        # Half 1: 12 - 10 = 2. Half 2: 13 - 9 = 4. Mean 3.
        whole = {1: const(12.0), 2: const(10.0), 3: const(9.0), 4: const(13.0)}
        blocks = {(25, n): {'whole_ms': whole[n]} for n in whole}
        value = st.job_value(parsed(1, blocks=blocks), 25)
        self.assertAlmostEqual(value.typical, 3.0)

    def test_typical_tick_uses_the_median_not_the_mean(self):
        # Rule: the median. One huge tick in a "with" block must not move it: values 10 except tick 5 = 500.
        blocks = {(25, 1): {'whole_ms': lambda t: 500.0 if t == 5 else 11.0}}
        value = st.job_value(parsed(1, blocks=blocks), 25)
        # with blocks 1 and 4: 11 and 10; without 10 and 10 -> deltas 1 and 0, mean 0.5
        self.assertAlmostEqual(value.typical, 0.5)

    def test_even_job_has_the_reverse_order(self):
        # Rule: half of the jobs run without, with, with, without. Half 1 = blocks 1 (without) and 2 (with).
        # Block whole ticks: 1: 10, 2: 14, 3: 15, 4: 10 -> half 1: 14 - 10 = 4; half 2: 15 - 10 = 5; mean 4.5.
        whole = {1: 10.0, 2: 14.0, 3: 15.0, 4: 10.0}
        blocks = {(25, n): {'whole_ms': const(whole[n])} for n in whole}
        value = st.job_value(parsed(2, blocks=blocks), 25)
        self.assertAlmostEqual(value.typical, 4.5)

    def test_slow_tick_is_p99_of_own_time_in_both_with_blocks(self):
        # Rule: 99th percentile of the ticks of both "with" blocks (own time). Each with block: 594 ticks of 1 ms
        # and 6 of 9 ms. Pooled 1200 ticks, rank ceil(1188) = 1188: the 1188th lowest = 1 ms (1188 ones are the
        # lowest 1188 of the 1188 ones). Make 13 of 9 ms per block instead: pooled 26 slow, 1174 ones;
        # rank 1188 > 1174 -> 9 ms.
        own = lambda t: 9.0 if t <= 13 else 1.0
        blocks = {(25, 1): {'own_ms': own}, (25, 4): {'own_ms': own}}
        value = st.job_value(parsed(1, blocks=blocks), 25)
        self.assertAlmostEqual(value.slow, 9.0)
        # and 6 slow ticks per block: pooled 12 slow, 1188 ones -> rank 1188 is a 1 ms tick
        own6 = lambda t: 9.0 if t <= 6 else 1.0
        blocks = {(25, 1): {'own_ms': own6}, (25, 4): {'own_ms': own6}}
        self.assertAlmostEqual(st.job_value(parsed(1, blocks=blocks), 25).slow, 1.0)

    def test_slow_tick_leaves_out_the_ticks_in_which_all_search(self):
        # Rule: "without the ticks in which all search". 30 ticks per with block of 40 ms where all 25 search.
        own = lambda t: 40.0 if t <= 30 else 1.0
        searching = lambda t: 25 if t <= 30 else 0
        blocks = {(25, n): {'own_ms': own, 'searching': searching} for n in (1, 4)}
        job = parsed(1, blocks=blocks)
        value = st.job_value(job, 25, check_at_rest=False)
        self.assertAlmostEqual(value.slow, 1.0)

    def test_search_tick_is_the_median_of_the_ticks_in_which_all_search(self):
        # Rule: only the ticks of both "with" blocks in which all N search; median. Own times 10, 20, 30 in 3 such
        # ticks of one block and 40, 50, 60 in the other: sorted 10..60 -> median 35. All other ticks 1 ms.
        def own_a(t):
            return {1: 10.0, 2: 20.0, 3: 30.0}.get(t, 1.0)

        def own_b(t):
            return {1: 40.0, 2: 50.0, 3: 60.0}.get(t, 1.0)

        def searching(t):
            return 25 if t <= 3 else 0
        blocks = {(25, 1): {'own_ms': own_a, 'searching': searching},
                  (25, 4): {'own_ms': own_b, 'searching': searching}}
        value = st.job_value(parsed(1, blocks=blocks), 25, check_at_rest=False)
        self.assertAlmostEqual(value.search, 35.0)

    def test_search_tick_is_none_without_such_ticks(self):
        # Rule: no tick in which all search -> the search tick does not apply.
        self.assertIsNone(st.job_value(parsed(1), 25).search)

    def test_drift_is_first_without_less_second_without_with_its_sign(self):
        # Rule: median of the first "without" block less that of the second. Odd job: blocks 2 and 3 are without.
        # 10 - 12 = -2; the unsigned value is 2.
        blocks = {(25, 2): {'whole_ms': const(10.0)}, (25, 3): {'whole_ms': const(12.0)}}
        value = st.job_value(parsed(1, blocks=blocks), 25)
        self.assertAlmostEqual(value.drift, -2.0)
        self.assertAlmostEqual(value.drift_abs, 2.0)

    def test_drift_in_an_even_job_uses_its_own_without_blocks(self):
        # Even job: without are blocks 1 and 4. 13 - 10 = +3.
        blocks = {(25, 1): {'whole_ms': const(13.0)}, (25, 4): {'whole_ms': const(10.0)}}
        value = st.job_value(parsed(2, blocks=blocks), 25)
        self.assertAlmostEqual(value.drift, 3.0)

    def test_mean_own_time_is_the_mean_of_the_two_with_blocks_means(self):
        # Rule (coordinator's addition): all own time of a "with" block over its ticks; mean of the two blocks.
        # Block 1: 599 ticks of 1 ms and one of 601 ms -> mean (599 + 601)/600 = 2 ms. Block 4: 4 ms. Mean 3 ms.
        own1 = lambda t: 601.0 if t == 1 else 1.0
        blocks = {(25, 1): {'own_ms': own1}, (25, 4): {'own_ms': const(4.0)}}
        value = st.job_value(parsed(1, blocks=blocks), 25)
        self.assertAlmostEqual(value.mean_own, 3.0)

    def test_p99_of_the_whole_tick_is_with_less_without(self):
        # Rule (coordinator's addition): 99th percentile of the whole tick, with less without. With blocks: 1,188 of
        # 10 ms and 12 of 30 ms pooled; rank 1188 -> 10 ms. Raise to 13 slow ticks per block (26): rank 1188 > 1174
        # -> 30. Without blocks: all 10 -> 10. Delta 20.
        whole_with = lambda t: 30.0 if t <= 13 else 10.0
        blocks = {(25, 1): {'whole_ms': whole_with}, (25, 4): {'whole_ms': whole_with}}
        value = st.job_value(parsed(1, blocks=blocks), 25)
        self.assertAlmostEqual(value.p99_whole, 20.0)

    def test_cost_for_each_companion_is_the_paired_sum_over_the_count(self):
        # Rule: the paired sum (with less without, whole ticks) divided by the count, not single timings.
        # Count 25: with 12.5, without 10 -> typical 2.5 -> 0.1 per companion.
        blocks = {(25, n): {'whole_ms': const(12.5 if n in (1, 4) else 10.0)} for n in range(1, 5)}
        value = st.job_value(parsed(1, blocks=blocks), 25)
        self.assertAlmostEqual(value.per_companion, 0.1)


class BlockValidityTests(unittest.TestCase):
    def status(self, **bad):
        job = parsed(1, blocks={(25, 1): bad})
        return st.judge_blocks(job, 25)[1]

    def test_a_good_block_is_ok(self):
        self.assertEqual(self.status().state, st.OK)

    def test_a_missing_tick_is_missing_not_ok(self):
        # Rule: "every measured tick is counted": a gap in 1..600 is a missing tick.
        job = parsed(1, blocks={(25, 1): {'ticks': [t for t in range(1, TICKS + 1) if t != 300]}})
        self.assertEqual(st.judge_blocks(job, 25)[1].state, st.MISSING)

    def test_a_tick_with_no_whole_time_is_missing(self):
        # Rule: the scheduler's tick is matched to the end event by number; no match is a missing tick.
        self.assertEqual(self.status(whole=lambda t: None if t == 10 else 10.0).state, st.MISSING)

    def test_fewer_than_600_ticks_is_missing(self):
        job = parsed(1, blocks={(25, 1): {'ticks': range(1, 500)}})
        self.assertEqual(st.judge_blocks(job, 25)[1].state, st.MISSING)

    def test_a_body_that_did_not_age_makes_the_block_invalid(self):
        # Rule: all bodies grew older in each tick; 24 of 25 in one tick is invalid, not quiet.
        self.assertEqual(self.status(aged=lambda t: 24 if t == 7 else 25).state, st.INVALID)

    def test_an_opponent_makes_the_block_invalid(self):
        self.assertEqual(self.status(opponent=lambda t: 1 if t == 3 else 0).state, st.INVALID)

    def test_a_walking_body_makes_the_block_invalid(self):
        self.assertEqual(self.status(walking=lambda t: 1 if t == 3 else 0).state, st.INVALID)

    def test_a_search_makes_the_block_invalid(self):
        self.assertEqual(self.status(searched=lambda t: 1 if t == 3 else 0).state, st.INVALID)

    def test_a_line_said_makes_the_block_invalid(self):
        # Rule: no line said (a meal or a job would say one).
        self.assertEqual(self.status(said=lambda t: 1 if t == 600 else 0).state, st.INVALID)

    def test_a_fault_line_for_the_block_makes_it_invalid(self):
        # Rule: a body that was never made, a put that failed, cells that are not the intended ones: the Java part
        # writes "# fault body <count> <block> text"; the block has no value and is not "perhaps too slow".
        text = job_text(1) + '# fault\tbody 25 1\tputAt refused\n'
        job = st.parse_job(text)
        self.assertEqual(st.judge_blocks(job, 25)[1].state, st.INVALID)

    def test_an_invalid_block_gives_no_job_value(self):
        job = parsed(1, blocks={(25, 2): {'opponent': 1}})
        self.assertIsNone(st.job_value(job, 25))


class CompletenessTests(unittest.TestCase):
    """Design, section 5 and section 4 row 1: completeness is the first question, before any fault is read."""

    def setUp(self):
        patcher = mock.patch.object(st, 'REQUIRED_COUNTS', st.BASE_COUNTS)
        patcher.start()
        self.addCleanup(patcher.stop)
        self.jobs = whole_jobs()

    def assertNoVerdictAtQuestion1(self, jobs, words=''):
        result = st.verdict(jobs)
        self.assertEqual((result.code, result.question), (st.NO_VERDICT, 1), result.text)
        self.assertIn(words, result.text)

    def change(self, number, rows=None, **fields):
        job = self.jobs[number]
        self.jobs[number] = job._replace(rows=job.rows if rows is None else rows, **fields)

    def test_twelve_whole_jobs_give_a_verdict(self):
        self.assertEqual(st.verdict(self.jobs).code, st.WITHIN)

    def test_a_missing_tick_gives_no_verdict(self):
        rows = [r for r in self.jobs[1].rows if not (r.count == 25 and r.block == 1 and r.tick == 300)]
        self.change(1, rows)
        self.assertNoVerdictAtQuestion1(self.jobs)

    def test_a_missing_tick_is_not_hidden_by_a_body_fault_on_the_same_block(self):
        # Shown with the finding of review 751: one missing tick plus "# fault body 25 1" gave "within".
        rows = [r for r in self.jobs[1].rows if not (r.count == 25 and r.block == 1 and r.tick == 300)]
        self.change(1, rows, faults=[('body 25 1', 'not in its cell')])
        self.assertNoVerdictAtQuestion1(self.jobs)
        self.assertEqual(st.judge_blocks(self.jobs[1], 25)[1].state, st.MISSING)

    def test_a_count_with_no_rows_at_all_gives_no_verdict(self):
        # Review 751: all 2400 rows of count 100 taken out of job 1 gave "within": the counts were read from the rows.
        rows = [r for r in self.jobs[1].rows if r.count != 100]
        self.assertEqual(len(self.jobs[1].rows) - len(rows), 2400)
        self.change(1, rows)
        self.assertNoVerdictAtQuestion1(self.jobs, 'count 100')

    def test_a_block_with_no_rows_gives_no_verdict(self):
        self.change(1, [r for r in self.jobs[1].rows if not (r.count == 50 and r.block == 3)])
        self.assertNoVerdictAtQuestion1(self.jobs, 'count 50, block 3')

    def test_ticks_relabelled_to_the_other_side_give_no_verdict(self):
        # Review 752: only the first row's side was read; ticks 2 to 600 of block 1 relabelled still gave "within".
        rows = [r._replace(side='without') if (r.count == 25 and r.block == 1 and r.tick >= 2) else r
                for r in self.jobs[1].rows]
        self.change(1, rows)
        self.assertNoVerdictAtQuestion1(self.jobs)
        self.assertIsNone(st.job_value(self.jobs[1], 25))

    def test_a_row_of_another_job_gives_no_verdict(self):
        rows = [r._replace(job=2) if (r.count == 25 and r.block == 1 and r.tick == 5) else r
                for r in self.jobs[1].rows]
        self.change(1, rows)
        self.assertNoVerdictAtQuestion1(self.jobs)

    def test_a_row_of_a_count_that_is_not_in_the_schedule_gives_no_verdict(self):
        rows = list(self.jobs[1].rows)
        rows.append(rows[0]._replace(count=7))
        self.change(1, rows)
        self.assertNoVerdictAtQuestion1(self.jobs, 'not in the schedule')

    def test_a_doubled_tick_gives_no_verdict(self):
        rows = list(self.jobs[1].rows)
        rows.append(next(r for r in rows if r.count == 25 and r.block == 1 and r.tick == 7))
        self.change(1, rows)
        self.assertNoVerdictAtQuestion1(self.jobs)

    def test_a_time_that_is_not_finite_gives_no_verdict(self):
        for bad in (float('nan'), float('inf')):
            for column in ('whole_ms', 'own_ms'):
                rows = [r._replace(**{column: bad}) if (r.count == 25 and r.block == 2 and r.tick == 9) else r
                        for r in self.jobs[1].rows]
                jobs = dict(self.jobs)
                jobs[1] = self.jobs[1]._replace(rows=rows)
                self.assertNoVerdictAtQuestion1(jobs)

    def test_jobs_from_two_builds_give_no_verdict(self):
        self.change(2, commit='def')
        self.assertNoVerdictAtQuestion1(self.jobs, 'builds')

    def test_a_file_with_no_commit_or_a_dirty_one_gives_no_verdict(self):
        for commit in ('', 'abc-dirty', 'unknown'):
            jobs = {n: job._replace(commit=commit) for n, job in self.jobs.items()}
            self.assertNoVerdictAtQuestion1(jobs, 'commit')

    def test_the_older_two_value_clock_gives_no_verdict(self):
        # The real run writes the timed wait too.
        self.change(4, clock=(10.0, 15.0))
        self.assertNoVerdictAtQuestion1(self.jobs, 'timed wait')

    def test_an_unfinished_job_is_not_asked_for_completeness(self):
        # A lost job is question 2's, not question 1's.
        self.change(5, [], done=False)
        result = st.verdict(self.jobs)
        self.assertEqual((result.code, result.question), (st.NO_VERDICT, 2))


class ScheduleTests(unittest.TestCase):
    def test_jobs_5_to_8_have_the_other_order_and_the_rest_the_plain_parity(self):
        # Rule (design, section 5, step 5): odd jobs ABBA, even BAAB, but jobs 5 to 8 the reverse.
        self.assertEqual([st.abba(n) for n in range(1, 13)],
                         [True, False, True, False, False, True, False, True, True, False, True, False])

    def test_six_jobs_of_each_order(self):
        self.assertEqual(sum(st.abba(n) for n in range(1, 13)), 6)

    def test_every_position_of_25_gets_both_orders(self):
        # Count 25 sits at position 2, 1, 4, 3 in jobs 1 to 4 and again in 5 to 12; each position needs both orders.
        positions = {}
        for n in range(1, 13):
            positions.setdefault(st.position_of(25, n), set()).add(st.abba(n))
        self.assertEqual(sorted(positions), [1, 2, 3, 4])
        for position, orders in positions.items():
            self.assertEqual(orders, {True, False}, position)

    def test_the_positions_by_job(self):
        # Rule (section 5 step 4): job 1 runs 1, 25, 50, 100; job 2 runs 25, 50, 100, 1; job 3 runs 50, 100, 1, 25.
        self.assertEqual([st.position_of(25, n) for n in (1, 2, 3, 4)], [2, 1, 4, 3])
        self.assertEqual(st.position_of(100, 2), 3)

    def test_the_report_shows_25_by_order_and_by_position(self):
        text = st.report(*self.pair(lambda n: 0.0))
        for word in ('order ABBA: 6 jobs', 'order BAAB: 6 jobs', 'position 1: 3 jobs', 'position 4: 3 jobs',
                     'no split'):
            self.assertIn(word, text)

    def test_a_split_by_order_is_flagged_and_nothing_is_left_out(self):
        # ABBA jobs 1.0 ms slower than BAAB: medians differ by 1.0 > 0.5. The verdict still draws on all 12.
        jobs, result = self.pair(lambda n: 1.0 if st.abba(n) else 0.0)
        text = st.report(jobs, result)
        self.assertIn('SPLIT, flagged for the owner', text)
        self.assertEqual(st.Analysis(25, jobs).valid, 12)

    def test_a_split_by_position_is_flagged(self):
        text = st.report(*self.pair(lambda n: 1.0 if st.position_of(25, n) == 1 else 0.0))
        self.assertIn('SPLIT, flagged for the owner', text)

    def pair(self, effect):
        jobs = {}
        for n in range(1, 13):
            order = ORDER_ODD if st.abba(n) else ORDER_EVEN
            blocks = {(25, i): {'whole_ms': const(10.0 + effect(n) if side == 'with' else 10.0)}
                      for i, side in enumerate(order, start=1)}
            jobs[n] = parsed(n, blocks=blocks)
        return jobs, st.verdict(jobs)

    def test_both_raw_differences_of_a_job_are_kept_unrounded(self):
        # Odd (ABBA) job 1: half 1 = block 1 less block 2, half 2 = block 4 less block 3.
        blocks = {(25, 1): {'whole_ms': const(12.345678901)}, (25, 2): {'whole_ms': const(10.000000001)},
                  (25, 3): {'whole_ms': const(9.1)}, (25, 4): {'whole_ms': const(13.7)}}
        value = st.job_value(parsed(1, blocks=blocks), 25)
        self.assertEqual(value.halves, (12.345678901 - 10.000000001, 13.7 - 9.1))
        jobs = {n: parsed(n) for n in range(1, 13)}
        jobs[1] = parsed(1, blocks=blocks)
        self.assertIn(f'job 1: {12.345678901 - 10.000000001!r} and {13.7 - 9.1!r}', st.report(jobs, st.verdict(jobs)))


class OrderTests(unittest.TestCase):
    def test_a_block_order_that_is_neither_of_the_two_gives_no_value(self):
        # Rule (section 3): the order is with, without, without, with, or the reverse; nothing else is paired.
        text = job_text(1, order=['with', 'with', 'without', 'without'])
        self.assertIsNone(st.job_value(st.parse_job(text), 25))


    def test_the_order_must_be_the_one_of_the_jobs_parity(self):
        # Rule (section 3): odd jobs run with, without, without, with; even jobs the reverse. Each other way round is
        # a job that did not run as planned: no value. Job 1 in the even order, and job 2 in the odd order.
        self.assertIsNone(st.job_value(st.parse_job(job_text(1, order=ORDER_EVEN)), 25))
        self.assertIsNone(st.job_value(st.parse_job(job_text(2, order=ORDER_ODD)), 25))
        self.assertIsNotNone(st.job_value(st.parse_job(job_text(2, order=ORDER_EVEN)), 25))
        # Jobs 5 to 8 have the reverse parity: job 5 runs without, with, with, without.
        self.assertIsNone(st.job_value(st.parse_job(job_text(5, order=ORDER_ODD)), 25))
        self.assertIsNotNone(st.job_value(st.parse_job(job_text(5, order=ORDER_EVEN)), 25))


class JobStatusTests(unittest.TestCase):
    def test_a_missing_file_is_a_job_that_may_have_been_too_slow(self):
        # Rule: a job with no file is lost; the reason is not known -> perhaps too slow.
        self.assertEqual(st.classify_job(None).kind, st.PERHAPS_SLOW)

    def test_a_file_without_done_is_perhaps_too_slow(self):
        # Rule: time or memory ran out, the server stopped, ticks are missing -> perhaps too slow.
        job = st.parse_job(job_text(1, done=False))
        self.assertEqual(st.classify_job(job).kind, st.PERHAPS_SLOW)

    def test_an_unfinished_job_with_a_body_fault_is_still_perhaps_too_slow(self):
        # Rule: body faults never stop a run; only what really ended the job may decide it. Else a job that was too
        # slow could be explained away by a body fault it also had.
        job = st.parse_job(job_text(1, done=False, faults=[('body 25 2', 'not in its cell')]))
        self.assertEqual(st.classify_job(job).kind, st.PERHAPS_SLOW)

    def test_an_unknown_fault_kind_is_perhaps_too_slow(self):
        # Rule: "the reason is not known" counts as perhaps too slow.
        job = st.parse_job(job_text(1, done=False, faults=[('world', 'arenas never ticked')]))
        self.assertEqual(st.classify_job(job).kind, st.PERHAPS_SLOW)

    def test_a_complete_file_is_complete(self):
        self.assertEqual(st.classify_job(parsed(1)).kind, st.COMPLETE)


class VerdictTests(unittest.TestCase):
    def jobs_with_effect(self, effect_for_job, **kw):
        """Twelve jobs whose with blocks are `effect` ms slower than the without (whole tick 10 ms)."""
        jobs = {}
        for n in range(1, 13):
            effect = effect_for_job(n)
            with_ms = 10.0 + effect
            order = ORDER_ODD if st.abba(n) else ORDER_EVEN
            blocks = {(25, i): {'whole_ms': const(with_ms if side == 'with' else 10.0)}
                      for i, side in enumerate(order, start=1)}
            jobs[n] = parsed(n, blocks=blocks, **kw)
        return jobs

    def test_within_when_the_upper_end_is_at_or_below_the_mark(self):
        # Rule 4: effects 1.0 .. 2.2 ms; the 3rd highest is 2.0 (twelve values 1.0 + 0.1 k, k = 0..11: 2.1 is the
        # highest, 2.0 the 2nd, 1.9 the 3rd) -> 1.9 <= 2.5: within.
        jobs = self.jobs_with_effect(lambda n: 1.0 + 0.1 * (n - 1))
        self.assertEqual(st.verdict(jobs).code, st.WITHIN)

    def test_the_upper_end_exactly_at_the_mark_is_within(self):
        jobs = self.jobs_with_effect(lambda n: 2.5)
        self.assertEqual(st.verdict(jobs).code, st.WITHIN)

    def test_over_when_the_lower_end_is_above_the_mark(self):
        # Rule 5: effects 3.0 .. 4.1: the 3rd lowest is 3.2 > 2.5.
        jobs = self.jobs_with_effect(lambda n: 3.0 + 0.1 * (n - 1))
        self.assertEqual(st.verdict(jobs).code, st.OVER)

    def test_inconclusive_when_the_interval_holds_the_mark(self):
        # Rule 5: effects 1.0 .. 4.3 in steps of 0.3: 3rd lowest 1.6 <= 2.5 < 3rd highest 3.7 -> inconclusive.
        jobs = self.jobs_with_effect(lambda n: 1.0 + 0.3 * (n - 1))
        self.assertEqual(st.verdict(jobs).code, st.INCONCLUSIVE)

    def test_the_clock_that_failed_its_test_gives_no_verdict(self):
        # Rule 1: medians must differ by 4.5 to 5.5 ms. 4.4 fails, in one job.
        jobs = self.jobs_with_effect(lambda n: 1.0)
        jobs[5] = parsed(5, clock=(10.0, 14.4, 5.0))
        result = st.verdict(jobs)
        self.assertEqual(result.code, st.NO_VERDICT)
        self.assertEqual(result.question, 1)

    def test_a_job_that_stopped_on_its_clock_test_gives_no_verdict_at_question_1(self):
        # Rule 1: the run stops when its clock test fails; that is a mend, not a lost job.
        jobs = self.jobs_with_effect(lambda n: 1.0)
        jobs[4] = st.parse_job(job_text(4, counts=(), clock=(10.0, 12.0, 5.0), done=False, faults=[('clock', 'x')]))
        result = st.verdict(jobs)
        self.assertEqual((result.code, result.question), (st.NO_VERDICT, 1))

    def test_a_finished_job_with_no_clock_test_gives_no_verdict_at_question_1(self):
        jobs = self.jobs_with_effect(lambda n: 1.0)
        text = ''.join(line for line in job_text(6).splitlines(True) if not line.startswith('# clock test'))
        jobs[6] = st.parse_job(text)
        self.assertEqual(st.verdict(jobs).question, 1)

    def test_the_clock_is_judged_against_the_wait_really_made_when_it_is_timed(self):
        # Rule: a busy wait only overshoots. Timed at 5.9 ms the whole tick must be longer by 5.9, within 0.5: a
        # difference of 5.9 or 6.3 passes (5.9 would fail the plain limits), 5.3 and 6.5 do not.
        self.assertTrue(st.clock_test_passes(1.0, 6.9, 5.4))
        self.assertTrue(st.clock_test_passes(1.0, 6.4, 5.4))
        self.assertFalse(st.clock_test_passes(1.0, 5.8, 5.4))
        self.assertFalse(st.clock_test_passes(1.0, 7.0, 5.4))

    def test_a_wait_that_was_not_five_milliseconds_fails_the_clock_test(self):
        # Rule: the wait itself must be 4.9 to 5.5 ms; 4.89 and 5.6 fail even when the whole tick follows them.
        self.assertFalse(st.clock_test_passes(1.0, 5.8, 4.89))
        self.assertFalse(st.clock_test_passes(1.0, 6.6, 5.6))
        self.assertTrue(st.clock_test_passes(1.0, 6.0, 5.0))
        # A wait of 5 ms less the idle tick's own time can come out a hair under 5.0 (30b: 5.00017 the other way).
        self.assertTrue(st.clock_test_passes(1.0, 5.9995, 4.9995))
        self.assertTrue(st.clock_test_passes(1.0, 5.9, 4.9))
        self.assertTrue(st.clock_test_passes(1.0, 6.5, 5.5))

    def test_the_third_clock_figure_is_read_from_the_file(self):
        text = job_text(1, clock=(1.0, 6.9, 5.4))
        self.assertEqual(st.parse_job(text).clock, (1.0, 6.9, 5.4))

    def test_a_clock_with_a_timed_wait_gives_no_verdict_when_the_tick_does_not_hold_it(self):
        jobs = {n: parsed(n) for n in range(1, 13)}
        jobs[2] = parsed(2, clock=(1.0, 3.0, 5.2))
        self.assertEqual(st.verdict(jobs).question, 1)

    def test_the_clock_test_accepts_its_limits(self):
        # Rule: 4.5 and 5.5 pass, 5.6 does not (differences 4.5, 5.5, 5.6).
        self.assertTrue(st.clock_test_passes(10.0, 14.5))
        self.assertTrue(st.clock_test_passes(10.0, 15.5))
        self.assertFalse(st.clock_test_passes(10.0, 15.6))
        self.assertFalse(st.clock_test_passes(10.0, 14.4))

    def test_a_missing_tick_gives_no_verdict_at_question_1(self):
        # Rule 1: "every measured tick is counted".
        jobs = self.jobs_with_effect(lambda n: 1.0)
        jobs[3] = parsed(3, blocks={(25, 2): {'ticks': [t for t in range(1, 601) if t != 9]}})
        result = st.verdict(jobs)
        self.assertEqual((result.code, result.question), (st.NO_VERDICT, 1))

    def test_a_lost_job_that_may_have_been_too_slow_gives_no_verdict(self):
        # Rule 2: otherwise a slow job would vanish and the fast ones would say within.
        jobs = self.jobs_with_effect(lambda n: 1.0)
        jobs[12] = None
        result = st.verdict(jobs)
        self.assertEqual((result.code, result.question), (st.NO_VERDICT, 2))

    def test_a_finished_job_with_an_invalid_block_leaves_eleven_values(self):
        # Rule 2: a fault that has nothing to do with speed leaves no value for that job's scene; with 11 values the
        # verdict stands.
        jobs = self.jobs_with_effect(lambda n: 1.0)
        jobs[12] = parsed(12, blocks={(25, 3): {'walking': 1}})
        result = st.verdict(jobs)
        self.assertEqual(result.code, st.WITHIN)
        self.assertEqual(result.values_used, 11)

    def test_fewer_than_nine_valid_scenes_give_no_verdict(self):
        # Rule 2: the scene must be valid in nine or more. Four jobs with a walking body: 8 left.
        jobs = self.jobs_with_effect(lambda n: 1.0)
        for n in (1, 2, 3, 4):
            jobs[n] = parsed(n, blocks={(25, 1): {'walking': 1}})
        result = st.verdict(jobs)
        self.assertEqual((result.code, result.question), (st.NO_VERDICT, 2))

    def test_exactly_nine_valid_scenes_stand(self):
        jobs = self.jobs_with_effect(lambda n: 1.0)
        for n in (1, 2, 3):
            jobs[n] = parsed(n, blocks={(25, 1): {'walking': 1}})
        self.assertEqual(st.verdict(jobs).code, st.WITHIN)

    def test_drift_beyond_half_a_millisecond_gives_no_verdict(self):
        # Rule 3: the drift's interval must be within 0.5 ms of 0. Every job drifts +0.8 (first without 10.8,
        # second 10.0 in an even job...). Odd jobs: without are blocks 2 and 3 -> 10.0 - 10.8 = -0.8.
        jobs = {}
        for n in range(1, 13):
            order = ORDER_ODD if st.abba(n) else ORDER_EVEN
            nth_without = [i for i, side in enumerate(order, start=1) if side == 'without']
            blocks = {(25, i): {'whole_ms': const(11.0 if side == 'with' else 10.0)}
                      for i, side in enumerate(order, start=1)}
            blocks[(25, nth_without[1])] = {'whole_ms': const(10.8)}
            jobs[n] = parsed(n, blocks=blocks)
        result = st.verdict(jobs)
        self.assertEqual((result.code, result.question), (st.NO_VERDICT, 3))

    def test_drift_of_exactly_half_a_millisecond_passes(self):
        jobs = {}
        for n in range(1, 13):
            order = ORDER_ODD if st.abba(n) else ORDER_EVEN
            nth_without = [i for i, side in enumerate(order, start=1) if side == 'without']
            blocks = {(25, i): {'whole_ms': const(11.0 if side == 'with' else 10.0)} for i, side in
                      enumerate(order, start=1)}
            blocks[(25, nth_without[1])] = {'whole_ms': const(10.5)}
            jobs[n] = parsed(n, blocks=blocks)
        self.assertNotEqual(st.verdict(jobs).code, st.NO_VERDICT)

    def test_large_drifts_in_opposite_directions_are_reported_unsigned_too(self):
        # Rule: they cancel in a median, so each job's drift is also given without its sign. Half the jobs +2, half -2.
        jobs = {}
        for n in range(1, 13):
            order = ORDER_ODD if st.abba(n) else ORDER_EVEN
            nth_without = [i for i, side in enumerate(order, start=1) if side == 'without']
            blocks = {(25, i): {'whole_ms': const(11.0 if side == 'with' else 10.0)} for i, side in
                      enumerate(order, start=1)}
            blocks[(25, nth_without[0])] = {'whole_ms': const(12.0 if n <= 6 else 8.0)}
            jobs[n] = parsed(n, blocks=blocks)
        report = st.report(jobs, st.verdict(jobs))
        self.assertIn('drift, unsigned', report)
        self.assertAlmostEqual(st.analyse(jobs)[25].drift_abs_interval[0], 2.0)

    def test_the_questions_are_read_in_order(self):
        # Rule: the order 1 to 5. A failed clock (1) and a lost job (2) at once: the answer is question 1.
        jobs = self.jobs_with_effect(lambda n: 1.0)
        jobs[5] = parsed(5, clock=(10.0, 20.0, 5.0))
        jobs[12] = None
        self.assertEqual(st.verdict(jobs).question, 1)


class ReportTests(unittest.TestCase):
    def test_the_report_gives_each_count_its_figures_and_every_start(self):
        with mock.patch.object(st, 'REQUIRED_COUNTS', st.BASE_COUNTS):
            jobs = whole_jobs()
            text = st.report(jobs, st.verdict(jobs))
        for word in ('typical tick', 'slow tick', 'per companion', 'mean own time', 'p99 whole tick', 'drift',
                     'without us', 'job 1', 'job 12'):
            self.assertIn(word, text)
        for count in (1, 25, 50, 100):
            self.assertIn(f'count {count}', text)

    def test_what_the_server_used_without_us_is_the_median_of_the_without_ticks(self):
        # Whole tick 10 ms in every without block -> 10.0 ms.
        jobs = {n: parsed(n) for n in range(1, 13)}
        self.assertAlmostEqual(st.analyse(jobs)[25].without_us, 10.0)

    def test_the_report_names_a_no_value_job_with_its_reason(self):
        jobs = {n: parsed(n) for n in range(1, 13)}
        jobs[7] = None
        self.assertIn('job 7: no file', st.report(jobs, st.verdict(jobs)))


class ReportContentTests(unittest.TestCase):
    def test_the_report_says_why_a_block_is_invalid(self):
        jobs = {n: parsed(n) for n in range(1, 13)}
        jobs[3] = parsed(3, blocks={(25, 2): {'walking': lambda t: 1 if t == 40 else 0}})
        text = st.report(jobs, st.verdict(jobs))
        self.assertIn('job 3, count 25, block 2: invalid: tick 40: not at rest', text)

    def test_the_report_gives_owners_group_size_and_distances_from_the_file(self):
        extra = '# crowd\t25\t1\t25\n# crowd\t100\t4\t25\n# distance\tarenas 96 blocks apart\n'
        jobs = {n: parsed(n) for n in range(1, 13)}
        jobs[1] = st.parse_job(extra + job_text(1))
        text = st.report(jobs, st.verdict(jobs))
        self.assertIn('count 100: 4 owner(s), group size 25', text)
        self.assertIn('distances: arenas 96 blocks apart', text)


class ParseTests(unittest.TestCase):
    def test_a_row_is_read_by_its_columns(self):
        job = parsed(1)
        row = job.rows[0]
        self.assertEqual((row.job, row.count, row.block, row.side, row.tick), (1, 25, 1, 'with', 1))
        self.assertAlmostEqual(row.own_ms, 0.5)
        self.assertEqual(row.aged, 25)

    def test_header_lines_are_kept_apart_from_rows(self):
        job = parsed(1)
        self.assertEqual(job.number, 1)
        self.assertTrue(job.done)
        self.assertEqual(job.clock, GOOD_CLOCK)


if __name__ == '__main__':
    unittest.main()
