"""Server time of a companion's reflexes, step 1 (companions at rest, on Paper): validity, values, intervals and the
verdict, from the files the twelve jobs wrote. The rules are those of the design in pull request #429, sections 2 to 5;
nothing here is a measurement of its own.

Usage: python spikes/server_time.py <file of job 1> ... <file of job 12>

A job whose file is not given is a lost job. The report goes to standard output; the exit status is 0 whatever the
verdict is, 2 for a wrong call.

The file of one job (written by ServerTimeRun): lines that start with "#" are tab separated notes ("# job", "# clock
test <whole tick median without the wait, with it, the wait timed>", "# fault <kind [count block]> <text>", "# crowd
<count> <owners> <group size>", "# distance <text>", "# done"); every other line is one measured tick with the columns
of ROW_COLUMNS. A fault of kind "body" marks the block it names, which then has no value; it never stops a run. What
ended an unfinished job is not known to be anything but time, so it counts as perhaps too slow, whatever body faults it
holds.

Python 3.11 or later.
"""
import math
import sys
from collections import namedtuple

BLOCK_TICKS = 600
STEP_ONE_COUNT = 25
EPS = 1e-9
MARK_TYPICAL_MS = 2.5
DRIFT_LIMIT_MS = 0.5
# Own number: medians of the two orders, or of the four positions, that differ by more are flagged as a split.
SPLIT_LIMIT_MS = 0.5
CLOCK_LOW_MS, CLOCK_HIGH_MS = 4.5, 5.5
# The wait really made: the median own time of the waiting ticks less that of the idle ones, which is not nothing
# (about 1 microsecond), so a wait of exactly 5 ms can come out a hair under 5.0: the lower bound has a margin.
WAIT_LOW_MS, WAIT_HIGH_MS = 4.9, 5.5
JOBS = 12
SLOW_TICK_MS = 50.0

OK, MISSING, INVALID = 'ok', 'missing', 'invalid'
COMPLETE, PERHAPS_SLOW = 'complete', 'perhaps too slow'
WITHIN, OVER, INCONCLUSIVE, NO_VERDICT = 'within', 'over', 'inconclusive', 'no verdict'
ORDERS = (('with', 'without', 'without', 'with'), ('without', 'with', 'with', 'without'))
BASE_COUNTS = (1, 25, 50, 100)
# The counts every finished job must hold. A name of its own so that a test can ask for fewer; the run asks for
# all four.
REQUIRED_COUNTS = BASE_COUNTS
FIRST_REVERSED, LAST_REVERSED = 5, 8


def abba(job):
    """True if the job runs with, without, without, with. Odd jobs do, even jobs the reverse, but for jobs 5 to 8 the
    other way round: job 1 to 4 give the count 25 the positions 2, 1, 4, 3 and jobs 5 to 12 repeat them, so with the
    plain parity position and order could not be told apart (design, section 5 step 5)."""
    return (job % 2 == 1) != (FIRST_REVERSED <= job <= LAST_REVERSED)


def block_sides(job):
    return ORDERS[0 if abba(job) else 1]


def position_of(count, job):
    """Where the job puts a count among the four: 1 to 4. Each job starts one count further on."""
    start = (job - 1) % len(BASE_COUNTS)
    return (BASE_COUNTS[start:] + BASE_COUNTS[:start]).index(count) + 1

ROW_COLUMNS = ('job', 'count', 'block', 'side', 'tick', 'own_ns', 'whole_ms', 'aged', 'opponent', 'walking', 'searched',
               'searching', 'said', 'gc_ms')
Row = namedtuple('Row', 'job count block side tick own_ms whole_ms aged opponent walking searched searching said gc_ms')
Job = namedtuple('Job', 'number done clock faults rows crowd distance commit', defaults=((), '', ''))
Block = namedtuple('Block', 'state reason side rows')
JobValue = namedtuple('JobValue', 'typical slow search drift drift_abs mean_own p99_whole per_companion without_us '
                      'halves')
Status = namedtuple('Status', 'kind reason')
Verdict = namedtuple('Verdict', 'code question text values_used interval')


# ---- the numbers ----

def median(values):
    ordered = sorted(values)
    middle = len(ordered) // 2
    return ordered[middle] if len(ordered) % 2 else (ordered[middle - 1] + ordered[middle]) / 2


def percentile_99(values):
    """The value at rank 0.99 times the counted values, rounded up, counted from the lowest."""
    ordered = sorted(values)
    return ordered[math.ceil(0.99 * len(ordered)) - 1]


