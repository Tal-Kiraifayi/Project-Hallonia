"""Tests for server_time_scenes: the judging of the server-time measurement, step 2 (four scenes at 25 companions), on
ticks made up here. The expected values are worked out by hand from the rules of the design
(docs/server-time-measurement-design.md, sections 2 to 4), never from running the script. Each test names its rule.

    python test_server_time_scenes.py

Nothing here is a real measurement.
"""
import io
import contextlib
import os
import pathlib
import sys
import tempfile
import unittest

sys.path.insert(0, str(pathlib.Path(__file__).parent))
import server_time as st  # noqa: E402
import server_time_scenes as sc  # noqa: E402

TICKS = 1200
GOOD_CLOCK = (10.0, 15.0, 5.0)
# The 24 ticks of "No way", written out here a second time, from the design: every owner changes place at tick 1 and
# every 100 ticks (so at 1, 101, ... 1101), all search at once and again 40 ticks later.
SEARCH = [1, 41, 101, 141, 201, 241, 301, 341, 401, 441, 501, 541, 601, 641, 701, 741, 801, 841, 901, 941, 1001, 1041,
          1101, 1141]


def const(value):
    return lambda tick: value


def block_lines(job, scene, block, side, own_ms=const(0.5), whole_ms=const(10.0), ticks=range(1, TICKS + 1), **bad):
    """The rows of one valid block of a scene. A field in `bad` replaces that column (a number or a function of tick)."""
    lines = []
    for tick in ticks:
        def column(name, default):
            value = bad.get(name, default)
            return value(tick) if callable(value) else value
        searching = (25 if tick in SEARCH else 0) if scene == 'noway' and side == 'with' else 0
        stuck = 25 if scene == 'noway' and side == 'with' else 0
        whole = column('whole', whole_ms(tick))
        lines.append('\t'.join(str(x) for x in (
            job, scene, block, side, tick, int(round(own_ms(tick) * 1e6)), '' if whole is None else whole,
            column('aged', 25), column('opponent', 0), column('walking', 0), column('searched', 0),
            column('searching', searching), column('said', 0), 0, column('cows', 25 if scene == 'crowd' else 0),
            column('zombies', 25 if scene == 'fighting' else 0), column('stuck', stuck), column('cells', 0),
            int(round(column('observing', const(0.0)) * 1e6)), int(round(column('damage', const(0.0)) * 1e6)))))
    return lines


def notes(scene, block, side, **over):
    """The notes of one valid block: member lines, the owner's line, the check before tick 1."""
    lines = []
    walked, catch_ups, landed, taken = (over.get(k) for k in ('walked', 'catch_ups', 'landed', 'taken'))
    if scene in ('following', 'fighting') and side == 'with' and not over.get('no_members'):
        for n in range(1, 26):
            lines.append('# member\t%s\t%d\t%d\t%s\t%s\t%s\t%s\t%s' % (
                scene, block, n, 30.0 if walked is None else walked(n), 2 if catch_ups is None else catch_ups(n),
                10 if landed is None else landed(n), 10 if taken is None else taken(n), 12))
        if over.get('extra_member'):
            lines.append(f'# member\t{scene}\t{block}\t1\t30.0\t2\t10\t10\t12')
    if scene == 'following' and 'owner' not in over or scene == 'following' and over['owner'] is not None:
        lines.append(f'# owner\tfollowing\t{block}\t{over.get("owner", 100.0)}')
    if scene in ('following', 'noway') and over.get('route', 12345) is not None:
        lines.append(f'# route\t{scene}\t{block}\t{over.get("route", 12345)}')
    if scene == 'noway':
        if over.get('owner', 0) is not None:
            lines.append(f'# owner\tnoway\t{block}\t{over.get("owner", 36.0)}')
        if side == 'with' and 'pre' not in over:
            lines.append(f'# pre\tnoway\t{block}\t25\t40')
        elif side == 'with' and over['pre'] is not None:
            lines.append(f'# pre\tnoway\t{block}\t{over["pre"][0]}\t{over["pre"][1]}')
    return lines


def job_text(job, clock=GOOD_CLOCK, done=True, faults=(), blocks=None, commit='abc', rehearsal=False, scenes=None,
             **per_block):
    """A whole valid file. `blocks` maps (scene, block no) to {'rows': kwargs for block_lines, 'notes': kwargs for notes}.
    `per_block` is for every block's rows."""
    order = ('with', 'without') if rehearsal else (['with', 'without', 'without', 'with'] if st.abba(job)
                                                   else ['without', 'with', 'with', 'without'])
    lines = [f'# job\t{job}', f'# commit\t{commit}', f'# rehearsal\t{str(rehearsal).lower()}',
             '# scenes\t' + ','.join(scenes or sc.scene_order(job)),
             '# clock test\t' + '\t'.join(str(c) for c in clock)]
    lines += [f'# fault\t{kind}\t{text}' for kind, text in faults]
    for scene in sc.SCENES:
        for number, side in enumerate(order, start=1):
            extra = dict(per_block)
            spec = (blocks or {}).get((scene, number), {})
            extra.update(spec.get('rows', {}))
            lines += block_lines(job, scene, number, side, **extra)
            lines += notes(scene, number, side, **spec.get('notes', {}))
    if done:
        lines.append('# done\ttrue')
    return '\n'.join(lines) + '\n'


