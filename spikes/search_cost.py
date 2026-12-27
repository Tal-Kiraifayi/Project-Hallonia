"""Search cost, slice 1 (the memory), issue #458, docs/search-cost-design.md section 4: judges the files of the
twelve time jobs and of the count run that SearchCostRun wrote. Nothing here is a measurement of its own.

Usage: python spikes/search_cost.py <file> ...      (the count file and the twelve time files, any order)
Exit status: 0 for keep, drop and inconclusive; 1 for fault and invalid; 2 for a wrong call. Python 3.11 or later.

Rules, fixed before any data (the interval is that of docs/server-time-measurement-design.md, section 4):
- A job's value for a place and a batch size (1 or 25 searches in a row) is the median of the paired ratios
  time with the memory / time without it, one for each sample, not the ratio of two medians. The interval over the
  twelve jobs is the third lowest to the third highest, for each comparison on its own.
- Faster: the upper end is below 1. Not faster: the lower end is 1 or more. Not more than 5% slower: the upper end is at
  most 1.05; it fails when the lower end is above 1.05. Kept: "no_way" with one search is faster and all eight
  comparisons hold. Dropped: "no_way" is not faster, or any comparison fails. Else inconclusive: a new run is the
  owner's call.
- FAULT, the verdict of the whole report and never KEEP beside it: any row of any file, an unfinished one too, whose
  route differs from the reference (identical not 1), or a count file in which the memory asks the world more of any
  kind than no memory does.
- INVALID, whatever the times say: anything else wrong. All twelve time jobs (ids 1 to 12, each once) and one count
  file, all finished, or the whole run is repeated; no exclusion, nothing judged on fewer. Exactly one trial build, one
  measured commit, one run id and one attempt in every file. Every row exactly once (200 samples at one search, 40 at
  25; the count file 24 rows), times above 0, the order alternating (with first when sample plus job is even). Known
  header keys only, each once; no fault line. Every row of every file holds the frozen value of its place (FROZEN
  below: outcome, steps, cells looked at), taken from the untimed count run before the timed one; other values
  refuse, and are never widened afterwards.
- Reported beside the verdict: the raw times, the ratios split by order (diagnosis, never a selection), and for section
  6 of the design the median time of one "no_way" search with the memory of each job, its interval, twice the upper
  end (a projection, not two searches measured together, and not the "No way" retest) and whether it is over 25 ms.
"""
import pathlib
import sys
from collections import namedtuple

import server_time as st

JOBS = 12
PLACES = ('no_way', 'long_way', 'uneven', 'small_pen')
BATCHES = (1, 25)
SAMPLES = {1: 200, 25: 40}
FAILED_SEARCH = ('no_way', 1)
SLOWER_LIMIT = 1.05
MARK_MS = 25.0
COUNT_REPEATS = 3
# Place -> (outcome, steps, cells looked at): from the count run of 52909733 on a PC, 2026-12-27, untimed; every row of
# every file must hold exactly these, never widened afterwards. The two failed scenes are size-checked by their cells:
# 1,496 for "no_way" (fewer than the 1,989 of the server-time scene, so not its mark) and 25 for "small_pen".
FROZEN = {'no_way': ('NO_ROUTE', 0, 1496), 'long_way': ('FOUND', 46, 565), 'uneven': ('FOUND', 26, 204),
          'small_pen': ('NO_ROUTE', 0, 25)}
# "machine" is known and never compared: it is for diagnosis, the job number decides who is who.
# Exactly the keys SearchCostRun writes (a test reads them out of its source): the plugin version is not compared.
KNOWN = {'mode', 'job', 'version', 'java', 'processor', 'build', 'machine', 'measured', 'run', 'attempt', 'done'}

KEEP, DROP, INCONCLUSIVE, INVALID, FAULT = 'keep', 'drop', 'inconclusive', 'invalid', 'fault'
FASTER, NOT_FASTER, HOLDS, FAILS = 'faster', 'not faster', 'holds', 'fails'

Sample = namedtuple('Sample', 'place batch sample order with_ns without_ns identical expanded outcome steps')
CountRow = namedtuple('CountRow', 'place variant standing room across expanded outcome steps identical')
File = namedtuple('File', 'mode job done rows faults notes bad')


