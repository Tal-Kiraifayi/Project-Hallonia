"""Search cost, slice 1 (the memory), issue #458, docs/search-cost-design.md section 4: judges the files of the
twelve time jobs and of the count run that SearchCostRun wrote. Nothing here is a measurement of its own.

Usage: python spikes/search_cost.py <file> ...      (the files of the count run and of the time jobs, any order)

The rules, fixed before any data (the interval is that of docs/server-time-measurement-design.md, section 4):
- A job's value, for a place and a batch size (1 or 25 searches in a row), is the median of the paired ratios
  time with the memory / time without it, one ratio for each sample (both searches of a sample are one pair).
- The interval over the jobs: twelve values, the third lowest to the third highest (at least 96% sure for the median
  job, if the jobs are independent and alike); nine to eleven, the second lowest to the second highest; fewer, none:
  no verdict. A job whose file is missing or not marked done is lost. No value is ever made up.
- Faster: the interval's UPPER end is below 1. Not faster: its lower end is 1 or more. Else inconclusive.
- Not more than 5% slower: the UPPER end is at most 1.05. Fails: the LOWER end is above 1.05. Else inconclusive.
- Kept: the failed search ("no_way", one at a time) is faster and every place, at both batch sizes, is not more than 5%
  slower. Dropped: "no_way" is not faster, or any place fails. Anything else: inconclusive, with no second helping:
  a new run is the owner's call.
- A route or a number of cells that differs between the two sides in any sample is a fault: no verdict, whatever the
  times say. In the count run it is a fault when the memory asks the world MORE of any kind than no memory does.

Python 3.11 or later.
"""
import sys
from collections import namedtuple

import server_time as st

JOBS = 12
PLACES = ('no_way', 'long_way', 'uneven', 'small_pen')
BATCHES = (1, 25)
SAMPLES = {1: 200, 25: 40}
FAILED_SEARCH = ('no_way', 1)
SLOWER_LIMIT = 1.05

KEEP, DROP, INCONCLUSIVE, NO_VERDICT = 'keep', 'drop', 'inconclusive', 'no verdict'
FASTER, NOT_FASTER = 'faster', 'not faster'
HOLDS, FAILS = 'holds', 'fails'

Sample = namedtuple('Sample', 'place batch sample order with_ns without_ns identical expanded outcome steps')
CountRow = namedtuple('CountRow', 'place variant standing room across expanded outcome')
File = namedtuple('File', 'mode job done rows faults')


def parse(text):
    """One file: the notes ("# mode", "# job", "# done", "# fault") and its rows, by the mode's columns."""
    notes, rows, faults = {}, [], []
    for line in text.splitlines():
        if not line.strip():
            continue
        parts = line.split('\t')
        if parts[0].startswith('#'):
            key = parts[0][1:].strip()
            if key == 'fault':
                faults.append('\t'.join(parts[1:]))
            else:
                notes[key] = parts[1] if len(parts) > 1 else ''
            continue
        rows.append(parts)
    mode = notes.get('mode', '')
    if mode == 'time':
        rows = [Sample(r[0], int(r[1]), int(r[2]), r[3], int(r[4]), int(r[5]), int(r[6]), int(r[7]), r[8], int(r[9]))
                for r in rows]
    elif mode == 'count':
        rows = [CountRow(r[0], r[1], int(r[2]), int(r[3]), int(r[4]), int(r[5]), r[6]) for r in rows]
    return File(mode, int(notes.get('job', 0)), notes.get('done') == 'true', rows, faults)


def job_value(samples):
    """The median of the paired ratios with / without, or None if there is no sample or a time is not above 0."""
    if not samples or any(s.without_ns <= 0 or s.with_ns <= 0 for s in samples):
        return None
    return st.median([s.with_ns / s.without_ns for s in samples])


def is_complete(job_file):
    """Done, no fault line, and every place and batch size holds all its samples."""
    if not job_file.done or job_file.faults:
        return False
    for place in PLACES:
        for batch in BATCHES:
            held = {s.sample for s in job_file.rows if s.place == place and s.batch == batch}
            if held != set(range(SAMPLES[batch])):
                return False
    return True