def interval(values):
    """Twelve values: third lowest to third highest. Nine to eleven: second lowest to second highest. Else none."""
    ordered = sorted(values)
    if len(ordered) == JOBS:
        return ordered[2], ordered[-3]
    if 9 <= len(ordered) < JOBS:
        return ordered[1], ordered[-2]
    return None


def mean(values):
    return sum(values) / len(values)


def clock_test_passes(without_wait_ms, with_wait_ms, waited_ms=None):
    """The whole tick must be longer by what the task waited. With the wait timed by the same clock (`waited_ms`), the
    wait itself must be 4.9 to 5.5 ms (a busy wait only overshoots; the idle tick's own time is subtracted, so 5.0
    would be luck), and the whole tick longer by it within 0.5 ms. Without it (an older file), the difference must be
    4.5 to 5.5 ms."""
    readings = (without_wait_ms, with_wait_ms) if waited_ms is None else (without_wait_ms, with_wait_ms, waited_ms)
    if not all(math.isfinite(r) and r >= 0 for r in readings):
        return False
    difference = with_wait_ms - without_wait_ms
    if waited_ms is None:
        return CLOCK_LOW_MS - EPS <= difference <= CLOCK_HIGH_MS + EPS
    return WAIT_LOW_MS - EPS <= waited_ms <= WAIT_HIGH_MS + EPS and abs(difference - waited_ms) <= 0.5 + EPS


# ---- reading a file ----

def parse_job(text):
    number, done, clock, faults, rows, crowd, distance, commit = None, False, None, [], [], [], '', ''
    for line in text.splitlines():
        if not line.strip():
            continue
        if line.startswith('#'):
            parts = line[1:].lstrip().split('\t')
            if parts[0] == 'job':
                number = int(parts[1])
            elif parts[0] == 'done':
                done = parts[1] == 'true'
            elif parts[0] == 'clock test':
                clock = tuple(float(p) for p in parts[1:4])
            elif parts[0] == 'commit':
                commit = parts[1].strip()
            elif parts[0] == 'crowd':
                crowd.append((int(parts[1]), int(parts[2]), int(parts[3])))
            elif parts[0] == 'distance':
                distance = parts[1]
            elif parts[0] == 'fault':
                faults.append((parts[1], parts[2] if len(parts) > 2 else ''))
            continue
        cells = line.split('\t')
        if cells[0] == 'job':
            continue
        rows.append(Row(int(cells[0]), int(cells[1]), int(cells[2]), cells[3], int(cells[4]), int(cells[5]) / 1e6,
                        float(cells[6]) if cells[6] != '' else None, *(int(c) for c in cells[7:13]),
                        int(cells[13]) if len(cells) > 13 and cells[13] != '' else 0))
    return Job(number, done, clock, faults, rows, tuple(crowd), distance, commit)


def classify_job(job):
    if job is None:
        return Status(PERHAPS_SLOW, 'no file')
    if job.done:
        return Status(COMPLETE, '')
    # Only what really ended the job may decide it. A fault of kind "body" never stops a run (it marks its block), so
    # it cannot explain a job that did not finish: a job that was too slow could be explained away by it.
    return Status(PERHAPS_SLOW, 'the file does not end with "done"')


def faulted_blocks(job, count):
    found = {}
    for kind, text in job.faults:
        words = kind.split()
        if words[0] == 'body' and len(words) == 3 and int(words[1]) == count:
            found[int(words[2])] = text
    return found


# ---- is it all there, and as scheduled ----

def _finite(value):
    return value is not None and math.isfinite(value)


def _block_problem(job, count, number, rows):
    """What is wrong with one block as a piece of the schedule, before any fault or rule of rest is looked at."""
    side = block_sides(job.number)[number - 1]
    for row in rows:
        if row.job != job.number or row.count != count or row.block != number:
            return f'a row of job {row.job}, count {row.count}, block {row.block} among its own'
        if row.side != side:
            return f'tick {row.tick} is "{row.side}", the schedule has "{side}"'
        if not _finite(row.own_ms) or not _finite(row.whole_ms):
            return f'tick {row.tick} has no finite time'
    if sorted(r.tick for r in rows) != list(range(1, BLOCK_TICKS + 1)):
        return 'ticks missing, doubled or out of range'
    return None


