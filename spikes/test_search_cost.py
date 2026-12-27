"""Tests for search_cost: the rules of the search-cost measurement (docs/search-cost-design.md, section 4) on files
made up here. Expected values are worked out by hand from the rules in search_cost's docstring, never from running
the script. One test for each refusal; a single late row changed must never give KEEP.

    python test_search_cost.py
"""
import contextlib
import io
import pathlib
import re
import sys
import tempfile
import unittest

sys.path.insert(0, str(pathlib.Path(__file__).parent))
import search_cost as sc  # noqa: E402

FROZEN = dict(sc.FROZEN)
GOOD = {('no_way', 1): 0.5}


def setUpModule():
    sc.FROZEN = dict(FROZEN)


def tearDownModule():
    sc.FROZEN = {}


def head(mode, job, **over):
    # The complete header the writer gives, in its order (the count run on a PC, 52909733, with its values changed).
    notes = {'mode': mode, 'job': job, 'version': '0.0.1+abc', 'java': '25.0.5.1', 'processor': '16 cores',
             'build': 'trial', 'machine': 'r%d' % job, 'measured': 'm1', 'run': '7', 'attempt': '1'}
    notes.update(over)
    return [f'# {key}\t{value}' for key, value in notes.items() if value is not None]


def time_text(job, ratios=None, done=True, mutate=None, extra=(), **over):
    """A valid time file in which every sample of a (place, batch) has the ratio given for it (default 1.0).
    `mutate` may change the rows (lists of columns) before they are written."""
    rows = []
    for place in sc.PLACES:
        outcome, steps, cells = FROZEN[place]
        for batch in sc.BATCHES:
            ratio = (ratios or {}).get((place, batch), 1.0)
            for sample in range(sc.SAMPLES[batch]):
                order = 'with-first' if (sample + job) % 2 == 0 else 'without-first'
                rows.append([place, batch, sample, order, int(ratio * 1000), 1000, 1, cells, outcome, steps])
    if mutate:
        mutate(rows)
    lines = head('time', job, **over) + list(extra) + ['\t'.join(str(c) for c in row) for row in rows]
    return '\n'.join(lines + (['# done\ttrue'] if done else []))


def count_text(with_counts=(10, 10, 20), without_counts=(30, 30, 60), mutate=None, done=True, extra=(), **over):
    rows = []
    for place in sc.PLACES:
        outcome, steps, cells = FROZEN[place]
        for variant, counts in (('with', with_counts), ('without', without_counts)):
            rows += [[place, variant, *counts, cells, outcome, steps, 1] for _ in range(sc.COUNT_REPEATS)]
    if mutate:
        mutate(rows)
    lines = head('count', 1, **over) + list(extra) + ['\t'.join(str(c) for c in row) for row in rows]
    return '\n'.join(lines + (['# done\ttrue'] if done else []))


def all_files(ratios=None):
    return [sc.parse(time_text(job, ratios or GOOD)) for job in range(1, 13)] + [sc.parse(count_text())]


def verdict(files):
    return sc.judge(files)[0]


def replace_time(files, job, **kwargs):
    files = list(files)
    files[job - 1] = sc.parse(time_text(job, kwargs.pop('ratios', GOOD), **kwargs))
    return files


def last_row(place, batch):
    """A mutator that changes only the final row of a place and batch size: the one a loop that stops early skips."""
    def change(columns):
        def mutate(rows):
            row = [r for r in rows if r[0] == place and r[1] == batch][-1]
            for index, value in columns.items():
                row[index] = value
        return mutate
    return change


class HeaderTests(unittest.TestCase):
    def test_the_judge_knows_exactly_the_keys_the_writer_writes(self):
        source = (pathlib.Path(__file__).parent
                  / 'body-paper/src/headless/java/dev/hallonia/spike/paper/SearchCostRun.java')
        written = set(re.findall(r'"# (\w+)\\t', source.read_text(encoding='utf-8'))) - {'fault'}
        self.assertEqual(written, sc.KNOWN)

    def test_a_file_with_the_real_header_of_both_modes_is_read_without_complaint(self):
        for text in (time_text(1), count_text()):
            self.assertEqual(sc.parse(text).bad, [])

    def test_a_set_with_one_time_file_is_invalid_for_the_missing_eleven_and_nothing_else(self):
        _, _, lines, _ = sc.judge([sc.parse(time_text(2)), sc.parse(count_text())])
        self.assertEqual(lines, [f'INVALID: job {j} has no file (lost: the whole run is repeated)'
                                 for j in range(1, 13) if j != 2])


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
        self.assertEqual(verdict(all_files()), sc.KEEP)

    def test_drop_when_a_place_is_more_than_five_percent_slower(self):
        self.assertEqual(verdict(all_files({('no_way', 1): 0.5, ('small_pen', 1): 1.2})), sc.DROP)

    def test_drop_when_the_failed_search_is_not_faster(self):
        self.assertEqual(verdict(all_files({('no_way', 1): 1.0})), sc.DROP)

    def test_inconclusive_when_the_interval_straddles(self):
        files = [sc.parse(time_text(j, {('no_way', 1): 0.5 if j <= 6 else 1.5})) for j in range(1, 13)]
        self.assertEqual(verdict(files + [sc.parse(count_text())]), sc.INCONCLUSIVE)