def parsed(job, **kw):
    return sc.parse_job(job_text(job, **kw))


def twelve(**kw):
    return {n: parsed(n, **kw) for n in range(1, 13)}


def state(scene, number, **spec):
    job = parsed(1, blocks={(scene, number): spec})
    return sc.judge_blocks(job, scene)[number]


class ScheduleTests(unittest.TestCase):
    def test_the_search_ticks_are_the_24_of_the_design(self):
        self.assertEqual(sorted(sc.SEARCH_TICKS), SEARCH)
        self.assertEqual(len(SEARCH), 24)

    def test_each_job_starts_one_scene_further_on(self):
        self.assertEqual(sc.scene_order(1), ('crowd', 'following', 'fighting', 'noway'))
        self.assertEqual(sc.scene_order(2), ('following', 'fighting', 'noway', 'crowd'))
        self.assertEqual(sc.scene_order(5), ('crowd', 'following', 'fighting', 'noway'))
        self.assertEqual(sc.position_of('noway', 2), 3)

    def test_the_search_tick_is_judged_in_no_way_only(self):
        self.assertEqual(sc.MARKS_OF['noway'], ('typical', 'slow', 'search'))
        for scene in ('crowd', 'following', 'fighting'):
            self.assertEqual(sc.MARKS_OF[scene], ('typical', 'slow'))

    def test_the_marks_are_5_10_and_50_percent_of_a_tick(self):
        self.assertEqual(sc.MARKS, {'typical': 2.5, 'slow': 5.0, 'search': 25.0})


class ValidBlocksTests(unittest.TestCase):
    def test_every_scene_with_its_notes_is_ok(self):
        job = parsed(1)
        for scene in sc.SCENES:
            for number, block in sc.judge_blocks(job, scene).items():
                self.assertEqual(block.state, st.OK, (scene, number, block.reason))


class CrowdTests(unittest.TestCase):
    def test_a_companion_with_a_cow_out_of_range_makes_the_block_invalid(self):
        self.assertEqual(state('crowd', 1, rows={'cows': const(24)}).state, st.INVALID)

    def test_a_target_makes_the_block_invalid(self):
        self.assertEqual(state('crowd', 1, rows={'opponent': const(1)}).state, st.INVALID)

    def test_a_companion_that_walks_is_not_at_rest(self):
        self.assertEqual(state('crowd', 1, rows={'walking': const(1)}).state, st.INVALID)

    def test_a_cow_missing_in_one_tick_only_still_makes_it_invalid(self):
        self.assertEqual(state('crowd', 2, rows={'cows': lambda t: 24 if t == 777 else 25}).state, st.INVALID)

    def test_a_body_that_did_not_age_makes_any_scene_invalid_on_both_sides(self):
        for scene in sc.SCENES:
            for number in (1, 2):
                self.assertEqual(state(scene, number, rows={'aged': const(24)}).state, st.INVALID, (scene, number))


class FollowingTests(unittest.TestCase):
    def test_20_blocks_and_one_catch_up_each_is_enough(self):
        self.assertEqual(state('following', 1, notes={'walked': const(20.0), 'catch_ups': const(1)}).state, st.OK)

    def test_one_companion_under_20_blocks_makes_the_block_invalid(self):
        block = state('following', 1, notes={'walked': lambda n: 19.9 if n == 7 else 30.0})
        self.assertEqual(block.state, st.INVALID)
        self.assertIn('companion 7', block.reason)

    def test_one_companion_that_never_caught_up_makes_the_block_invalid(self):
        self.assertEqual(state('following', 1, notes={'catch_ups': lambda n: 0 if n == 25 else 2}).state, st.INVALID)

    def test_notes_that_do_not_name_all_25_make_the_block_invalid(self):
        self.assertEqual(state('following', 1, notes={'no_members': True}).state, st.INVALID)

    def test_the_owner_who_did_not_walk_makes_both_sides_invalid(self):
        self.assertEqual(state('following', 1, notes={'owner': 19.0}).state, st.INVALID)
        self.assertEqual(state('following', 2, notes={'owner': 19.0}).state, st.INVALID)
        self.assertEqual(state('following', 2, notes={'owner': None}).state, st.INVALID)

    def test_the_side_without_is_not_asked_what_follows_from_our_ticks(self):
        self.assertEqual(state('following', 2).state, st.OK)