def completeness_problem(job):
    """The first thing that keeps a finished job from being a whole one, or None. Asked before any fault is read: a
    fault never makes up for what is missing (design, section 5, "A block is valid")."""
    if job.number is None or not 1 <= job.number <= JOBS:
        return 'no job number'
    if not job.commit or job.commit.endswith('-dirty') or job.commit == 'unknown':
        return f'no clean commit in the file ("{job.commit}")'
    if job.clock is None or len(job.clock) != 3:
        return 'no clock test with its timed wait'
    for row in job.rows:
        if row.count not in REQUIRED_COUNTS or not 1 <= row.block <= 4:
            return f'a row of count {row.count}, block {row.block}, which is not in the schedule'
    for count in REQUIRED_COUNTS:
        for number in range(1, 5):
            rows = [r for r in job.rows if r.count == count and r.block == number]
            if not rows:
                return f'count {count}, block {number} is missing'
            problem = _block_problem(job, count, number, rows)
            if problem:
                return f'count {count}, block {number}: {problem}'
    return None


# ---- one block, one job ----

def judge_blocks(job, count):
    """The four blocks of a count, 1 to 4, each with its state. Missing or not as scheduled comes before a fault."""
    faults = faulted_blocks(job, count)
    blocks = {}
    for number in range(1, 5):
        rows = sorted((r for r in job.rows if r.count == count and r.block == number), key=lambda r: r.tick)
        side = block_sides(job.number)[number - 1] if job.number else None
        problem = _block_problem(job, count, number, rows) if rows else 'no rows'
        if problem:
            state, reason = MISSING, problem
        elif number in faults:
            state, reason = INVALID, faults[number]
        else:
            state, reason = _at_rest(rows, count)
        blocks[number] = Block(state, reason, side, rows)
    return blocks


def _at_rest(rows, count):
    """Section 3, "At rest": all bodies grew older in each tick, no opponent, no walking, no search, no line said."""
    for row in rows:
        if row.aged != count:
            return INVALID, f'tick {row.tick}: {row.aged} of {count} bodies grew older'
        if row.opponent or row.walking or row.searched or row.said:
            return INVALID, f'tick {row.tick}: not at rest'
    return OK, ''


def job_value(job, count, check_at_rest=True):
    """The job's values for one count, or None if any of its four blocks has none."""
    blocks = judge_blocks(job, count)
    if any(b.state == MISSING or (check_at_rest and b.state == INVALID) for b in blocks.values()):
        return None
    wholes = {n: [r.whole_ms for r in blocks[n].rows] for n in blocks}
    withs = [n for n in blocks if blocks[n].side == 'with']
    withouts = [n for n in blocks if blocks[n].side == 'without']
    deltas = []
    for pair in ((1, 2), (3, 4)):
        w = next(n for n in pair if blocks[n].side == 'with')
        wo = next(n for n in pair if blocks[n].side == 'without')
        deltas.append(median(wholes[w]) - median(wholes[wo]))
    typical = mean(deltas)
    # Both raw differences, kept as they are: with less without in each half of the job (design, section 4).
    with_rows = [r for n in withs for r in blocks[n].rows]
    searching = [r for r in with_rows if r.searching == count]
    slow = percentile_99([r.own_ms for r in with_rows if r.searching != count])
    search = median([r.own_ms for r in searching]) if searching else None
    first, second = withouts[0], withouts[1]
    drift = median(wholes[first]) - median(wholes[second])
    mean_own = mean([mean([r.own_ms for r in blocks[n].rows]) for n in withs])
    p99_whole = (percentile_99([r.whole_ms for r in with_rows])
                 - percentile_99([r.whole_ms for n in withouts for r in blocks[n].rows]))
    without_us = median([r.whole_ms for n in withouts for r in blocks[n].rows])
    return JobValue(typical, slow, search, drift, abs(drift), mean_own, p99_whole, typical / count, without_us,
                    tuple(deltas))


# ---- all jobs ----

class Analysis:
    """What the jobs say of one count."""
    def __init__(self, count, jobs):
        self.count = count
        self.values = {n: job_value(j, count) for n, j in jobs.items() if j is not None and j.done}
        self.states = {n: [b.state for b in judge_blocks(j, count).values()]
                       for n, j in jobs.items() if j is not None and j.done}
        got = [v for v in self.values.values() if v is not None]
        for name in ('typical', 'slow', 'search', 'drift', 'drift_abs', 'mean_own', 'p99_whole', 'per_companion',
                     'without_us'):
            series = [getattr(v, name) for v in got if getattr(v, name) is not None]
            setattr(self, name + '_series', series)
            setattr(self, name + '_interval', interval(series))
        self.valid = len(got)
        self.without_us = median(self.without_us_series) if self.without_us_series else None