def classify_faster(bounds):
    if bounds is None:
        return NO_VERDICT
    low, high = bounds
    return FASTER if high < 1.0 else NOT_FASTER if low >= 1.0 else INCONCLUSIVE


def classify_slower(bounds):
    if bounds is None:
        return NO_VERDICT
    low, high = bounds
    return HOLDS if high <= SLOWER_LIMIT else FAILS if low > SLOWER_LIMIT else INCONCLUSIVE


def judge_time(files):
    """files: the parsed time files. Returns (verdict, table, notes); table maps (place, batch) to
    (values, bounds, faster, slower)."""
    notes = []
    lost = [f.job for f in files if not is_complete(f)]
    usable = [f for f in files if is_complete(f)]
    if len(files) < JOBS:
        notes.append(f'{JOBS - len(files)} job(s) have no file')
    if lost:
        notes.append(f'lost jobs (not done, a fault, or samples missing): {sorted(lost)}')
    if any(not s.identical for f in usable for s in f.rows):
        return NO_VERDICT, {}, notes + ['FAULT: a route or a number of cells differs between the two sides']
    table = {}
    for place in PLACES:
        for batch in BATCHES:
            values = [job_value([s for s in f.rows if s.place == place and s.batch == batch]) for f in usable]
            values = [v for v in values if v is not None]
            bounds = st.interval(values)
            table[(place, batch)] = (values, bounds, classify_faster(bounds), classify_slower(bounds))
    return decide(table), table, notes


def decide(table):
    if any(entry[1] is None for entry in table.values()):
        return NO_VERDICT
    failed = table[FAILED_SEARCH][2]
    slower = [entry[3] for entry in table.values()]
    if failed == NOT_FASTER or FAILS in slower:
        return DROP
    if failed == FASTER and all(s == HOLDS for s in slower):
        return KEEP
    return INCONCLUSIVE


def judge_count(count_file):
    """Per place, the questions asked of the world with and without the memory. A fault if memory asks more."""
    result, faults = {}, []
    for place in PLACES:
        rows = [r for r in count_file.rows if r.place == place]
        by_variant = {v: {tuple(r[2:]) for r in rows if r.variant == v} for v in ('with', 'without')}
        if any(len(kinds) != 1 for kinds in by_variant.values()):
            faults.append(f'{place}: a side is missing or its repeats differ')
            continue
        with_row, without_row = (next(iter(by_variant[v])) for v in ('with', 'without'))
        if with_row[3:] != without_row[3:]:
            faults.append(f'{place}: cells or outcome differ between the sides')
        if any(w > o for w, o in zip(with_row[:3], without_row[:3])):
            faults.append(f'{place}: the memory asked the world more than no memory did')
        total_with, total_without = sum(with_row[:3]), sum(without_row[:3])
        result[place] = (with_row, without_row, total_with / total_without if total_without else None)
    return result, faults


def report(paths):
    parsed = [parse(open(p, encoding='utf-8').read()) for p in paths]
    times = [f for f in parsed if f.mode == 'time']
    counts = [f for f in parsed if f.mode == 'count']
    out = []
    if counts:
        result, faults = judge_count(counts[0])
        out.append('Questions to the world (standing, room, across, cells, outcome), with / without / ratio:')
        for place, (w, o, ratio) in result.items():
            out.append(f'  {place}: {w[:3]} / {o[:3]} / {"n/a" if ratio is None else f"{ratio:.3f}"}')
        out.extend(f'  FAULT {fault}' for fault in faults)
    verdict, table, notes = judge_time(times)
    out.append(f'Time, {len(times)} job file(s): verdict {verdict}')
    out.extend(f'  note: {note}' for note in notes)
    for (place, batch), (values, bounds, faster, slower) in table.items():
        shown = 'none' if bounds is None else f'{bounds[0]:.3f} to {bounds[1]:.3f}'
        out.append(f'  {place} x{batch}: {len(values)} jobs, ratio with/without {shown}; {faster}; 5% rule {slower}')
    return '\n'.join(out)


def main(argv):
    if len(argv) < 2:
        print(__doc__)
        return 2
    print(report(argv[1:]))
    return 0


if __name__ == '__main__':
    sys.exit(main(sys.argv))