class FightingTests(unittest.TestCase):
    def test_5_blows_each_way_are_enough(self):
        self.assertEqual(state('fighting', 1, notes={'landed': const(5), 'taken': const(5)}).state, st.OK)

    def test_4_blows_landed_by_one_make_the_block_invalid(self):
        self.assertEqual(state('fighting', 1, notes={'landed': lambda n: 4 if n == 3 else 9}).state, st.INVALID)

    def test_4_blows_taken_by_one_make_the_block_invalid(self):
        self.assertEqual(state('fighting', 1, notes={'taken': lambda n: 4 if n == 3 else 9}).state, st.INVALID)

    def test_a_zombie_fewer_makes_both_sides_invalid(self):
        self.assertEqual(state('fighting', 1, rows={'zombies': const(24)}).state, st.INVALID)
        self.assertEqual(state('fighting', 2, rows={'zombies': const(24)}).state, st.INVALID)

    def test_the_side_without_is_not_asked_for_blows(self):
        self.assertEqual(state('fighting', 2).state, st.OK)


class NoWayTests(unittest.TestCase):
    def test_all_search_in_the_24_ticks_and_in_no_other_is_ok(self):
        self.assertEqual(state('noway', 1).state, st.OK)

    def test_a_search_in_another_tick_makes_the_block_invalid(self):
        searching = lambda t: 25 if t in SEARCH or t == 2 else 0  # noqa: E731
        self.assertEqual(state('noway', 1, rows={'searching': searching}).state, st.INVALID)

    def test_one_companion_searching_alone_in_another_tick_makes_it_invalid(self):
        searching = lambda t: 25 if t in SEARCH else (1 if t == 500 else 0)  # noqa: E731
        self.assertEqual(state('noway', 1, rows={'searching': searching}).state, st.INVALID)

    def test_a_search_tick_without_all_25_makes_the_block_invalid(self):
        searching = lambda t: 24 if t == 1141 else (25 if t in SEARCH else 0)  # noqa: E731
        self.assertEqual(state('noway', 1, rows={'searching': searching}).state, st.INVALID)

    def test_23_search_ticks_make_the_block_invalid(self):
        searching = lambda t: 25 if t in SEARCH and t != 41 else 0  # noqa: E731
        self.assertEqual(state('noway', 1, rows={'searching': searching}).state, st.INVALID)

    def test_a_companion_with_a_way_in_one_tick_makes_the_block_invalid(self):
        self.assertEqual(state('noway', 1, rows={'stuck': lambda t: 24 if t == 600 else 25}).state, st.INVALID)

    def test_the_check_before_tick_1_asks_25_and_40_ticks(self):
        self.assertEqual(state('noway', 1, notes={'pre': (25, 40)}).state, st.OK)
        self.assertEqual(state('noway', 1, notes={'pre': (25, 39)}).state, st.INVALID)
        self.assertEqual(state('noway', 1, notes={'pre': (24, 90)}).state, st.INVALID)
        self.assertEqual(state('noway', 1, notes={'pre': None}).state, st.INVALID)

    def test_an_owner_who_moved_other_than_12_times_3_blocks_makes_both_sides_invalid(self):
        self.assertEqual(state('noway', 1, notes={'owner': 33.0}).state, st.INVALID)
        self.assertEqual(state('noway', 2, notes={'owner': 33.0}).state, st.INVALID)

    def test_the_side_without_never_searches_and_is_not_asked_to(self):
        self.assertEqual(state('noway', 2).state, st.OK)


class FaultAndMissingTests(unittest.TestCase):
    def test_a_fault_line_for_the_block_makes_it_invalid_and_names_it(self):
        job = parsed(1, faults=[('scene fighting 3', 'putAt did not succeed')])
        blocks = sc.judge_blocks(job, 'fighting')
        self.assertEqual(blocks[3].state, st.INVALID)
        self.assertEqual(blocks[3].reason, 'putAt did not succeed')
        self.assertEqual(blocks[1].state, st.OK)

    def test_a_missing_tick_is_missing_not_ok(self):
        rows = {'ticks': [t for t in range(1, TICKS + 1) if t != 600]}
        self.assertEqual(state('crowd', 1, rows=rows).state, st.MISSING)

    def test_a_tick_without_a_whole_time_is_missing(self):
        self.assertEqual(state('crowd', 1, rows={'whole': lambda t: None if t == 5 else 10.0}).state, st.MISSING)

    def test_a_missing_tick_is_not_hidden_by_a_fault_on_the_same_block(self):
        job = parsed(1, faults=[('scene crowd 1', 'x')], blocks={('crowd', 1): {'rows': {'ticks': range(1, 1200)}}})
        self.assertEqual(sc.judge_blocks(job, 'crowd')[1].state, st.MISSING)

    def test_a_job_with_a_missing_block_gives_no_verdict_at_question_1(self):
        jobs = twelve()
        jobs[4] = jobs[4]._replace(rows=[r for r in jobs[4].rows if not (r.scene == 'crowd' and r.block == 1)])
        result = sc.verdict(jobs)
        self.assertEqual((result.code, result.question), (st.NO_VERDICT, 1))

    def test_scenes_in_an_order_other_than_the_jobs_give_no_verdict(self):
        jobs = twelve()
        jobs[2] = parsed(2, scenes=sc.scene_order(1))
        self.assertEqual(sc.verdict(jobs).question, 1)


