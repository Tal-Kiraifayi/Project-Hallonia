"""Tests for shut_in_cost: the rule of pull request #582 on files made up here. Expected values are worked out by hand
from the rule, never from running the script. One test for each point that fails and each reason not to judge.

    python test_shut_in_cost.py
"""
import contextlib
import io
import pathlib
import re
import sys
import tempfile
import unittest

sys.path.insert(0, str(pathlib.Path(__file__).parent))
import shut_in_cost as sc  # noqa: E402

FULL_NS = 4_000_000
# Every scene just holds its point, or well within it: what a KEEP looks like.
GOOD = {'closed_box': 0.25, 'walled_cell': 0.1, 'goal_in_air': 0.1, 'fence_pen': 0.1, 'large_shut_in': 1.25,
        'long_way': 1.25, 'uneven': 1.0, 'open_way': 1.05}
CAME_OUT = {'closed_box': ['NO_ROUTE', 0, 1496, 'NO_ROUTE', 0, 527],
            'walled_cell': ['OUT_OF_BUDGET', 0, 2000, 'NO_ROUTE', 0, 393],
            'goal_in_air': ['OUT_OF_BUDGET', 0, 2000, 'NO_ROUTE', 0, 384],
            'fence_pen': ['OUT_OF_BUDGET', 0, 2000, 'NO_ROUTE', 0, 409],
            'large_shut_in': ['OUT_OF_BUDGET', 0, 2000, 'OUT_OF_BUDGET', 0, 2105],
            'long_way': ['FOUND', 46, 565, 'FOUND', 46, 692],
            'uneven': ['FOUND', 26, 204, 'FOUND', 26, 204],
            'open_way': ['FOUND', 18, 46, 'FOUND', 18, 46]}
SCENE, SAMPLE, ORDER, EARLY_NS, NS, SAME, OUTCOME, STEPS, CELLS, EARLY_OUTCOME, EARLY_STEPS, EARLY_CELLS = range(12)


def file_text(job, ratios=None, full_ns=FULL_NS, change=None, done='true', extra=(), **header):
    """A valid file in which each pair of a scene has the ratio given for it; `change` may alter the rows."""
    notes = {'mode': 'shut-in time', 'job': job, 'version': '0.0.1+abc', 'java': '25', 'processor': '4 cores',
             'build': 'b1', 'machine': 'r', 'measured': 'm1', 'run': '7', 'attempt': '1'}
    notes.update(header)
    wanted = {**GOOD, **(ratios or {})}
    rows = [[name, n, 'early-first' if (n + job) % 2 == 0 else 'full-first', round(full_ns * wanted[name]), full_ns, 1]
            + CAME_OUT[name] for n in range(sc.SAMPLES) for name in sc.SCENES]
    if change:
        change(rows)
    return '\n'.join([f'# {k}\t{v}' for k, v in notes.items()] + list(extra)
                     + ['\t'.join(str(c) for c in row) for row in rows] + [f'# done\t{done}'])


def texts(jobs=range(1, 13), **kwargs):
    return [file_text(job, **kwargs) for job in jobs]


def judged(files):
    return sc.judge([sc.parse(t) for t in files])


def rows_of(scene, columns, last_only=False):
    def change(rows):
        found = [r for r in rows if r[SCENE] == scene]
        for row in found[-1:] if last_only else found:
            for column, value in columns.items():
                row[column] = value
    return change


