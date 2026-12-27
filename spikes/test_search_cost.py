"""Tests for search_cost: the rules of the search-cost measurement (docs/search-cost-design.md, section 4) on files
made up here. Expected values are worked out by hand from the rules in search_cost's docstring, never from running
the script.

    python test_search_cost.py
"""
import pathlib
import sys
import unittest

sys.path.insert(0, str(pathlib.Path(__file__).parent))
import search_cost as sc  # noqa: E402


def time_file(job, ratios, identical=1, done=True, drop=None):
    """A time file in which every sample of a (place, batch) has the ratio given for it (default 1.0)."""
    lines = ['# mode\ttime', f'# job\t{job}']
    for place in sc.PLACES:
        for batch in sc.BATCHES:
            ratio = ratios.get((place, batch), 1.0)
            for sample in range(sc.SAMPLES[batch]):
                if drop == (place, batch) and sample == 0:
                    continue
                head = f'{place}\t{batch}\t{sample}\twith-first\t{int(ratio * 1000)}\t1000'
                lines.append(f'{head}\t{identical}\t100\tFOUND\t5')
    if done:
        lines.append('# done\ttrue')
    return sc.parse('\n'.join(lines))


def twelve(ratios, **kwargs):
    return [time_file(job, ratios, **kwargs) for job in range(1, 13)]


class JobValueTests(unittest.TestCase):
    def test_median_of_paired_ratios(self):
        samples = [sc.Sample('p', 1, i, 'x', w, 1000, 1, 1, 'FOUND', 1) for i, w in enumerate((500, 600, 5000))]
        self.assertAlmostEqual(sc.job_value(samples), 0.6)

    def test_no_samples_or_a_zero_time_has_no_value(self):
        self.assertIsNone(sc.job_value([]))
        self.assertIsNone(sc.job_value([sc.Sample('p', 1, 0, 'x', 0, 1000, 1, 1, 'FOUND', 1)]))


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
    def test_keep_when_the_failed_search_is_faster_and_nothing_is_slower(self):
        verdict, _, _ = sc.judge_time(twelve({('no_way', 1): 0.5}))
        self.assertEqual(verdict, sc.KEEP)

    def test_drop_when_a_place_is_more_than_five_percent_slower(self):
        verdict, _, _ = sc.judge_time(twelve({('no_way', 1): 0.5, ('small_pen', 1): 1.2}))
        self.assertEqual(verdict, sc.DROP)

    def test_drop_when_the_failed_search_is_not_faster(self):
        verdict, _, _ = sc.judge_time(twelve({('no_way', 1): 1.0}))
        self.assertEqual(verdict, sc.DROP)

    def test_inconclusive_when_the_interval_straddles(self):
        files = twelve({('no_way', 1): 0.5})
        for job_file, ratio in zip(files, [0.5] * 6 + [1.5] * 6):
            files[files.index(job_file)] = time_file(job_file.job, {('no_way', 1): ratio})
        verdict, table, _ = sc.judge_time(files)
        self.assertEqual(table[sc.FAILED_SEARCH][2], sc.INCONCLUSIVE)
        self.assertEqual(verdict, sc.INCONCLUSIVE)

    def test_a_different_route_is_a_fault_whatever_the_times(self):
        files = twelve({('no_way', 1): 0.5})
        files[3] = time_file(4, {('no_way', 1): 0.5}, identical=0)
        verdict, _, notes = sc.judge_time(files)
        self.assertEqual(verdict, sc.NO_VERDICT)
        self.assertTrue(any('FAULT' in n for n in notes))


class LostJobTests(unittest.TestCase):
    def test_a_job_not_done_is_lost_and_ten_left_give_the_second_to_second_highest(self):
        files = twelve({('no_way', 1): 0.5})
        files[0] = time_file(1, {('no_way', 1): 0.5}, done=False)
        files[1] = time_file(2, {('no_way', 1): 0.5}, drop=('uneven', 25))
        verdict, table, notes = sc.judge_time(files)
        self.assertEqual(len(table[sc.FAILED_SEARCH][0]), 10)
        self.assertEqual(verdict, sc.KEEP)
        self.assertTrue(any('lost jobs' in n for n in notes))

    def test_eight_usable_jobs_give_no_verdict(self):
        files = twelve({('no_way', 1): 0.5})[:8]
        verdict, _, _ = sc.judge_time(files)
        self.assertEqual(verdict, sc.NO_VERDICT)


class CountTests(unittest.TestCase):
    def count_file(self, with_counts, without_counts):
        lines = ['# mode\tcount', '# job\t1']
        for place in sc.PLACES:
            for variant, counts in (('with', with_counts), ('without', without_counts)):
                for _ in range(3):
                    lines.append(f'{place}\t{variant}\t{counts[0]}\t{counts[1]}\t{counts[2]}\t2000\tNO_ROUTE')
        lines.append('# done\ttrue')
        return sc.parse('\n'.join(lines))

    def test_ratio_of_the_questions(self):
        result, faults = sc.judge_count(self.count_file((10, 10, 20), (30, 30, 60)))
        self.assertEqual(faults, [])
        self.assertAlmostEqual(result['no_way'][2], 40 / 120)

    def test_memory_asking_more_is_a_fault(self):
        _, faults = sc.judge_count(self.count_file((31, 10, 20), (30, 30, 60)))
        self.assertEqual(len(faults), len(sc.PLACES))


if __name__ == '__main__':
    unittest.main()