class ValueTests(unittest.TestCase):
    def value(self, job=1, scene='crowd', **kw):
        return sc.scene_value(parsed(job, **kw), scene)

    def test_typical_tick_is_with_less_without_in_each_half_then_the_mean(self):
        # Job 1 runs with, without, without, with. 10.5 - 10.0 = 0.5 and 10.7 - 10.0 = 0.7; the mean is 0.6.
        whole = {1: 10.5, 2: 10.0, 3: 10.0, 4: 10.7}
        blocks = {('crowd', n): {'rows': {'whole_ms': const(w)}} for n, w in whole.items()}
        self.assertAlmostEqual(self.value(blocks=blocks).typical, 0.6)

    def test_an_even_job_has_the_reverse_order(self):
        # Job 2 runs without, with, with, without: halves (2 - 1) and (3 - 4): 11.0 - 10.0 = 1.0 and 12.0 - 10.0 = 2.0.
        whole = {1: 10.0, 2: 11.0, 3: 12.0, 4: 10.0}
        blocks = {('crowd', n): {'rows': {'whole_ms': const(w)}} for n, w in whole.items()}
        self.assertAlmostEqual(self.value(job=2, blocks=blocks).typical, 1.5)

    def test_drift_is_the_first_without_less_the_second_with_its_sign(self):
        whole = {1: 10.0, 2: 10.0, 3: 10.3, 4: 10.0}
        blocks = {('crowd', n): {'rows': {'whole_ms': const(w)}} for n, w in whole.items()}
        value = self.value(blocks=blocks)
        self.assertAlmostEqual(value.drift, -0.3)
        self.assertAlmostEqual(value.drift_abs, 0.3)

    def test_slow_tick_is_the_99th_percentile_of_both_with_blocks_rank_2376_of_2400(self):
        # Of 2,400 ticks rank 2,376 counts from the lowest: 24 slow ticks are above it, 25 are not.
        def slow(count):
            return {('crowd', 1): {'rows': {'own_ms': lambda t: 9.0 if t <= count else 0.5}}}
        self.assertAlmostEqual(self.value(blocks=slow(24)).slow, 0.5)
        self.assertAlmostEqual(self.value(blocks=slow(25)).slow, 9.0)

    def test_slow_tick_leaves_out_the_ticks_in_which_all_search_and_the_search_tick_is_their_median(self):
        # In "No way" the 48 ticks in the two with blocks in which all 25 search take 30 ms; the other 2,352 take 0.5.
        job = parsed(1, blocks={('noway', n): {'rows': {'own_ms': lambda t: 30.0 if t in SEARCH else 0.5}}
                                for n in (1, 4)})
        value = sc.scene_value(job, 'noway')
        self.assertAlmostEqual(value.slow, 0.5)
        self.assertAlmostEqual(value.search, 30.0)

    def test_the_search_tick_is_none_in_the_other_scenes(self):
        for scene in ('crowd', 'following', 'fighting'):
            self.assertIsNone(sc.scene_value(parsed(1), scene).search)

    def test_a_scene_with_an_invalid_block_has_no_value(self):
        self.assertIsNone(self.value(blocks={('crowd', 3): {'rows': {'cows': const(0)}}}))

    def test_the_cost_for_each_companion_is_the_typical_tick_over_25(self):
        whole = {1: 11.0, 2: 10.0, 3: 10.0, 4: 11.0}
        blocks = {('crowd', n): {'rows': {'whole_ms': const(w)}} for n, w in whole.items()}
        self.assertAlmostEqual(self.value(blocks=blocks).per_companion, 1.0 / 25)