class RuleTests(unittest.TestCase):
    def fails(self, point, scene, files):
        report = judged(files)
        self.assertEqual(report.verdict, sc.NOT_KEPT, report.notes)
        self.assertEqual({p: f for p, f in report.points.items() if f}, {point: [scene]})

    def test_every_limit_just_held_is_kept(self):
        report = judged(texts())
        self.assertEqual((report.verdict, report.jobs), (sc.KEEP, 12), report.notes)

    def test_point_1_each_shut_in_scene_counts(self):
        for scene in ('closed_box', 'walled_cell', 'goal_in_air', 'fence_pen'):
            self.fails(1, scene, texts(ratios={scene: 0.51}))

    def test_point_2_the_ratio_of_a_long_way_and_of_a_large_shut_in_goal(self):
        for scene in ('long_way', 'uneven', 'large_shut_in'):
            self.fails(2, scene, texts(full_ns=1_000_000, ratios={scene: 1.26}))

    def test_point_2_more_than_one_millisecond_though_the_ratio_holds(self):
        # 10 ms before: 1.1 times is exactly 1 ms more, 1.11 times is 1.1 ms more.
        self.assertEqual(judged(texts(full_ns=10_000_000, ratios={'long_way': 1.1, 'large_shut_in': 1.1})).verdict, sc.KEEP)
        self.fails(2, 'long_way', texts(full_ns=10_000_000, ratios={'long_way': 1.11, 'large_shut_in': 1.1}))

    def test_point_3_an_open_way(self):
        self.fails(3, 'open_way', texts(ratios={'open_way': 1.06}))

    def test_a_millisecond_more_is_no_matter_outside_point_2(self):
        self.assertEqual(judged(texts(full_ns=100_000_000, ratios={'long_way': 1.0, 'large_shut_in': 1.0})).verdict, sc.KEEP)

    def test_point_4_one_last_row_with_another_route(self):
        for columns in ({SAME: 0}, {EARLY_STEPS: 47}, {EARLY_OUTCOME: 'NO_ROUTE', EARLY_STEPS: 0}):
            files = texts()
            files[4] = file_text(5, change=rows_of('long_way', columns, last_only=True))
            self.fails(4, 'long_way', files)

    def test_point_4_a_way_where_there_was_none(self):
        self.fails(4, 'closed_box', texts(change=rows_of('closed_box', {EARLY_OUTCOME: 'FOUND'})))

    def test_point_4_in_an_unfinished_file_and_with_too_few_jobs(self):
        files = texts(range(1, 12)) + [file_text(12, done='false', change=rows_of('uneven', {SAME: 0}, True))]
        self.fails(4, 'uneven', files)
        self.fails(4, 'uneven', files[-1:])


class IntervalTests(unittest.TestCase):
    def with_slow_jobs(self, jobs, slow):
        return judged([file_text(j, {'closed_box': 0.6 if n < slow else 0.3}) for n, j in enumerate(jobs)]).verdict

    def test_two_slow_jobs_of_twelve_are_outside_the_interval_and_three_are_not(self):
        self.assertEqual(self.with_slow_jobs(range(1, 13), 2), sc.KEEP)
        self.assertEqual(self.with_slow_jobs(range(1, 13), 3), sc.NOT_KEPT)

    def test_one_slow_job_of_ten_is_outside_the_interval_and_two_are_not(self):
        self.assertEqual(self.with_slow_jobs(range(1, 11), 1), sc.KEEP)
        self.assertEqual(self.with_slow_jobs(range(1, 11), 2), sc.NOT_KEPT)

    def test_three_jobs_of_twelve_with_more_than_a_millisecond_more(self):
        # 10 ms before, 1.2 times (under 1.25) is 2 ms more.
        for slow, verdict in ((2, sc.KEEP), (3, sc.NOT_KEPT)):
            files = [file_text(j, {'long_way': 1.2 if j <= slow else 1.0, 'large_shut_in': 1.0}, full_ns=10_000_000) for j in range(1, 13)]
            self.assertEqual(judged(files).verdict, verdict)

    def test_a_job_s_value_is_the_median_of_its_pairs(self):
        def few_very_slow(rows):
            for row in [r for r in rows if r[SCENE] == 'closed_box'][:99]:
                row[EARLY_NS] = FULL_NS * 50
        self.assertEqual(judged(texts(change=few_very_slow)).verdict, sc.KEEP)


class ValidTests(unittest.TestCase):
    def broken(self):
        wrong_order = rows_of('uneven', {ORDER: 'x'}, last_only=True)
        return [file_text(1, done='false'), file_text(1, extra=['# fault\tscene\tx']), file_text(1, extra=['# new\t1']),
                file_text(1, extra=['# build\tb1']), file_text(1, mode='time'), file_text(1, extra=['closed_box\tx']),
                file_text(1, change=lambda rows: rows.pop()), file_text(1, change=wrong_order),
                file_text(1, change=lambda rows: rows.append(list(rows[0]))),
                file_text(1, change=rows_of('uneven', {EARLY_NS: 0}, last_only=True)),
                file_text(1).replace('# job\t1', '# job\tx'), file_text(1).replace('# job\t1', '# job\t13'), '']

    def test_a_job_that_is_not_valid_is_named_and_left_out(self):
        for text in self.broken():
            report = judged([text] + texts(range(2, 13)))
            self.assertEqual((report.verdict, report.jobs), (sc.KEEP, 11), report.notes)
            self.assertIn('is not valid', ' '.join(report.notes))

    def test_ten_valid_jobs_are_judged_and_nine_are_not(self):
        report = judged(texts(range(1, 11)))
        self.assertEqual((report.verdict, report.jobs), (sc.KEEP, 10))
        self.assertIn('job 12 has no file', report.notes)
        self.assertEqual(judged(texts(range(1, 10))).verdict, sc.INVALID)
        self.assertEqual(judged(texts(range(1, 10)) + [file_text(10, done='false')]).verdict, sc.INVALID)

    def test_a_job_with_two_files(self):
        self.assertEqual(judged(texts() + [file_text(3)]).verdict, sc.INVALID)

    def test_files_that_are_not_of_one_run(self):
        for key in sc.ONE_VALUE:
            self.assertEqual(judged(texts(range(1, 12)) + [file_text(12, **{key: 'other'})]).verdict, sc.INVALID)
            self.assertEqual(judged(texts(**{key: ''})).verdict, sc.INVALID)

    def test_a_scene_that_is_not_what_its_point_speaks_of(self):
        way = {OUTCOME: 'FOUND', EARLY_OUTCOME: 'FOUND'}
        none = {OUTCOME: 'NO_ROUTE', EARLY_OUTCOME: 'NO_ROUTE'}
        for scene, columns in (('closed_box', way), ('open_way', none), ('uneven', none),
                               ('long_way', {CELLS: 64}), ('open_way', {CELLS: 65})):
            self.assertEqual(judged(texts(change=rows_of(scene, columns))).verdict, sc.INVALID, scene)

    def test_a_scene_that_is_another_in_one_job(self):
        files = texts(range(1, 12)) + [file_text(12, change=rows_of('closed_box', {CELLS: 1495}))]
        self.assertEqual(judged(files).verdict, sc.INVALID)

    def test_other_cells_than_expected_decide_nothing(self):
        self.assertEqual(judged(texts(change=rows_of('fence_pen', {EARLY_CELLS: 433}))).verdict, sc.KEEP)