def parse(text):
    """One file: its notes (each key once, known keys only), fault lines and rows, by the mode's columns."""
    notes, rows, faults, bad = {}, [], [], []
    for line in text.splitlines():
        parts = line.split('\t')
        if not line.strip():
            continue
        if not parts[0].startswith('#'):
            rows.append(parts)
            continue
        key = parts[0][1:].strip()
        if key == 'fault':
            faults.append('\t'.join(parts[1:]))
        elif key not in KNOWN or key in notes:
            bad.append(f'{"unknown" if key not in KNOWN else "doubled"} header "{key}"')
        else:
            notes[key] = parts[1] if len(parts) > 1 else ''
    mode = notes.get('mode', '')
    try:
        if mode == 'time':
            rows = [Sample(r[0], *(int(x) for x in r[1:3]), r[3], *(int(x) for x in r[4:8]), r[8], int(r[9]))
                    for r in rows]
        elif mode == 'count':
            rows = [CountRow(r[0], r[1], *(int(x) for x in r[2:6]), r[6], int(r[7]), int(r[8])) for r in rows]
    except (ValueError, IndexError):
        bad.append('a row that cannot be read')
        rows = []
    job = notes.get('job', '')
    if not job.isdigit():
        bad.append(f'the job number "{job}" is not a number')
    return File(mode, int(job) if job.isdigit() else 0, notes.get('done') == 'true', rows, faults, notes, bad)


def job_value(samples):
    """The median of the paired ratios with / without, or None if there is no sample or a time is not above 0."""
    if not samples or any(s.without_ns <= 0 or s.with_ns <= 0 for s in samples):
        return None
    return st.median([s.with_ns / s.without_ns for s in samples])


def classify_faster(bounds):
    low, high = bounds
    return FASTER if high < 1.0 else NOT_FASTER if low >= 1.0 else INCONCLUSIVE


def classify_slower(bounds):
    low, high = bounds
    return HOLDS if high <= SLOWER_LIMIT else FAILS if low > SLOWER_LIMIT else INCONCLUSIVE


def decide(table):
    failed = table[FAILED_SEARCH][2]
    slower = [entry[3] for entry in table.values()]
    if failed == NOT_FASTER or FAILS in slower:
        return DROP
    return KEEP if failed == FASTER and all(s == HOLDS for s in slower) else INCONCLUSIVE


def frozen_problems(f):
    """Every row holds its place's frozen outcome, steps and cells; the frozen values are all there."""
    if set(FROZEN) != set(PLACES):
        return ['the values of the scenes are not frozen yet (FROZEN: from the untimed count run)']
    return sorted({f'{r.place}: {(r.outcome, r.steps, r.expanded)} is not the frozen {FROZEN[r.place]}'
                   for r in f.rows if r.place in FROZEN and (r.outcome, r.steps, r.expanded) != FROZEN[r.place]})


def time_problems(f):
    """What is wrong with one time file, as texts; empty if it is sound."""
    problems = [f'job {f.job}: {t}' for t in f.bad + [f'fault line {x}' for x in f.faults]]
    if not f.done:
        problems.append(f'job {f.job} did not finish')
    if not 1 <= f.job <= JOBS:
        problems.append(f'job {f.job} is not from 1 to {JOBS}')
    wanted = {(p, b, n) for p in PLACES for b in BATCHES for n in range(SAMPLES[b])}
    if sorted((s.place, s.batch, s.sample) for s in f.rows) != sorted(wanted):
        problems.append(f'job {f.job}: the rows are not each place, batch size and sample exactly once')
        return problems
    if any(s.with_ns <= 0 or s.without_ns <= 0 for s in f.rows):
        problems.append(f'job {f.job}: a time that is not above 0')
    if any(s.order != ('with-first' if (s.sample + f.job) % 2 == 0 else 'without-first') for s in f.rows):
        problems.append(f'job {f.job}: the order of with and without does not alternate as declared')
    return problems + [f'job {f.job}: {t}' for t in frozen_problems(f)]


def count_problems(f):
    """(faults, problems) of the count file."""
    faults, problems = [], [f'count: {t}' for t in f.bad + [f'fault line {x}' for x in f.faults]]
    if not f.done:
        problems.append('count: not finished')
    keys = sorted((r.place, r.variant) for r in f.rows)
    if keys != sorted((p, v) for p in PLACES for v in ('with', 'without') for _ in range(COUNT_REPEATS)):
        return faults, problems + ['count: not three rows for each side of each place']
    if any(min(r.standing, r.room, r.across) < 0 for r in f.rows):
        problems.append('count: a negative count')
    problems += [f'count: {t}' for t in frozen_problems(f)]
    for place in PLACES:
        w, o = (sorted({tuple(r[2:6]) for r in f.rows if (r.place, r.variant) == (place, v)})
                for v in ('with', 'without'))
        if len(w) != 1 or len(o) != 1:
            problems.append(f'count {place}: the repeats of a side differ')
        elif any(a > b for a, b in zip(w[0][:3], o[0][:3])):
            faults.append(f'count {place}: the memory asked more than no memory: {w[0][:3]} against {o[0][:3]}')
    return faults, problems