class VerdictTests(unittest.TestCase):
    def jobs(self, own_by_scene=None, whole_with=10.5):
        """Twelve jobs: with blocks' whole tick 10.5 and without 10.0 (typical 0.5 ms), own time 0.5, search 20."""
        own_by_scene = own_by_scene or {}
        jobs = {}
        for n in range(1, 13):
            blocks = {}
            for scene in sc.SCENES:
                for number in range(1, 5):
                    with_block = (number in (1, 4)) == st.abba(n)
                    own = own_by_scene.get(scene, const(0.5))
                    if scene == 'noway':
                        own = own_by_scene.get(scene, lambda t: 20.0 if t in SEARCH else 0.5)
                    blocks[(scene, number)] = {'rows': {'own_ms': own,
                                                        'whole_ms': const(whole_with if with_block else 10.0)}}
            jobs[n] = parsed(n, blocks=blocks)
        return jobs

    def test_within_when_every_mark_of_every_scene_is_within(self):
        result = sc.verdict(self.jobs())
        self.assertEqual(result.code, st.WITHIN, result.text)

    def test_the_search_tick_over_its_mark_is_over(self):
        # 30 ms in the 48 search ticks of every job: the whole interval is above 25 ms.
        result = sc.verdict(self.jobs({'noway': lambda t: 30.0 if t in SEARCH else 0.5}))
        self.assertEqual(result.code, st.OVER)
        self.assertIn('No way, search tick', result.text)

    def test_a_search_tick_of_exactly_the_mark_is_within(self):
        result = sc.verdict(self.jobs({'noway': lambda t: 25.0 if t in SEARCH else 0.5}))
        self.assertEqual(result.code, st.WITHIN)

    def test_a_slow_tick_of_exactly_5_ms_is_within_and_just_over_is_over(self):
        self.assertEqual(sc.verdict(self.jobs({'following': const(5.0)})).code, st.WITHIN)
        self.assertEqual(sc.verdict(self.jobs({'following': const(5.01)})).code, st.OVER)

    def test_the_typical_tick_over_2_5_ms_in_one_scene_is_over(self):
        jobs = self.jobs()
        for n in jobs:
            blocks = {('fighting', k): {'rows': {'whole_ms': const(13.0 if (k in (1, 4)) == st.abba(n) else 10.0)}}
                      for k in range(1, 5)}
            jobs[n] = parsed(n, blocks=blocks)
        self.assertEqual(sc.verdict(jobs).code, st.OVER)

    def test_an_interval_that_holds_the_mark_is_inconclusive(self):
        jobs = self.jobs()
        for n in jobs:
            wide = 13.0 if n % 2 else 10.5   # typical 3.0 in half of the jobs, 0.5 in the other half
            blocks = {('crowd', k): {'rows': {'whole_ms': const(wide if (k in (1, 4)) == st.abba(n) else 10.0)}}
                      for k in range(1, 5)}
            jobs[n] = parsed(n, blocks=blocks)
        self.assertEqual(sc.verdict(jobs).code, st.INCONCLUSIVE)

    def test_a_scene_invalid_in_four_jobs_leaves_eight_values_and_no_verdict(self):
        jobs = self.jobs()
        for n in (1, 2, 3, 4):
            jobs[n] = parsed(n, blocks={('crowd', 1): {'rows': {'cows': const(0)}}})
        result = sc.verdict(jobs)
        self.assertEqual((result.code, result.question), (st.NO_VERDICT, 2))

    def test_a_set_up_fault_in_three_jobs_is_unrelated_to_speed_and_leaves_nine_values_and_a_verdict(self):
        jobs = self.jobs()
        for n in (1, 2, 3):
            jobs[n] = parsed(n, faults=[('scene crowd 1', 'putAt did not succeed'),
                                        ('scene crowd 2', 'not in its intended cell: 4,5 for cell 3')])
        self.assertEqual(sc.verdict(jobs).code, st.WITHIN)

    def test_three_slow_jobs_that_lost_body_ticks_leave_nine_fast_ones_and_no_verdict(self):
        # Complete timings, 24 of 25 bodies aged: not shown unrelated to speed, so no verdict although nine are valid.
        jobs = self.jobs()
        for n in (1, 2, 3):
            jobs[n] = parsed(n, blocks={('crowd', 1): {'rows': {'aged': const(24), 'whole_ms': const(40.0)}}})
        result = sc.verdict(jobs)
        self.assertEqual((result.code, result.question), (st.NO_VERDICT, 2))
        self.assertIn('not shown unrelated to speed', result.text)

    def test_a_set_up_fault_that_also_lost_ticks_is_not_unrelated_to_speed(self):
        jobs = self.jobs()
        for n in (1, 2, 3):
            jobs[n] = parsed(n, faults=[('scene crowd 1', 'putAt did not succeed')],
                             blocks={('crowd', 1): {'rows': {'aged': const(24)}}})
        result = sc.verdict(jobs)
        self.assertEqual((result.code, result.question), (st.NO_VERDICT, 2))
        block = sc.judge_blocks(jobs[1], 'crowd')[1]
        self.assertFalse(block.unrelated)
        self.assertIn('putAt did not succeed', block.reason)
        self.assertIn('24 of 25 bodies', block.reason)

    def test_two_listed_set_up_faults_alone_are_unrelated(self):
        job = parsed(1, faults=[('scene crowd 1', 'putAt did not succeed'),
                                ('scene crowd 1', 'not in its intended cell: 1,2 for cell 3')])
        block = sc.judge_blocks(job, 'crowd')[1]
        self.assertEqual((block.state, block.unrelated), (st.INVALID, True))

    def test_a_tick_that_threw_in_three_jobs_leaves_no_verdict(self):
        jobs = self.jobs()
        for n in (1, 2, 3):
            jobs[n] = parsed(n, faults=[('scene fighting 2', 'tick threw java.lang.IllegalStateException')])
        result = sc.verdict(jobs)
        self.assertEqual((result.code, result.question), (st.NO_VERDICT, 2))

    def test_a_scene_rule_not_met_in_three_jobs_leaves_no_verdict_too(self):
        jobs = self.jobs()
        for n in (1, 2, 3):
            jobs[n] = parsed(n, blocks={('following', 1): {'notes': {'catch_ups': const(0)}}})
        self.assertEqual(sc.verdict(jobs).code, st.NO_VERDICT)

    def test_over_in_one_scene_wins_over_no_verdict_in_another(self):
        # Following has a slow tick of 6 ms in all twelve jobs (over the mark of 5); Crowd is invalid in four jobs.
        jobs = {}
        for n in range(1, 13):
            blocks = {('following', k): {'rows': {'own_ms': const(6.0)}} for k in range(1, 5)}
            if n <= 4:
                blocks[('crowd', 1)] = {'rows': {'cows': const(0)}}
            jobs[n] = parsed(n, blocks=blocks)
        self.assertEqual(sc.verdict(jobs).code, st.OVER)

    def test_no_verdict_outranks_inconclusive(self):
        jobs = {}
        for n in range(1, 13):
            wide = 13.0 if n % 2 else 10.5   # Following: typical 3.0 in half of the jobs, 0.5 in the rest: inconclusive
            blocks = {('following', k): {'rows': {'whole_ms': const(wide if (k in (1, 4)) == st.abba(n) else 10.0)}}
                      for k in range(1, 5)}
            if n <= 4:
                blocks[('crowd', 1)] = {'rows': {'cows': const(0)}}
            jobs[n] = parsed(n, blocks=blocks)
        result = sc.verdict(jobs)
        self.assertEqual((result.code, result.question), (st.NO_VERDICT, 2))

    def test_a_lost_job_gives_no_verdict(self):
        jobs = self.jobs()
        jobs[5] = None
        self.assertEqual(sc.verdict(jobs).question, 2)
        jobs[5] = parsed(5, done=False)
        self.assertEqual(sc.verdict(jobs).code, st.NO_VERDICT)

    def test_a_clock_that_failed_gives_no_verdict_at_question_1(self):
        jobs = self.jobs()
        jobs[3] = parsed(3, clock=(10.0, 13.0, 3.0))
        self.assertEqual((sc.verdict(jobs).code, sc.verdict(jobs).question), (st.NO_VERDICT, 1))

    def test_drift_beyond_half_a_millisecond_gives_no_verdict(self):
        jobs = self.jobs()
        for n in jobs:
            # Block 3 is the second "without" in the jobs that run with, without, without, with, and a "with" block
            # in the others: drift of -0.7 ms in six jobs of twelve and none in the rest.
            blocks = {('crowd', k): {'rows': {'whole_ms': const(10.7 if k == 3 else 10.0)}} for k in range(1, 5)}
            jobs[n] = parsed(n, blocks=blocks)
        result = sc.verdict(jobs)
        self.assertEqual((result.code, result.question), (st.NO_VERDICT, 3))

    def test_jobs_from_two_builds_give_no_verdict(self):
        jobs = self.jobs()
        jobs[2] = parsed(2, commit='other')
        self.assertEqual(sc.verdict(jobs).question, 1)

    def test_the_report_names_each_scene_and_its_marks(self):
        jobs = self.jobs()
        text = sc.report(jobs, sc.verdict(jobs))
        for words in ('VERDICT: within', 'Crowd: valid in 12', 'No way: valid in 12', 'search tick:', 'every start:',
                      'blocks that are not valid, and why:', 'no split'):
            self.assertIn(words, text)