class RefusalTests(unittest.TestCase):
    """Never KEEP: a fault is FAULT, anything else that makes the data unusable is INVALID."""

    def refused(self, files, expected):
        result = sc.judge(files)
        self.assertEqual(result[0], expected, result[2])

    def test_values_not_frozen(self):
        sc.FROZEN = {}
        try:
            self.refused(all_files(), sc.INVALID)
        finally:
            sc.FROZEN = dict(FROZEN)

    def test_twelve_copies_of_one_job(self):
        files = [sc.parse(time_text(1, GOOD, machine='r%d' % n)) for n in range(12)] + [sc.parse(count_text())]
        self.refused(files, sc.INVALID)

    def test_a_missing_count(self):
        self.refused(all_files()[:12], sc.INVALID)

    def test_two_counts(self):
        self.refused(all_files() + [sc.parse(count_text())], sc.INVALID)

    def test_a_count_fault_is_a_fault(self):
        self.refused(all_files()[:12] + [sc.parse(count_text(with_counts=(31, 10, 20)))], sc.FAULT)

    def test_a_count_search_that_differs_from_its_reference_is_a_fault(self):
        self.refused(all_files()[:12] + [sc.parse(count_text(mutate=lambda rows: rows[4].__setitem__(8, 0)))], sc.FAULT)

    def test_a_count_with_other_cells_than_frozen(self):
        self.refused(all_files()[:12] + [sc.parse(count_text(mutate=lambda rows: rows[0].__setitem__(5, 1497)))],
                     sc.INVALID)

    def test_a_count_of_23_and_of_25_rows(self):
        self.refused(all_files()[:12] + [sc.parse(count_text(mutate=lambda rows: rows.pop()))], sc.INVALID)
        self.refused(all_files()[:12] + [sc.parse(count_text(mutate=lambda rows: rows.append(list(rows[0]))))],
                     sc.INVALID)

    def test_a_route_mismatch_in_an_unfinished_file_is_a_fault(self):
        self.refused(replace_time(all_files(), 5, done=False, mutate=last_row('uneven', 1)({6: 0})), sc.FAULT)

    def test_a_single_late_row_that_is_not_identical_is_a_fault(self):
        self.refused(replace_time(all_files(), 5, mutate=last_row('long_way', 25)({6: 0})), sc.FAULT)
        self.refused(replace_time(all_files(), 5, mutate=last_row('long_way', 25)({6: 2})), sc.FAULT)

    def test_a_single_late_row_with_another_outcome_steps_or_cells(self):
        late = last_row('long_way', 25)
        self.refused(replace_time(all_files(), 5, mutate=late({8: 'NO_ROUTE', 9: 0})), sc.INVALID)
        self.refused(replace_time(all_files(), 5, mutate=late({9: 47})), sc.INVALID)
        self.refused(replace_time(all_files(), 5, mutate=late({7: 566})), sc.INVALID)

    def test_a_single_late_row_with_a_failure_that_has_steps(self):
        self.refused(replace_time(all_files(), 5, mutate=last_row('small_pen', 25)({9: 3})), sc.INVALID)

    def test_a_single_late_time_that_is_not_above_zero(self):
        self.refused(replace_time(all_files(), 5, mutate=last_row('uneven', 25)({4: 0})), sc.INVALID)

    def test_a_single_late_row_in_the_wrong_order(self):
        self.refused(replace_time(all_files(), 4, mutate=last_row('uneven', 25)({3: 'with-first'})), sc.INVALID)

    def test_a_sample_twice_and_a_row_missing(self):
        self.refused(replace_time(all_files(), 5, mutate=lambda rows: rows.append(list(rows[0]))), sc.INVALID)
        self.refused(replace_time(all_files(), 5, mutate=lambda rows: rows.pop(10)), sc.INVALID)

    def test_a_job_with_no_file_is_lost_and_nothing_is_judged_on_eleven(self):
        self.refused(all_files()[1:], sc.INVALID)

    def test_a_job_not_finished(self):
        self.refused(replace_time(all_files(), 3, done=False), sc.INVALID)

    def test_a_job_outside_one_to_twelve(self):
        files = all_files()
        files[11] = sc.parse(time_text(13, GOOD))
        self.refused(files, sc.INVALID)

    def test_each_provenance_value_must_be_one_and_named(self):
        for key in ('build', 'measured', 'run', 'attempt'):
            self.refused(replace_time(all_files(), 8, **{key: 'other'}), sc.INVALID)
            self.refused([sc.parse(time_text(j, GOOD, **{key: ''})) for j in range(1, 13)]
                         + [sc.parse(count_text(**{key: ''}))], sc.INVALID)

    def test_a_count_of_another_run(self):
        self.refused(all_files()[:12] + [sc.parse(count_text(run='8'))], sc.INVALID)

    def test_the_runner_name_is_for_diagnosis_only(self):
        files = replace_time(all_files(), 2, machine='r1')
        self.assertEqual(verdict(files), sc.KEEP)

    def test_a_job_number_that_is_not_a_number(self):
        files = all_files()
        files[3] = sc.parse(time_text(4, GOOD).replace('# job\t4', '# job\tx'))
        self.refused(files, sc.INVALID)
        self.assertIn('is not a number', ' '.join(sc.judge(files)[2]))

    def test_an_unknown_and_a_doubled_header(self):
        self.refused(replace_time(all_files(), 4, extra=['# surprise\t1']), sc.INVALID)
        self.refused(replace_time(all_files(), 4, extra=['# build\ttrial']), sc.INVALID)

    def test_any_fault_line_of_the_run(self):
        self.refused(replace_time(all_files(), 4, extra=['# fault\tscene\tstandable ground outside the floor']),
                     sc.INVALID)
        self.refused(replace_time(all_files(), 4, extra=['# fault\tnonspeed\tx']), sc.INVALID)

    def test_a_row_that_cannot_be_read(self):
        self.refused(replace_time(all_files(), 4, extra=['no_way\tx']), sc.INVALID)

    def test_fewer_than_twelve_jobs(self):
        self.refused(all_files()[4:], sc.INVALID)


