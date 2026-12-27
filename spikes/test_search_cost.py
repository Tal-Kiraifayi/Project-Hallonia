"""Tests for search_cost: the rules of the search-cost measurement (docs/search-cost-design.md, section 4) on files
made up here. Expected values are worked out by hand from the rules in search_cost's docstring, never from running
the script. One test for each refusal.

    python test_search_cost.py
"""
import pathlib
import sys
import tempfile
import unittest

sys.path.insert(0, str(pathlib.Path(__file__).parent))
import search_cost as sc  # noqa: E402

CELLS = {'no_way': 1496, 'long_way': 300, 'uneven': 400, 'small_pen': 30}
SCENE = {'no_way': ('NO_ROUTE', 0), 'long_way': ('FOUND', 50), 'uneven': ('FOUND', 40), 'small_pen': ('NO_ROUTE', 0)}


def time_text(job, ratios=None, identical=1, done=True, machine=None, build='abc', mutate=None, faults=(), cells=None):
    """The text of a valid time file in which every sample of a (place, batch) has the ratio given for it (default 1.0).
    `mutate` may change the list of rows (lists of columns) before they are written."""
    ratios = ratios or {}
    cells = cells or CELLS
    rows = []
    for place in sc.PLACES:
        outcome, steps = SCENE[place]
        for batch in sc.BATCHES:
            ratio = ratios.get((place, batch), 1.0)
            for sample in range(sc.SAMPLES[batch]):
                order = 'with-first' if (sample + job) % 2 == 0 else 'without-first'
                rows.append([place, batch, sample, order, int(ratio * 1000), 1000, identical, cells[place], outcome,
                             steps])
    if mutate:
        mutate(rows)
    lines = ['# mode\ttime', f'# job\t{job}', f'# build\t{build}', f'# machine\t{machine or "m%d" % job}']
    lines += [f'# fault\t{kind}' for kind in faults]
    lines += ['\t'.join(str(c) for c in row) for row in rows]
    if done:
        lines.append('# done\ttrue')
    return '\n'.join(lines)


def count_text(with_counts=(10, 10, 20), without_counts=(30, 30, 60), repeats=3, build='abc', done=True, cells=None,
               outcome=None):
    cells = cells or CELLS
    lines = ['# mode\tcount', '# job\t1', f'# build\t{build}', '# machine\tcount']
    for place in sc.PLACES:
        for variant, counts in (('with', with_counts), ('without', without_counts)):
            for _ in range(repeats):
                lines.append(f'{place}\t{variant}\t{counts[0]}\t{counts[1]}\t{counts[2]}\t{cells[place]}\t'
                             f'{outcome or SCENE[place][0]}')
    if done:
        lines.append('# done\ttrue')
    return '\n'.join(lines)


def all_files(ratios=None, **kwargs):
    return [sc.parse(time_text(job, ratios, **kwargs)) for job in range(1, 13)] + [sc.parse(count_text())]


def verdict(files):
    return sc.judge(files)[0]


GOOD = {('no_way', 1): 0.5}


class ValueTests(unittest.TestCase):
    def test_median_of_the_paired_ratios_not_the_ratio_of_the_medians(self):
        pairs = [(1, 2), (90, 100), (30, 10)]
        samples = [sc.Sample('p', 1, i, 'x', w, o, 1, 1, 'FOUND', 1) for i, (w, o) in enumerate(pairs)]
        self.assertAlmostEqual(sc.job_value(samples), 0.9)  # ratios 0.5, 0.9, 3; the medians 30 and 10 would give 3

    def test_no_samples_or_a_zero_time_has_no_value(self):
        self.assertIsNone(sc.job_value([]))
        self.assertIsNone(sc.job_value([sc.Sample('p', 1, 0, 'x', 0, 1000, 1, 1, 'FOUND', 1)]))

    def test_the_interval_of_twelve_is_the_third_to_the_third_highest_with_unequal_tails(self):
        self.assertEqual(sc.st.interval([1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 100]), (3, 10))

    def test_the_interval_of_ten_is_the_second_to_the_second_highest_with_unequal_tails(self):
        self.assertEqual(sc.st.interval([1, 2, 3, 4, 5, 6, 7, 8, 9, 100]), (2, 9))


