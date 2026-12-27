"""Search cost, slice 1 (the memory), issue #458, docs/search-cost-design.md section 4: judges the files of the
twelve time jobs and of the count run that SearchCostRun wrote. Nothing here is a measurement of its own.

Usage: python spikes/search_cost.py <file> ...      (the files of the count run and of the time jobs, any order)

The rules, fixed before any data (the interval is that of docs/server-time-measurement-design.md, section 4):

Value and interval
- A job's value, for a place and a batch size (1 or 25 searches in a row), is the median of the paired ratios
  time with the memory / time without it, one ratio for each sample (both searches of a sample are one pair), not the
  ratio of two medians.
- The interval over the jobs: twelve values, the third lowest to the third highest (at least 96% sure for the median
  job, if the jobs are independent and alike); nine to eleven, the second lowest to the second highest. Per comparison,
  not for all together.
- Faster: the interval's UPPER end is below 1. Not faster: its lower end is 1 or more. Else inconclusive.
- Not more than 5% slower: the UPPER end is at most 1.05. Fails: the LOWER end is above 1.05. Else inconclusive.
- Kept: the failed search ("no_way", one at a time) is faster and every place, at both batch sizes, is not more than 5%
  slower. Dropped: "no_way" is not faster, or any place fails. Anything else: inconclusive, with no second helping:
  a new run is the owner's call. The raw times (median ns for one search, both sides) are reported beside the ratios.
  Also, for section 6 of docs/search-cost-design.md and deciding nothing here: the median time of one "no_way" search
  with the memory in each job, its interval across the jobs, twice the upper end, and "two together: under / over
  25 ms / inconclusive".

What makes a verdict at all (checked before any value is looked at)
- FAULT: any route or number of cells that differs between the two sides, or from the untimed reference, in any
  sample of any file, an unfinished one too; or a count file in which the memory asks the world more than no memory
  does, in any kind of question. A fault anywhere is the verdict of the whole report. Never KEEP beside it.
- INVALID: no verdict, whatever the times say, when any of these holds: the job ids of the time files are not unique
  and from 1 to 12 (a job with no file, or two files for one job); two time files from one machine; the files do not
  all come from one build (the "# build" line, never empty); a job not finished (perhaps too slow, as in the
  server-time method), except a finished job that says "# fault nonspeed": that job has no value, and with nine to
  eleven left the interval is the second to the second; fewer than nine give no verdict; a row that is not exactly
  once for each place, batch size and sample (200 samples at 1, 40 at 25); a time not above 0 (no job is taken
  out of one comparison only); an order of with and without that is not "with first when sample plus job is even";
  no count file, or two; a count that is not three repeats of each side for each place, finished, with no negative
  count; a scene fault line from the run (standable ground outside a floor).
- The scene must be what it says (declared here, before data): "no_way" and "small_pen" find no route (NO_ROUTE);
  "long_way" finds one of 46 to 60 steps (a wall to go round, at least 46 by Chebyshev distance); "uneven" finds one of
  28 to 80 steps. The cells looked at are one number for each place in every file, time and count.
  "no_way" is NOT the server-time scene: its floor holds fewer cells within reach than the 1,989 of that run, so
  nothing here says what 25 companions cost against the mark.

The exit status is 0 for keep, drop and inconclusive, 1 for fault and invalid, 2 for a wrong call.

Python 3.11 or later.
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
COUNT_REPEATS = 3
# The outcome of each scene, and for a route found the least and the most steps.
EXPECTED = {'no_way': ('NO_ROUTE', None), 'small_pen': ('NO_ROUTE', None),
            'long_way': ('FOUND', (46, 60)), 'uneven': ('FOUND', (28, 80))}

KEEP, DROP, INCONCLUSIVE, INVALID, FAULT = 'keep', 'drop', 'inconclusive', 'invalid', 'fault'
FASTER, NOT_FASTER = 'faster', 'not faster'
HOLDS, FAILS = 'holds', 'fails'
NO_VERDICT = INVALID

Sample = namedtuple('Sample', 'place batch sample order with_ns without_ns identical expanded outcome steps')
CountRow = namedtuple('CountRow', 'place variant standing room across expanded outcome')
File = namedtuple('File', 'mode job done rows faults build machine')


def parse(text):
    """One file: the notes ("# mode", "# job", "# build", "# machine", "# done", "# fault") and its rows."""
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
    return File(mode, int(notes.get('job', 0)), notes.get('done') == 'true', rows, faults, notes.get('build', ''),
                notes.get('machine', ''))


def job_value(samples):
    """The median of the paired ratios with / without, or None if there is no sample or a time is not above 0."""
    if not samples or any(s.without_ns <= 0 or s.with_ns <= 0 for s in samples):
        return None
    return st.median([s.with_ns / s.without_ns for s in samples])


def classify_faster(bounds):
    if bounds is None:
        return INVALID
    low, high = bounds
    return FASTER if high < 1.0 else NOT_FASTER if low >= 1.0 else INCONCLUSIVE


def classify_slower(bounds):
    if bounds is None:
        return INVALID
    low, high = bounds
    return HOLDS if high <= SLOWER_LIMIT else FAILS if low > SLOWER_LIMIT else INCONCLUSIVE


def decide(table):
    if any(entry[1] is None for entry in table.values()):
        return INVALID
    failed = table[FAILED_SEARCH][2]
    slower = [entry[3] for entry in table.values()]
    if failed == NOT_FASTER or FAILS in slower:
        return DROP
    if failed == FASTER and all(s == HOLDS for s in slower):
        return KEEP
    return INCONCLUSIVE


def scene_problems(place, outcome, steps):
    expected, span = EXPECTED[place]
    if outcome != expected:
        return [f'{place}: outcome {outcome}, expected {expected}']
    if span and not span[0] <= steps <= span[1]:
        return [f'{place}: {steps} steps, expected {span[0]} to {span[1]}']
    return []


def time_problems(f):
    """What is wrong with one finished time file, as texts; empty if it is sound."""
    problems = []
    if not 1 <= f.job <= JOBS:
        problems.append(f'job {f.job} is not from 1 to {JOBS}')
    seen = {}
    for s in f.rows:
        key = (s.place, s.batch, s.sample)
        seen[key] = seen.get(key, 0) + 1
    for place in PLACES:
        for batch in BATCHES:
            for sample in range(SAMPLES[batch]):
                if seen.get((place, batch, sample), 0) != 1:
                    problems.append(f'job {f.job}: {place} x{batch} sample {sample} is not there exactly once')
                    break
    if len(f.rows) != len(PLACES) * sum(SAMPLES.values()):
        problems.append(f'job {f.job}: {len(f.rows)} rows')
    if any(s.place not in EXPECTED or s.batch not in SAMPLES for s in f.rows):
        problems.append(f'job {f.job}: a row of no known place or batch')
        return problems
    if any(s.with_ns <= 0 or s.without_ns <= 0 for s in f.rows):
        problems.append(f'job {f.job}: a time that is not above 0')
    if any(s.order != ('with-first' if (s.sample + f.job) % 2 == 0 else 'without-first') for s in f.rows):
        problems.append(f'job {f.job}: the order of with and without does not alternate as declared')
    for place in PLACES:
        for s in (r for r in f.rows if r.place == place):
            problems.extend(scene_problems(place, s.outcome, s.steps))
            break
    if any(line.startswith('scene') or line.startswith('run') for line in f.faults):
        problems.append(f'job {f.job}: the run wrote a fault: {f.faults}')
    return problems


def count_problems(f):
    """(faults, problems) of a count file."""
    faults, problems = [], []
    if not f.done:
        problems.append('the count run did not finish')
    if f.faults:
        problems.append(f'the count run wrote a fault: {f.faults}')
    for place in PLACES:
        sides = {}
        for variant in ('with', 'without'):
            rows = [r for r in f.rows if r.place == place and r.variant == variant]
            if len(rows) != COUNT_REPEATS or len({tuple(r[2:]) for r in rows}) != 1:
                problems.append(f'count {place} {variant}: not {COUNT_REPEATS} equal repeats')
                break
            if any(min(r.standing, r.room, r.across, r.expanded) < 0 for r in rows):
                problems.append(f'count {place} {variant}: a negative count')
            sides[variant] = rows[0]
        else:
            w, o = sides['with'], sides['without']
            if (w.expanded, w.outcome) != (o.expanded, o.outcome):
                faults.append(f'count {place}: cells or outcome differ between the sides')
            for kind in ('standing', 'room', 'across'):
                if getattr(w, kind) > getattr(o, kind):
                    faults.append(f'count {place}: the memory asked {kind} {getattr(w, kind)} times, '
                                  f'no memory {getattr(o, kind)}')
            if w.outcome != EXPECTED[place][0]:
                problems.append(f'count {place}: outcome {w.outcome}, expected {EXPECTED[place][0]}')
    return faults, problems


def judge(files):
    """All the files, parsed. Returns (verdict, table, lines): the verdict of the whole report."""
    lines, faults, problems = [], [], []
    times = [f for f in files if f.mode == 'time']
    counts = [f for f in files if f.mode == 'count']
    for f in files:
        if f.mode not in ('time', 'count'):
            problems.append('a file that is neither a time nor a count file')
    # A fault anywhere, an unfinished file too.
    for f in times:
        if any(not s.identical for s in f.rows):
            faults.append(f'job {f.job}: a route or the cells differ between the two sides or from the reference')
    if len(counts) != 1:
        problems.append(f'{len(counts)} count files, one is needed')
    else:
        count_faults, count_issues = count_problems(counts[0])
        faults.extend(count_faults)
        problems.extend(count_issues)
    ids = [f.job for f in times]
    for job in sorted({j for j in ids if ids.count(j) > 1}):
        problems.append(f'job {job} has {ids.count(job)} files')
    for job in range(1, JOBS + 1):
        if job not in ids:
            problems.append(f'job {job} has no file (lost, perhaps too slow)')
    machines = [f.machine for f in times]
    if len(set(machines)) != len(machines) or not all(machines):
        problems.append('two time files come from one machine, or one names none')
    builds = {f.build for f in files}
    if len(builds) != 1 or '' in builds:
        problems.append(f'the files come from {len(builds)} builds, or name none: {sorted(builds)}')
    usable = []
    for f in times:
        if not f.done:
            problems.append(f'job {f.job} did not finish (perhaps too slow)')
            continue
        if any(line.startswith('nonspeed') for line in f.faults):
            lines.append(f'job {f.job} has no value: a fault that is not about speed')
            continue
        issues = time_problems(f)
        problems.extend(issues)
        if not issues:
            usable.append(f)
    expanded = {}
    for f in usable:
        for s in f.rows:
            expanded.setdefault(s.place, set()).add(s.expanded)
    for f in counts:
        for r in f.rows:
            expanded.setdefault(r.place, set()).add(r.expanded)
    for place, values in expanded.items():
        if len(values) > 1:
            problems.append(f'{place}: more than one number of cells looked at: {sorted(values)}')
    table = {}
    for place in PLACES:
        for batch in BATCHES:
            values = [job_value([s for s in f.rows if s.place == place and s.batch == batch]) for f in usable]
            bounds = st.interval(values)
            table[(place, batch)] = (values, bounds, classify_faster(bounds), classify_slower(bounds))
    # A job lost for a reason that is about speed gives no verdict; a job with no value for another reason is out of
    # the twelve, and with nine to eleven left the interval is the second to the second.
    if faults:
        verdict = FAULT
    elif problems or len(usable) < 9 or any(entry[1] is None for entry in table.values()):
        verdict = INVALID
    else:
        verdict = decide(table)
    lines = [f'FAULT: {t}' for t in faults] + [f'INVALID: {t}' for t in problems] + lines
    return verdict, table, lines, usable


def raw_times(usable):
    """Median time of one search in ns, with and without, over all samples of all usable jobs."""
    out = {}
    for place in PLACES:
        for batch in BATCHES:
            rows = [s for f in usable for s in f.rows if s.place == place and s.batch == batch]
            if rows:
                out[(place, batch)] = (st.median([s.with_ns / batch for s in rows]),
                                       st.median([s.without_ns / batch for s in rows]))
    return out


TOGETHER_MARK_MS = 25.0


def absolute_failed_search(usable):
    """For section 6 of the design: each job's median time in ms of one "no_way" search with the memory, the interval
    of it across the jobs, twice its upper end, and whether two together are under or over 25 ms or inconclusive.
    Decides nothing in the verdict. None if there is no interval."""
    values = [st.median([s.with_ns / 1e6 for s in f.rows if (s.place, s.batch) == FAILED_SEARCH]) for f in usable]
    bounds = st.interval(values)
    if bounds is None:
        return None
    low, high = bounds
    answer = 'under' if 2 * high <= TOGETHER_MARK_MS else 'over' if 2 * low > TOGETHER_MARK_MS else 'inconclusive'
    return values, bounds, 2 * high, answer


def report(paths):
    parsed = [parse(pathlib.Path(p).read_text(encoding='utf-8')) for p in paths]
    verdict, table, lines, usable = judge(parsed)
    out = [f'Verdict: {verdict}']
    out.extend(f'  {line}' for line in lines)
    raw = raw_times(usable)
    for (place, batch), (values, bounds, faster, slower) in table.items():
        shown = 'none' if bounds is None else f'{bounds[0]:.3f} to {bounds[1]:.3f}'
        times = raw.get((place, batch))
        shown_raw = '' if times is None else f'; one search {times[0]:.0f} ns with, {times[1]:.0f} ns without'
        out.append(f'  {place} x{batch}: {len(values)} jobs, ratio with/without {shown}; {faster}; 5% rule {slower}'
                   f'{shown_raw}')
    absolute = absolute_failed_search(usable)
    if absolute:
        values, (low, high), twice, answer = absolute
        out.append('No way, one search with the memory, median of each job (ms): '
                   + ', '.join(f'{v:.3f}' for v in values))
        out.append(f'  interval {low:.3f} to {high:.3f} ms; twice the upper end {twice:.3f} ms; '
                   f'two together: {answer} {TOGETHER_MARK_MS:.0f} ms' if answer != 'inconclusive'
                   else f'  interval {low:.3f} to {high:.3f} ms; twice the upper end {twice:.3f} ms; '
                   f'two together: inconclusive')
    for f in (f for f in parsed if f.mode == 'count' and f.rows):
        out.append('Questions to the world (standing, room, across; cells), with / without:')
        for place in PLACES:
            sides = {r.variant: r for r in f.rows if r.place == place}
            if len(sides) == 2:
                w, o = sides['with'], sides['without']
                out.append(f'  {place}: {(w.standing, w.room, w.across)} / {(o.standing, o.room, o.across)}; '
                           f'cells {w.expanded}')
    return '\n'.join(out), verdict


def main(argv):
    if len(argv) < 2:
        print(__doc__)
        return 2
    text, verdict = report(argv[1:])
    print(text)
    # A report that is a fault or invalid stops the step loudly: it is never taken for a result.
    return 1 if verdict in (FAULT, INVALID) else 0


if __name__ == '__main__':
    sys.exit(main(sys.argv))