class CellsTests(unittest.TestCase):
    def job_with_cells(self, per_search):
        def cells(t):
            return per_search * 25 if t in SEARCH else 0
        return parsed(1, blocks={('noway', n): {'rows': {'cells': cells}} for n in (1, 4)})

    def test_cells_in_the_calculated_range_are_not_flagged(self):
        self.assertNotIn('OUTSIDE', sc.cells_line({1: self.job_with_cells(1900)}))

    def test_cells_outside_the_calculated_range_are_flagged_and_not_judged(self):
        job = self.job_with_cells(900)
        self.assertIn('OUTSIDE', sc.cells_line({1: job}))
        self.assertEqual(sc.judge_blocks(job, 'noway')[1].state, st.OK)


class ObservingTests(unittest.TestCase):
    def jobs(self, with_ms, without_ms, slow_ms):
        jobs = {}
        for n in range(1, 13):
            blocks = {}
            for k in range(1, 5):
                is_with = (k in (1, 4)) == st.abba(n)
                blocks[('following', k)] = {'rows': {'own_ms': const(slow_ms),
                                                     'observing': const(with_ms if is_with else without_ms)}}
            jobs[n] = parsed(n, blocks=blocks)
        return jobs

    def test_the_median_and_99th_percentile_are_shown_for_each_scene_and_side(self):
        jobs = self.jobs(0.4, 0.1, 0.5)
        self.assertEqual(sc.observing(jobs, 'following', 'with'), (0.4, 0.4))
        self.assertEqual(sc.observing(jobs, 'following', 'without'), (0.1, 0.1))
        text = sc.report(jobs, sc.verdict(jobs))
        self.assertIn('Following, with: median 0.4000 ms, 99th percentile 0.4000 ms', text)
        self.assertIn('Following, without: median 0.1000 ms', text)

    def test_a_mark_over_by_less_than_the_difference_is_said_in_a_line_and_the_verdict_stays(self):
        # Slow tick 5.2 ms against 5: over by 0.2; the sides differ by 0.4 - 0.1 = 0.3.
        jobs = self.jobs(0.4, 0.1, 5.2)
        text = sc.report(jobs, sc.verdict(jobs))
        self.assertEqual(sc.verdict(jobs).code, st.OVER)
        self.assertIn('Following, slow tick: over by 0.2000 ms, less than the observing', text)

    def test_a_mark_over_by_more_than_the_difference_has_no_such_line(self):
        jobs = self.jobs(0.4, 0.1, 5.5)
        self.assertNotIn('less than the observing', sc.report(jobs, sc.verdict(jobs)))