class ClassifyTests(unittest.TestCase):
    def test_faster_is_decided_by_the_upper_end(self):
        self.assertEqual(sc.classify_faster((0.5, 0.99)), sc.FASTER)
        self.assertEqual(sc.classify_faster((0.5, 1.01)), sc.INCONCLUSIVE)
        self.assertEqual(sc.classify_faster((1.0, 1.2)), sc.NOT_FASTER)

    def test_five_percent_is_decided_by_the_upper_end(self):
        self.assertEqual(sc.classify_slower((0.9, 1.05)), sc.HOLDS)
        self.assertEqual(sc.classify_slower((0.9, 1.06)), sc.INCONCLUSIVE)
        self.assertEqual(sc.classify_slower((1.06, 1.2)), sc.FAILS)
        self.assertEqual(sc.classify_slower((1.05, 1.2)), sc.INCONCLUSIVE)


class VerdictTests(unittest.TestCase):
    def test_keep_only_with_twelve_jobs_and_a_count_and_nothing_wrong(self):
        self.assertEqual(verdict(all_files(GOOD)), sc.KEEP)

    def test_drop_when_a_place_is_more_than_five_percent_slower(self):
        self.assertEqual(verdict(all_files({('no_way', 1): 0.5, ('small_pen', 1): 1.2})), sc.DROP)

    def test_drop_when_the_failed_search_is_not_faster(self):
        self.assertEqual(verdict(all_files({('no_way', 1): 1.0})), sc.DROP)

    def test_inconclusive_when_the_interval_straddles(self):
        files = [sc.parse(time_text(job, {('no_way', 1): 0.5 if job <= 6 else 1.5})) for job in range(1, 13)]
        files.append(sc.parse(count_text()))
        self.assertEqual(verdict(files), sc.INCONCLUSIVE)