def judge(files):
    """The parsed files. Returns (verdict, table, lines, usable) for the whole report."""
    times = [f for f in files if f.mode == 'time']
    counts = [f for f in files if f.mode == 'count']
    faults = [f'job {f.job}: a route differs from the reference' for f in times
              if any(s.identical != 1 for s in f.rows)]
    problems = [f'a file of mode "{f.mode}"' for f in files if f.mode not in ('time', 'count')]
    if len(counts) != 1:
        problems.append(f'{len(counts)} count files, one is needed')
    else:
        count_faults, count_issues = count_problems(counts[0])
        faults += count_faults + (['count: a route differs from the reference'] if any(
            r.identical != 1 for r in counts[0].rows) else [])
        problems += count_issues
    ids = [f.job for f in times]
    problems += [f'job {j} has {ids.count(j)} files' for j in sorted({j for j in ids if ids.count(j) > 1})]
    problems += [f'job {j} has no file (lost: the whole run is repeated)' for j in range(1, JOBS + 1) if j not in ids]
    for key in ('build', 'measured', 'run', 'attempt'):
        values = {f.notes.get(key, '') for f in files}
        if len(values) != 1 or '' in values:
            problems.append(f'the files name {len(values)} values of "{key}", or none: {sorted(values)}')
    usable = []
    for f in times:
        issues = time_problems(f)
        problems += issues
        if not issues:
            usable.append(f)
    table = {}
    for place in PLACES:
        for batch in BATCHES:
            values = [job_value([s for s in f.rows if (s.place, s.batch) == (place, batch)]) for f in usable]
            bounds = st.interval(values) if len(values) == JOBS else None
            table[(place, batch)] = (values, bounds) + ((classify_faster(bounds), classify_slower(bounds)) if bounds
                                                         else (INVALID, INVALID))
    if faults:
        verdict = FAULT
    elif problems or any(entry[1] is None for entry in table.values()):
        verdict = INVALID
    else:
        verdict = decide(table)
    return verdict, table, [f'FAULT: {t}' for t in faults] + [f'INVALID: {t}' for t in problems], usable


def absolute_failed_search(usable):
    """For section 6 of the design, deciding nothing here: (each job's median ms, interval, twice the upper end,
    under / over / inconclusive against 25 ms), or None without an interval."""
    values = [st.median([s.with_ns / 1e6 for s in f.rows if (s.place, s.batch) == FAILED_SEARCH]) for f in usable]
    bounds = st.interval(values) if len(values) == JOBS else None
    if bounds is None:
        return None
    twice = 2 * bounds[1]
    return values, bounds, twice, 'under' if twice <= MARK_MS else 'over' if 2 * bounds[0] > MARK_MS else 'inconclusive'


def report(paths):
    verdict, table, lines, usable = judge([parse(pathlib.Path(p).read_text(encoding='utf-8')) for p in paths])
    out = [f'Verdict: {verdict}'] + [f'  {line}' for line in lines]
    for (place, batch), (values, bounds, faster, slower) in table.items():
        rows = [s for f in usable for s in f.rows if (s.place, s.batch) == (place, batch)]
        shown = 'none' if bounds is None else f'{bounds[0]:.3f} to {bounds[1]:.3f}'
        text = f'  {place} x{batch}: {len(values)} jobs, ratio with/without {shown}; {faster}; 5% rule {slower}'
        if rows:
            split = {o: st.median([s.with_ns / s.without_ns for s in rows if s.order == o]) for o in
                     ('with-first', 'without-first')}
            text += (f'; one search {st.median([s.with_ns / batch for s in rows]):.0f} ns with, '
                     f'{st.median([s.without_ns / batch for s in rows]):.0f} ns without; '
                     f'ratio with first {split["with-first"]:.3f}, without first {split["without-first"]:.3f}'
                     ' (diagnosis)')
        out.append(text)
    absolute = absolute_failed_search(usable)
    if absolute:
        values, (low, high), twice, answer = absolute
        out.append('  No way, one search with the memory, median of each job (ms): '
                   + ', '.join(f'{v:.3f}' for v in values))
        asked = 'asked' if twice > MARK_MS else 'not asked'
        out.append(f'  interval {low:.3f} to {high:.3f} ms; twice the upper end {twice:.3f} ms is a projection, '
                   f'not two searches measured together; two together: {answer} {MARK_MS:.0f} ms; '
                   f'design section 6 asks for turns when it is over {MARK_MS:.0f} ms: {asked}')
    return '\n'.join(out), verdict


def main(argv):
    if len(argv) < 2:
        print(__doc__)
        return 2
    text, verdict = report(argv[1:])
    print(text)
    return 1 if verdict in (FAULT, INVALID) else 0


if __name__ == '__main__':
    sys.exit(main(sys.argv))