class SoundValueTests(unittest.TestCase):
    def test_a_time_that_is_not_a_number_or_infinite_or_negative_makes_the_block_missing(self):
        for bad in (float('nan'), float('inf'), -1.0):
            self.assertEqual(state('crowd', 1, rows={'whole': const(bad)}).state, st.MISSING, bad)
        self.assertEqual(state('crowd', 1, rows={'own_ms': const(-0.5)}).state, st.MISSING)
        self.assertEqual(state('crowd', 1, rows={'observing': const(-0.5)}).state, st.MISSING)
        self.assertEqual(state('crowd', 1, rows={'damage': const(-0.5)}).state, st.MISSING)

    def test_a_walked_distance_that_is_not_a_number_makes_following_invalid(self):
        self.assertEqual(state('following', 1, notes={'walked': const(float('nan'))}).state, st.INVALID)
        self.assertEqual(state('following', 1, notes={'walked': const(float('inf')) if False else const(-5.0)}).state,
                         st.INVALID)

    def test_an_owner_distance_that_is_not_a_number_makes_the_block_invalid(self):
        self.assertEqual(state('following', 1, notes={'owner': float('nan')}).state, st.INVALID)
        self.assertEqual(state('noway', 1, notes={'owner': float('nan')}).state, st.INVALID)
        self.assertEqual(state('noway', 1, notes={'owner': float('inf')}).state, st.INVALID)

    def test_a_companion_named_twice_or_not_at_all_makes_the_block_invalid(self):
        self.assertEqual(state('fighting', 1, notes={'extra_member': True}).state, st.INVALID)
        self.assertEqual(state('following', 1, notes={'extra_member': True}).state, st.INVALID)
        self.assertEqual(state('fighting', 1, notes={'no_members': True}).state, st.INVALID)


class InputChecksTests(unittest.TestCase):
    def test_a_row_without_its_observing_or_damage_time_is_refused_not_read_as_zero(self):
        text = job_text(1)
        short = '\n'.join('\t'.join(line.split('\t')[:18]) if line and not line.startswith('#') else line
                          for line in text.split('\n'))
        job = sc.parse_job(short)
        self.assertEqual(sc.judge_blocks(job, 'crowd')[1].state, st.MISSING)
        no_damage = '\n'.join('\t'.join(line.split('\t')[:19]) if line and not line.startswith('#') else line
                              for line in text.split('\n'))
        self.assertEqual(sc.judge_blocks(sc.parse_job(no_damage), 'crowd')[1].state, st.MISSING)

    def test_clock_readings_that_are_negative_or_not_numbers_give_no_verdict_at_question_1(self):
        for clock in ((-1.0, 4.0, 5.0), (10.0, float('nan'), 5.0), (10.0, 15.0, -5.0), (10.0, float('inf'), 5.0)):
            jobs = {n: parsed(n) for n in range(1, 13)}
            jobs[3] = parsed(3, clock=clock)
            result = sc.verdict(jobs)
            self.assertEqual((result.code, result.question), (st.NO_VERDICT, 1), clock)

    def test_the_clock_test_of_step_1_refuses_a_negative_reading_too(self):
        self.assertFalse(st.clock_test_passes(-1.0, 4.0, 5.0))
        self.assertFalse(st.clock_test_passes(-1.0, 4.0))
        self.assertTrue(st.clock_test_passes(10.0, 15.0, 5.0))


class DoubledLineTests(unittest.TestCase):
    def doubled(self, scene, line):
        text = job_text(1) + line
        job = sc.parse_job(text)
        return sc.judge_blocks(job, scene)

    def test_a_line_written_twice_makes_its_block_invalid(self):
        self.assertEqual(self.doubled('following', '# owner\tfollowing\t1\t100.0\n')[1].state, st.INVALID)
        self.assertEqual(self.doubled('following', '# route\tfollowing\t1\t12345\n')[1].state, st.INVALID)
        self.assertEqual(self.doubled('noway', '# pre\tnoway\t1\t25\t40\n')[1].state, st.INVALID)
        self.assertIn('written twice', self.doubled('noway', '# pre\tnoway\t1\t25\t40\n')[1].reason)

    def test_the_blocks_without_a_doubled_line_stay_ok(self):
        self.assertEqual(self.doubled('following', '# owner\tfollowing\t1\t100.0\n')[2].state, st.OK)


class RouteTests(unittest.TestCase):
    def test_an_owner_route_that_differs_between_blocks_makes_that_block_invalid(self):
        job = parsed(1, blocks={('following', 3): {'notes': {'route': 999}}})
        blocks = sc.judge_blocks(job, 'following')
        self.assertEqual(blocks[3].state, st.INVALID)
        self.assertIn('route differs', blocks[3].reason)
        self.assertEqual(blocks[1].state, st.OK)

    def test_a_route_not_written_down_makes_following_and_no_way_invalid(self):
        self.assertEqual(state('following', 2, notes={'route': None}).state, st.INVALID)
        self.assertEqual(state('noway', 2, notes={'route': None}).state, st.INVALID)