class RefusalTests(unittest.TestCase):
    """Each of these must never be KEEP: a fault is FAULT, anything else that makes the data unusable is INVALID."""

    def refused(self, files, expected):
        result = sc.judge(files)
        self.assertEqual(result[0], expected, result[2])

    def test_twelve_copies_of_one_job(self):
        files = [sc.parse(time_text(1, GOOD, machine='m%d' % n)) for n in range(12)] + [sc.parse(count_text())]
        self.refused(files, sc.INVALID)

    def test_a_missing_count(self):
        self.refused(all_files(GOOD)[:12], sc.INVALID)

    def test_two_counts(self):
        self.refused(all_files(GOOD) + [sc.parse(count_text())], sc.INVALID)

    def test_a_count_fault_is_a_fault_and_never_beside_keep(self):
        files = all_files(GOOD)[:12] + [sc.parse(count_text(with_counts=(31, 10, 20)))]
        self.refused(files, sc.FAULT)

    def test_a_count_with_cells_that_differ_between_the_sides_is_a_fault(self):
        text = count_text().replace('without\t30\t30\t60\t1496', 'without\t30\t30\t60\t1495')
        self.refused(all_files(GOOD)[:12] + [sc.parse(text)], sc.FAULT)

    def test_a_count_of_two_repeats(self):
        self.refused(all_files(GOOD)[:12] + [sc.parse(count_text(repeats=2))], sc.INVALID)

    def test_a_route_mismatch_in_an_unfinished_file_is_a_fault(self):
        files = all_files(GOOD)
        files[4] = sc.parse(time_text(5, GOOD, identical=0, done=False))
        self.refused(files, sc.FAULT)

    def test_a_route_mismatch_in_a_finished_file_is_a_fault(self):
        files = all_files(GOOD)
        files[4] = sc.parse(time_text(5, GOOD, identical=0))
        self.refused(files, sc.FAULT)

    def test_a_job_with_no_file_is_lost(self):
        self.refused(all_files(GOOD)[1:], sc.INVALID)

    def test_a_job_not_finished_is_perhaps_too_slow(self):
        files = all_files(GOOD)
        files[2] = sc.parse(time_text(3, GOOD, done=False))
        self.refused(files, sc.INVALID)

    def test_two_files_of_one_machine(self):
        files = all_files(GOOD)
        files[1] = sc.parse(time_text(2, GOOD, machine='m1'))
        self.refused(files, sc.INVALID)

    def test_files_of_two_builds(self):
        files = all_files(GOOD)
        files[7] = sc.parse(time_text(8, GOOD, build='other'))
        self.refused(files, sc.INVALID)

    def test_a_count_of_another_build(self):
        self.refused(all_files(GOOD)[:12] + [sc.parse(count_text(build='other'))], sc.INVALID)

    def test_no_build_named(self):
        self.refused([sc.parse(time_text(j, GOOD, build='')) for j in range(1, 13)]
                     + [sc.parse(count_text(build=''))], sc.INVALID)

    def test_no_way_that_finds_a_route_is_not_a_scene(self):
        def found(rows):
            for row in rows:
                if row[0] == 'no_way':
                    row[8], row[9] = 'FOUND', 5
        files = all_files(GOOD)
        files[0] = sc.parse(time_text(1, GOOD, mutate=found))
        self.refused(files, sc.INVALID)

    def test_a_long_way_of_the_wrong_length(self):
        def short(rows):
            for row in rows:
                if row[0] == 'long_way':
                    row[9] = 10
        files = all_files(GOOD)
        files[0] = sc.parse(time_text(1, GOOD, mutate=short))
        self.refused(files, sc.INVALID)

    def test_a_long_way_that_is_not_found(self):
        def lost(rows):
            for row in rows:
                if row[0] == 'long_way':
                    row[8], row[9] = 'NO_ROUTE', 0
        files = all_files(GOOD)
        files[0] = sc.parse(time_text(1, GOOD, mutate=lost))
        self.refused(files, sc.INVALID)

    def test_an_order_that_does_not_alternate(self):
        def same(rows):
            for row in rows:
                row[3] = 'with-first'
        files = all_files(GOOD)
        files[0] = sc.parse(time_text(1, GOOD, mutate=same))
        self.refused(files, sc.INVALID)

    def test_a_time_that_is_not_above_zero(self):
        def zero(rows):
            rows[3][4] = 0
        files = all_files(GOOD)
        files[0] = sc.parse(time_text(1, GOOD, mutate=zero))
        self.refused(files, sc.INVALID)

    def test_a_sample_twice_and_another_missing(self):
        def twice(rows):
            rows[5] = list(rows[4])
        files = all_files(GOOD)
        files[0] = sc.parse(time_text(1, GOOD, mutate=twice))
        self.refused(files, sc.INVALID)

    def test_a_row_missing(self):
        def drop(rows):
            del rows[10]
        files = all_files(GOOD)
        files[0] = sc.parse(time_text(1, GOOD, mutate=drop))
        self.refused(files, sc.INVALID)

    def test_cells_that_differ_between_two_jobs(self):
        files = all_files(GOOD)
        files[0] = sc.parse(time_text(1, GOOD, cells=dict(CELLS, no_way=1497)))
        self.refused(files, sc.INVALID)

    def test_a_count_that_looked_at_other_cells_than_the_times(self):
        files = all_files(GOOD)[:12] + [sc.parse(count_text(cells=dict(CELLS, uneven=401)))]
        self.refused(files, sc.INVALID)

    def test_a_scene_fault_of_the_run(self):
        files = all_files(GOOD)
        files[0] = sc.parse(time_text(1, GOOD, faults=['scene\tstandable ground outside the floor']))
        self.refused(files, sc.INVALID)

    def test_fewer_than_nine_usable_jobs(self):
        self.refused(all_files(GOOD)[4:], sc.INVALID)

    def test_a_job_outside_one_to_twelve(self):
        files = all_files(GOOD)
        files[11] = sc.parse(time_text(13, GOOD))
        self.refused(files, sc.INVALID)