class ReportTests(unittest.TestCase):
    def run_main(self, files):
        with tempfile.TemporaryDirectory() as folder:
            paths = []
            for n, text in enumerate(files):
                paths.append(str(pathlib.Path(folder) / f'{n}.tsv'))
                pathlib.Path(paths[-1]).write_text(text, encoding='utf-8')
            out = io.StringIO()
            with contextlib.redirect_stdout(out):
                status = sc.main(['x'] + paths)
        return status, out.getvalue()

    def test_what_is_printed_for_a_scene(self):
        status, text = self.run_main(texts())
        self.assertEqual(status, 0)
        for part in ('Verdict: KEEP (12 valid jobs)', 'point 4: holds',
                     'long_way (a long way round a wall), point 2: holds; same route',
                     'ratio early/full 1.250 to 1.250, one search 1.000 to 1.000 ms more; limit: at most 1.25 and 1.0',
                     'one search 4.000 to 4.000 ms before, 5.000 to 5.000 ms now; cells 565 before, 692 now'):
            self.assertIn(part, text)

    def test_a_scene_over_its_limit_is_named(self):
        status, text = self.run_main(texts(ratios={'uneven': 1.5}))
        self.assertEqual(status, 0)
        self.assertIn('Verdict: NOT KEPT', text)
        self.assertIn('point 2: DOES NOT HOLD: uneven\n', text)

    def test_another_route_is_printed(self):
        status, text = self.run_main(texts(change=rows_of('uneven', {SAME: 0})))
        self.assertEqual(status, 0)
        self.assertIn('point 4: DOES NOT HOLD: uneven', text)
        self.assertIn('ANOTHER ROUTE', text)

    def test_invalid_judges_no_point_and_fails_the_step(self):
        status, text = self.run_main(texts(range(1, 5)))
        self.assertEqual(status, 1)
        self.assertIn('Verdict: INVALID (4 valid jobs)', text)
        self.assertEqual(text.count('not judged'), 4)

    def test_no_file_is_a_wrong_call(self):
        with contextlib.redirect_stdout(io.StringIO()):
            self.assertEqual(sc.main(['x']), 2)


class WriterTests(unittest.TestCase):
    """The judge and SearchCostRun agree, read from its source."""
    SOURCE = (pathlib.Path(__file__).parent
              / 'body-paper/src/headless/java/dev/hallonia/spike/paper/SearchCostRun.java').read_text(encoding='utf-8')

    def test_header_scenes_samples_mode_and_order(self):
        self.assertEqual(set(re.findall(r'"# (\w+)\\t', self.SOURCE)) - {'fault'}, sc.KNOWN)
        self.assertEqual(set(re.findall(r'new Place\("(\w+)"', self.SOURCE)), set(sc.SCENES))
        self.assertIn(f'int PLACES = {len(sc.SCENES)};', self.SOURCE)
        self.assertIn(f'int SAMPLES = {sc.SAMPLES};', self.SOURCE)
        for text in ('"shut-in time"', '"early-first" : "full-first"', '((sample + job) & 1) == 0'):
            self.assertIn(text, self.SOURCE)


if __name__ == '__main__':
    unittest.main()