class AbsoluteTimeTests(unittest.TestCase):
    def usable(self, with_ms):
        return [sc.parse(time_text(job, {('no_way', 1): ms * 1000.0})) for job, ms in enumerate(with_ms, start=1)]

    def test_under_when_twice_the_upper_end_is_at_most_25_ms(self):
        values, bounds, twice, answer = sc.absolute_failed_search(self.usable([6.0] * 12))
        self.assertEqual((bounds, twice, answer), ((6.0, 6.0), 12.0, 'under'))

    def test_over_when_twice_the_lower_end_is_above_25_ms(self):
        self.assertEqual(sc.absolute_failed_search(self.usable([13.0] * 12))[3], 'over')

    def test_inconclusive_when_the_interval_straddles(self):
        self.assertEqual(sc.absolute_failed_search(self.usable([5.0] * 6 + [20.0] * 6))[3], 'inconclusive')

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

    def good(self):
        return [time_text(job, GOOD) for job in range(1, 13)] + [count_text()]

    def test_good_files_say_keep_and_show_raw_times_the_order_split_and_the_projection(self):
        text, _ = sc.report(self.write(self.good()))
        for part in ('Verdict: keep', 'one search 500 ns with, 1000 ns without',
                     'with first 0.500, without first 0.500',
                     'two together: under 25 ms', 'a projection, not two searches measured together',
                     ': not asked'):
            self.assertIn(part, text)

    def test_a_missing_count_says_invalid(self):
        text, _ = sc.report(self.write(self.good()[:12]))
        self.assertIn('Verdict: invalid', text)
        self.assertIn('0 count files', text)

    def test_a_count_fault_says_fault(self):
        texts = self.good()[:12] + [count_text(with_counts=(31, 10, 20))]
        self.assertIn('Verdict: fault', sc.report(self.write(texts))[0])

    def test_duplicate_job_ids_say_invalid(self):
        text, _ = sc.report(self.write([time_text(1, GOOD, machine='r%d' % n) for n in range(12)] + [count_text()]))
        self.assertIn('Verdict: invalid', text)
        self.assertIn('job 1 has 12 files', text)

    def test_the_exit_status_is_1_for_invalid_and_0_for_keep(self):
        for texts, status in ((self.good(), 0), (self.good()[:12], 1)):
            with contextlib.redirect_stdout(io.StringIO()):
                self.assertEqual(sc.main(['x'] + self.write(texts)), status)


if __name__ == '__main__':
    unittest.main()