class NonSpeedLossTests(unittest.TestCase):
    def test_a_job_with_a_fault_that_is_not_about_speed_has_no_value_and_ten_or_eleven_keep_the_verdict(self):
        files = all_files(GOOD)
        files[0] = sc.parse(time_text(1, GOOD, faults=['nonspeed\tthe scene was never built']))
        verdict_, table, lines, usable = sc.judge(files)
        self.assertEqual(len(usable), 11)
        self.assertEqual(len(table[sc.FAILED_SEARCH][0]), 11)
        self.assertEqual(verdict_, sc.KEEP)

    def test_four_such_jobs_leave_eight_and_no_verdict(self):
        files = all_files(GOOD)
        for n in range(4):
            files[n] = sc.parse(time_text(n + 1, GOOD, faults=['nonspeed\tx']))
        self.assertEqual(verdict(files), sc.INVALID)


class AbsoluteTimeTests(unittest.TestCase):
    def usable(self, with_ns_by_job):
        out = []
        for job, with_ns in enumerate(with_ns_by_job, start=1):
            f = sc.parse(time_text(job, {('no_way', 1): with_ns / 1000.0}))
            out.append(f)
        return out

    def test_two_together_under_when_twice_the_upper_end_is_at_most_25_ms(self):
        files = self.usable([6e6] * 12)  # 6 ms each: twice 12 ms
        values, bounds, twice, answer = sc.absolute_failed_search(files)
        self.assertEqual((bounds, twice, answer), ((6.0, 6.0), 12.0, 'under'))

    def test_two_together_over_when_twice_the_lower_end_is_above_25_ms(self):
        self.assertEqual(sc.absolute_failed_search(self.usable([13e6] * 12))[3], 'over')

    def test_two_together_inconclusive_when_the_interval_straddles(self):
        files = self.usable([5e6] * 6 + [20e6] * 6)  # interval 5 to 20: twice the upper end 40, twice the lower 10
        self.assertEqual(sc.absolute_failed_search(files)[3], 'inconclusive')

    def test_it_decides_nothing_in_the_verdict(self):
        self.assertEqual(verdict(all_files({('no_way', 1): 0.5})), sc.KEEP)


class ReportTests(unittest.TestCase):
    def write(self, texts):
        folder = tempfile.mkdtemp()
        paths = []
        for n, text in enumerate(texts):
            path = pathlib.Path(folder) / f'f{n}.tsv'
            path.write_text(text, encoding='utf-8')
            paths.append(str(path))
        return paths

    def good_texts(self):
        return [time_text(job, GOOD) for job in range(1, 13)] + [count_text()]

    def test_the_report_of_good_files_says_keep_and_shows_the_raw_times(self):
        text, _ = sc.report(self.write(self.good_texts()))
        self.assertIn('Verdict: keep', text)
        self.assertIn('two together: under 25 ms', text)
        self.assertIn('one search 500 ns with, 1000 ns without', text)

    def test_the_exit_status_is_1_for_invalid_and_0_for_keep(self):
        import io
        import contextlib
        for texts, status in ((self.good_texts(), 0), (self.good_texts()[:12], 1)):
            with contextlib.redirect_stdout(io.StringIO()):
                self.assertEqual(sc.main(['x'] + self.write(texts)), status)

    def test_the_report_with_a_missing_count_says_invalid(self):
        text, _ = sc.report(self.write(self.good_texts()[:12]))
        self.assertIn('Verdict: invalid', text)
        self.assertIn('0 count files', text)

    def test_the_report_with_a_count_fault_says_fault(self):
        texts = self.good_texts()[:12] + [count_text(with_counts=(31, 10, 20))]
        self.assertIn('Verdict: fault', sc.report(self.write(texts))[0])

    def test_the_report_with_duplicate_job_ids_says_invalid(self):
        texts = [time_text(1, GOOD, machine='m%d' % n) for n in range(12)] + [count_text()]
        text, _ = sc.report(self.write(texts))
        self.assertIn('Verdict: invalid', text)
        self.assertIn('job 1 has 12 files', text)


if __name__ == '__main__':
    unittest.main()