class BlowsAndDamageTests(unittest.TestCase):
    def test_blows_taken_are_judged_and_attempts_are_only_read(self):
        # Attempts (12 in the notes) are not what is judged: 4 blows taken fail whatever the attempts were.
        self.assertEqual(state('fighting', 1, notes={'taken': const(4)}).state, st.INVALID)
        job = parsed(1)
        self.assertEqual(dict(job.members[('fighting', 1)])[3].attempts, 12)

    def test_the_time_of_counting_blows_is_read_and_shown_on_its_own(self):
        jobs = {1: parsed(1, blocks={('fighting', n): {'rows': {'damage': const(0.25)}} for n in range(1, 5)})}
        self.assertEqual(sc.observing(jobs, 'fighting', 'with', damage=True), (0.25, 0.25))
        self.assertEqual(sc.observing(jobs, 'fighting', 'with'), (0.0, 0.0))
        self.assertIn('counting blows (booked to the tick it happened in', sc.report(jobs, sc.verdict(jobs)))

    def test_attempts_are_printed_beside_the_blows_taken(self):
        jobs = {1: parsed(1)}
        text = sc.report(jobs, sc.verdict(jobs))
        self.assertIn('taken median 10.0, least 10; attempts (cancelled ones too, never judged) median 12.0', text)


class CellsSourceTests(unittest.TestCase):
    def test_the_steering_text_the_cells_are_read_from_is_still_there(self):
        # The Java reads the cells from the reason text ("looking at N cells"); if the core's wording changes, the
        # cells column silently reads 0. This notice fails first. A getter in core is a separate decision.
        source = pathlib.Path(__file__).parent.parent / 'core' / 'src' / 'main' / 'java' / 'dev' / 'hallonia' \
            / 'spike' / 'core' / 'WayRound.java'
        self.assertEqual(source.read_text(encoding='utf-8').count('after looking at %d cells'), 2)


class RehearsalTests(unittest.TestCase):
    def run_main(self, text, *flags):
        with tempfile.TemporaryDirectory() as folder:
            path = os.path.join(folder, 'job.tsv')
            with open(path, 'w', encoding='utf-8') as handle:
                handle.write(text)
            out, err = io.StringIO(), io.StringIO()
            with contextlib.redirect_stdout(out), contextlib.redirect_stderr(err):
                code = sc.main(list(flags) + [path])
            return code, out.getvalue()

    def test_a_rehearsal_with_every_scene_as_claimed_exits_0_and_gives_no_verdict(self):
        code, text = self.run_main(job_text(1, rehearsal=True), '--rehearsal')
        self.assertEqual(code, 0, text)
        self.assertNotIn('VERDICT', text)
        self.assertIn('every scene was what it claims', text)

    def test_a_rehearsal_with_a_scene_that_is_not_as_claimed_exits_1(self):
        code, text = self.run_main(job_text(1, rehearsal=True, blocks={('fighting', 1): {'notes': {
            'landed': const(0)}}}), '--rehearsal')
        self.assertEqual(code, 1)
        self.assertIn('Fighting, block 1 (with): invalid', text)

    def test_a_rehearsal_file_is_refused_without_the_flag_and_a_counted_one_with_it(self):
        self.assertEqual(self.run_main(job_text(1, rehearsal=True))[0], 2)
        self.assertEqual(self.run_main(job_text(1), '--rehearsal')[0], 2)

    def test_a_rehearsal_that_failed_its_clock_exits_1(self):
        code, text = self.run_main(job_text(1, rehearsal=True, clock=(10.0, 13.0, 3.0)), '--rehearsal')
        self.assertEqual(code, 1)
        self.assertIn('clock', text)

    def test_a_counted_run_with_no_verdict_exits_3(self):
        self.assertEqual(self.run_main(job_text(1, clock=(10.0, 13.0, 3.0)))[0], 3)


class ParseTests(unittest.TestCase):
    def test_a_row_is_read_by_its_columns(self):
        job = parsed(3)
        row = next(r for r in job.rows if r.scene == 'crowd' and r.block == 1 and r.tick == 5)
        self.assertEqual((row.job, row.scene, row.side, row.aged, row.cows, row.zombies, row.stuck),
                         (3, 'crowd', 'with', 25, 25, 0, 0))
        self.assertAlmostEqual(row.own_ms, 0.5)

    def test_the_notes_are_kept_apart_from_the_rows(self):
        job = parsed(1)
        self.assertEqual(dict(job.members[('following', 1)])[25], sc.Member(30.0, 2, 10, 10, 12))
        self.assertEqual(job.routes[('noway', 1)], 12345)
        self.assertEqual(job.owners[('noway', 1)], 36.0)
        self.assertEqual(job.pres[('noway', 1)], (25, 40))
        self.assertEqual(job.scenes, sc.scene_order(1))
        self.assertFalse(job.rehearsal)


if __name__ == '__main__':
    unittest.main()