def counts_in(jobs):
    return sorted(REQUIRED_COUNTS)


def analyse(jobs):
    return {count: Analysis(count, jobs) for count in counts_in(jobs) or [STEP_ONE_COUNT]}


def verdict(jobs):
    """The questions of section 4, in their order, for the typical tick at 25 (step 1)."""
    statuses = {n: classify_job(jobs.get(n)) for n in range(1, JOBS + 1)}
    done = {n: j for n, j in jobs.items() if j is not None and j.done}
    # Question 1, in this order: is every finished job whole and as scheduled (before any fault is read), do the jobs
    # come from one build, and did the clock pass its test.
    for n, job in sorted(done.items()):
        problem = completeness_problem(job)
        if problem:
            return Verdict(NO_VERDICT, 1, f'job {n}: {problem}: mend, run all anew', 0, None)
    commits = {j.commit for j in jobs.values() if j is not None}
    if len(commits) > 1:
        return Verdict(NO_VERDICT, 1, f'the jobs come from {len(commits)} builds: {sorted(commits)}', 0, None)
    for n, job in sorted((n, j) for n, j in jobs.items() if j is not None):
        if job.clock is not None and not clock_test_passes(*job.clock):
            return Verdict(NO_VERDICT, 1, f'job {n}: the clock did not pass its test: mend, run all anew', 0, None)
    slow_jobs = [n for n, s in statuses.items() if s.kind == PERHAPS_SLOW]
    analysis = Analysis(STEP_ONE_COUNT, jobs)
    if slow_jobs:
        return Verdict(NO_VERDICT, 2, f'job(s) {slow_jobs} lost, and may have been too slow', analysis.valid, None)
    if analysis.valid < 9:
        return Verdict(NO_VERDICT, 2, f'the scene is valid in {analysis.valid} jobs, nine are needed', analysis.valid,
                       None)
    drift = analysis.drift_interval
    if drift[0] < -DRIFT_LIMIT_MS - EPS or drift[1] > DRIFT_LIMIT_MS + EPS:
        return Verdict(NO_VERDICT, 3, f'too much drift: interval {drift[0]:.3f} to {drift[1]:.3f} ms', analysis.valid,
                       analysis.typical_interval)
    low, high = analysis.typical_interval
    if high <= MARK_TYPICAL_MS + EPS:
        return Verdict(WITHIN, 4, f'upper end {high:.3f} ms is at or below the mark {MARK_TYPICAL_MS} ms',
                       analysis.valid, (low, high))
    if low > MARK_TYPICAL_MS + EPS:
        return Verdict(OVER, 5, f'lower end {low:.3f} ms is above the mark {MARK_TYPICAL_MS} ms', analysis.valid,
                       (low, high))
    return Verdict(INCONCLUSIVE, 5, f'interval {low:.3f} to {high:.3f} ms holds the mark {MARK_TYPICAL_MS} ms',
                   analysis.valid, (low, high))


# ---- the report ----

def _span(found):
    return 'no interval (fewer than nine values)' if found is None else f'{found[0]:.4f} to {found[1]:.4f} ms'


def split_lines(a):
    """The typical tick at 25 by the order of the blocks and by the count's position, beside the verdict, which is
    drawn from all jobs. A split is only flagged: nothing is left out (design, section 5, step 5)."""
    if a is None:
        return []
    got = {n: v.typical for n, v in a.values.items() if v is not None}
    by_order = {'ABBA': [], 'BAAB': []}
    by_position = {p: [] for p in range(1, len(BASE_COUNTS) + 1)}
    for n, typical in sorted(got.items()):
        by_order['ABBA' if abba(n) else 'BAAB'].append(typical)
        by_position[position_of(STEP_ONE_COUNT, n)].append(typical)
    lines = ['', f'count {STEP_ONE_COUNT}, typical tick by the order of the blocks and by the count\'s position '
             '(shown beside the verdict; nothing is left out):']
    medians = []
    for name, values in by_order.items():
        lines.append(f'  order {name}: {len(values)} jobs, median '
                     + (f'{median(values):.4f} ms' if values else 'none') + f', values {sorted(values)}')
        medians += [median(values)] if values else []
    order_gap = max(medians) - min(medians) if len(medians) == 2 else 0.0
    position_medians = []
    for position, values in by_position.items():
        lines.append(f'  position {position}: {len(values)} jobs, median '
                     + (f'{median(values):.4f} ms' if values else 'none') + f', values {sorted(values)}')
        position_medians += [median(values)] if values else []
    position_gap = max(position_medians) - min(position_medians) if position_medians else 0.0
    if order_gap > SPLIT_LIMIT_MS + EPS or position_gap > SPLIT_LIMIT_MS + EPS:
        lines.append(f'  SPLIT, flagged for the owner: the medians differ by {order_gap:.4f} ms by order and '
                     f'{position_gap:.4f} ms by position (own limit {SPLIT_LIMIT_MS} ms, the drift limit)')
    else:
        lines.append(f'  no split: {order_gap:.4f} ms by order, {position_gap:.4f} ms by position '
                     f'(own limit {SPLIT_LIMIT_MS} ms)')
    return lines


def report(jobs, result):
    lines = [f'VERDICT: {result.code} (question {result.question}): {result.text}',
             'Step 1, companions at rest, on Paper. Judged on the typical tick at 25 only.',
             '']
    for count, a in analyse(jobs).items():
        lines += [f'count {count}: valid in {a.valid} of {JOBS} jobs',
                  f'  typical tick:       {_span(a.typical_interval)}',
                  f'  slow tick:          {_span(a.slow_interval)}',
                  f'  per companion:      {_span(a.per_companion_interval)} (typical tick over the count)',
                  f'  mean own time:      {_span(a.mean_own_interval)} (shown only, no mark)',
                  f'  p99 whole tick:     {_span(a.p99_whole_interval)} (with less without; shown only, no mark)',
                  f'  drift, signed:      {_span(a.drift_interval)}',
                  f'  drift, unsigned:    {_span(a.drift_abs_interval)}',
                  '  used without us (median whole tick, without blocks): '
                  + ('none' if a.without_us is None else f'{a.without_us:.3f} ms')]
    analysis = analyse(jobs)
    lines += ['', 'both raw differences of each job (with less without, whole tick, ms, as measured):']
    for count, a in analysis.items():
        for n in sorted(a.values):
            v = a.values[n]
            if v is not None:
                lines.append(f'  count {count}, job {n}: {v.halves[0]!r} and {v.halves[1]!r}')
    lines += split_lines(analysis.get(STEP_ONE_COUNT))
    shown = next((j for j in jobs.values() if j is not None and j.crowd), None)
    if shown is not None:
        lines += ['', 'the crowd (from the file of the first job that has it):']
        lines += [f'  count {c}: {o} owner(s), group size {g}' for c, o, g in shown.crowd]
        lines.append(f'  distances: {shown.distance}')
    lines += ['', 'blocks that are not valid, and why:']
    invalid = [f'  job {n}, count {c}, block {b}: {blk.state}: {blk.reason}'
               for n, j in sorted(jobs.items()) if j is not None and j.done
               for c in counts_in(jobs) for b, blk in judge_blocks(j, c).items() if blk.state != OK]
    lines += invalid or ['  none']
    lines += ['', f'ticks over {SLOW_TICK_MS:.0f} ms of the whole tick, by side (all kept in):']
    for side in ('with', 'without'):
        over = sum(1 for j in jobs.values() if j is not None for r in j.rows
                   if r.side == side and r.whole_ms is not None and r.whole_ms > SLOW_TICK_MS)
        lines.append(f'  {side}: {over}')
    lines += ['', 'every start:']
    for n in range(1, JOBS + 1):
        job = jobs.get(n)
        status = classify_job(job)
        if job is None:
            lines.append(f'  job {n}: no file ({status.kind})')
        else:
            clock = 'none' if job.clock is None else f'{job.clock[1] - job.clock[0]:.2f} ms'
            lines.append(f'  job {n}: {status.kind}{": " + status.reason if status.reason else ""}; clock test '
                         f'difference {clock}; faults {len(job.faults)}')
    return '\n'.join(lines)


def main(argv):
    if not argv:
        print(__doc__)
        return 2
    jobs = {}
    for path in argv:
        with open(path, encoding='utf-8') as handle:
            job = parse_job(handle.read())
        if job.number is None or not 1 <= job.number <= JOBS or job.number in jobs:
            print('a file names no job, a job outside 1 to 12, or one that came twice', file=sys.stderr)
            return 2
        jobs[job.number] = job
    print(report(jobs, verdict(jobs)))
    return 0


if __name__ == '__main__':
    sys.exit(main(sys.argv[1:]))
