"""Server time, step 3 (issue #177, story S0.5.4): the tick time with 200 mobs of one goal-based type near one companion,
for 5 minutes, with the extra target rule and without it, on Paper or on NeoForge. It reads the files of the run's jobs
(Paper: `-PserverTime=<job> -PserverTimeMobs`; NeoForge: `runServerTimeMobs -PserverTime=<job>`; both write
`server-time-mobs.tsv`, and one judge reads both: the rules below are the same for both platforms), refuses a run whose mobs were not what it claims, and
prints the mean, the 95th percentile and the spread of the whole tick for each side. Nothing here is a measurement of
its own, and there is no pass line: the story sets none, a threshold is proposed at the gate (S0.7.2).

Usage: python spikes/server_time_mobs.py <file of job 1> ... <file of job 6>
       python spikes/server_time_mobs.py --rehearsal <file of one job>

Exit status: 0 the run was what it claims and the figures are printed; 1 it was not (the reasons are printed, and no
figure is to be quoted); 2 a wrong call. The rehearsal (a short file, "# rehearsal true") is judged by the same rules
on one job and prints no figure as a result.

The file of one job: "#" lines are tab separated notes ("# job", "# commit", "# step 3", "# rehearsal", "# scenes",
"# block order <sides>", "# block ticks", "# clock test <whole tick median without the wait, with it, the wait timed>",
"# fault <kind> <text>", "# mobs <scene> <block> <rule or norule> <spawned> <follow range>", "# done"); every other
line is one measured tick with the columns of ROW_COLUMNS.

What makes a run invalid (each is checked on every tick of every block, and every reason is printed, not the first):
- fewer than 200 mobs alive and within reach of the companion, or the companion dead or gone, in any tick;
- a body that did not grow one tick older in any tick;
- on the side "rule": not all 200 carry the rule in any tick, or the median tick of a block has fewer than 200 with the
  body as target;
- on the side "norule": any mob carries the rule, or any mob has the body as target, in any tick;
- a block with ticks missing, doubled or out of range, with a time that is not a finite number, or on the wrong side
  for the job's order; a fault line; a job that did not end with "done true"; a clock test that fails; a lost job.

One judging is of one platform's files: the whole tick of the two is not the same measurement (see WHOLE_TICK), so
their figures are never to be put side by side as equals. Python 3.11 or later.
"""
import math
import pathlib
import sys
from collections import namedtuple

sys.path.insert(0, str(pathlib.Path(__file__).parent))
import server_time as st  # noqa: E402  (the path line above has to come first)

MOBS = 200
COMPANIONS = 1
# Five minutes at 20 ticks a second.
BLOCK_TICKS = 6000
# Six jobs: each is one start of the server, with four blocks, two of each side; three start with the rule.
JOBS = 6
SIDES = ('rule', 'norule')
# The mobs must be within this many blocks of the companion: inside the zombie's follow range of 35 (the run writes the
# range it read; a range below this makes the run invalid) and beyond the floor's diagonal of 33.6, so a mob on the
# floor is in reach wherever the companion stands on it. "Near" is the layout's (farthest mob 15.3 blocks from the
# companion's start); this guard is that the mobs stay alive, on the floor and within the rule's reach.
REACH = 34.0
# On the side "rule" the companion has an opponent in every measured tick but a few: all 200 hunt it and the first reach
# it within the 100 ticks of settling. Own number, a Hypothesis: 1% of the block's ticks may lack one (60 of 6,000);
# more means it walked off or back (the leash, Stance.LEASH) and the block is not what it claims.
NO_OPPONENT_SHARE = 0.01
SCENE = 'mobs200'
STEP = '3'
# What each platform's "whole tick" is; the figures of two platforms are not comparable as equals.
PLATFORMS = {'paper': 'Paper', 'neoforge': 'NeoForge'}
WHOLE_TICK = {
    'paper': 'the server\'s own time for the whole tick (ServerTickEndEvent), scheduler tasks included',
    'neoforge': 'the run\'s own clock from the start of ServerTickEvent.Pre to the end of the last listener of '
                'ServerTickEvent.Post; it is not the server\'s own tick time, which is written before Post and would '
                'leave the companion out, and it lacks what the game does before Pre and after Post',
}

ROW_COLUMNS = ('job', 'scene', 'block', 'side', 'tick', 'own_ns', 'whole_ms', 'aged', 'opponent', 'walking',
               'searched', 'searching', 'said', 'gc_ms', 'mobs', 'carrying', 'targeting', 'companion', 'observing_ns',
               'damage_ns')
Row = namedtuple('Row', 'job scene block side tick own_ms whole_ms aged opponent walking searched searching said '
                 'gc_ms mobs carrying targeting companion observing_ms damage_ms')
Job = namedtuple('Job', 'number done clock faults rows notes commit step rehearsal scenes order block_ticks bad_rows '
                 'doubled platform', defaults=(0, frozenset(), 'paper'))
Spread = namedtuple('Spread', 'low high stdev')


# ---- the numbers ----

def percentile_95(values):
    """The value at rank 0.95 times the counted values, rounded up, counted from the lowest: the rank rule of
    server_time.percentile_99, in whole numbers so that no rounding of a fraction moves the rank."""
    ordered = sorted(values)
    rank = -(-95 * len(ordered) // 100)
    return ordered[rank - 1]


def spread(values):
    """Lowest, highest and the sample standard deviation (n - 1) of the values; the deviation needs two or more."""
    if len(values) < 2:
        return Spread(min(values), max(values), None)
    middle = st.mean(values)
    variance = sum((v - middle) ** 2 for v in values) / (len(values) - 1)
    return Spread(min(values), max(values), math.sqrt(variance))


# ---- reading a file ----

def parse_job(text):
    number, done, clock, faults, rows, notes = None, False, None, [], [], {}
    commit, step, rehearsal, scenes, order, block_ticks, bad_rows = '', '', False, '', (), 0, 0
    doubled = set()
    platform = 'paper'
    for line in text.splitlines():
        if not line.strip():
            continue
        if line.startswith('#'):
            parts = line[1:].lstrip().split('\t')
            key = parts[0]
            if key == 'job':
                number = int(parts[1])
            elif key == 'done':
                done = parts[1].strip() == 'true'
            elif key == 'clock test':
                clock = tuple(float(p) for p in parts[1:4])
            elif key == 'commit':
                commit = parts[1].strip()
            elif key == 'platform':
                platform = parts[1].strip()
            elif key == 'step':
                step = parts[1].strip()
            elif key == 'rehearsal':
                rehearsal = parts[1].strip() == 'true'
            elif key == 'scenes':
                scenes = parts[1].strip()
            elif key == 'block order':
                order = tuple(parts[1].strip().split(','))
            elif key == 'block ticks':
                block_ticks = int(parts[1])
            elif key == 'fault':
                faults.append((parts[1], parts[2] if len(parts) > 2 else ''))
            elif key == 'mobs':
                block = int(parts[2])
                if block in notes:
                    doubled.add(block)
                notes[block] = (parts[1], parts[3], int(parts[4]), float(parts[5]))
            continue
        cells = line.split('\t')
        if cells[0] == 'job':
            continue
        if len(cells) != len(ROW_COLUMNS):
            bad_rows += 1
            continue
        rows.append(Row(int(cells[0]), cells[1], int(cells[2]), cells[3], int(cells[4]), int(cells[5]) / 1e6,
                        float(cells[6]) if cells[6] != '' else None, *(int(c) for c in cells[7:14]),
                        *(int(c) for c in cells[14:18]),
                        int(cells[18]) / 1e6 if cells[18] != '' else None,
                        int(cells[19]) / 1e6 if cells[19] != '' else None))
    return Job(number, done, clock, faults, rows, notes, commit, step, rehearsal, scenes, order, block_ticks, bad_rows,
               frozenset(doubled), platform)


def expected_order(job):
    """The sides of the four blocks of a job: the order of step 1 (with, without, without, with in odd jobs, reversed
    in even ones, and the other way round in jobs 5 to 8), where "with" is "rule"."""
    if job.rehearsal:
        return SIDES
    return tuple('rule' if side == 'with' else 'norule' for side in st.block_sides(job.number))


def blocks_of(job):
    found = {}
    for row in job.rows:
        found.setdefault(row.block, []).append(row)
    return found


# ---- is it what it claims ----

def _count(rows, wrong):
    """(how many ticks fail, the first tick that fails, the worst value) for the rows a test says are wrong."""
    failing = [r for r in rows if wrong(r)]
    return len(failing), (min(r.tick for r in failing) if failing else None)


def block_problems(job, number, side, rows, ticks):
    """Every reason a block is not what it claims, as sentences; an empty list is a sound block."""
    problems = []
    where = f'job {job.number}, block {number} ({side})'
    if any(r.job != job.number or r.scene != SCENE or r.block != number for r in rows):
        problems.append(f'{where}: a row of another job, scene or block among its own')
    wrong_side = [r for r in rows if r.side != side]
    if wrong_side:
        problems.append(f'{where}: tick {wrong_side[0].tick} is "{wrong_side[0].side}", the order has "{side}"')
    if sorted(r.tick for r in rows) != list(range(1, ticks + 1)):
        problems.append(f'{where}: ticks missing, doubled or out of range (the block is {ticks} ticks)')
    times = [v for r in rows for v in (r.own_ms, r.whole_ms, r.observing_ms, r.damage_ms)]
    if not all(v is not None and st._finite(v) and v >= 0 for v in times):
        problems.append(f'{where}: a time that is missing, not finite or below zero')
    checks = (
        ('fewer than %d mobs alive and within reach' % MOBS, lambda r: r.mobs < MOBS),
        ('the companion dead or gone', lambda r: r.companion != 1),
        ('the body did not grow one tick older', lambda r: r.aged != COMPANIONS),
    )
    if side == 'rule':
        checks += (('not all %d mobs carry the rule' % MOBS, lambda r: r.carrying != MOBS),)
    else:
        checks += (('a mob carries the rule', lambda r: r.carrying != 0),
                   ('a mob has the companion\'s body as target', lambda r: r.targeting != 0))
    for text, wrong in checks:
        failing, first = _count(rows, wrong)
        if failing:
            problems.append(f'{where}: {text} in {failing} tick(s), the first at tick {first}')
    if side == 'rule' and rows:
        lacking = sum(1 for r in rows if r.opponent != 1)
        if lacking > NO_OPPONENT_SHARE * len(rows):
            problems.append(f'{where}: the companion has no opponent in {lacking} of {len(rows)} ticks, over '
                            f'{NO_OPPONENT_SHARE:.0%}: it was not fighting the hunters')
    if side == 'rule' and rows and st.median([r.targeting for r in rows]) != MOBS:
        problems.append(f'{where}: the median of the mobs that have the body as target is '
                        f'{st.median([r.targeting for r in rows])}, not {MOBS}; the lowest is '
                        f'{min(r.targeting for r in rows)}: the rule did not make 200 hunters')
    note = job.notes.get(number)
    if note is None:
        problems.append(f'{where}: no "# mobs" line')
    else:
        scene, noted_side, spawned, follow = note
        if number in job.doubled:
            problems.append(f'{where}: the "# mobs" line is written twice')
        if scene != SCENE or noted_side != side:
            problems.append(f'{where}: the "# mobs" line says {scene}, {noted_side}')
        if spawned != MOBS:
            problems.append(f'{where}: {spawned} mobs were made, not {MOBS}')
        if follow < REACH:
            problems.append(f'{where}: the mobs\' follow range is {follow}, below the {REACH} blocks of "within reach"')
    return problems


def job_problems(job, rehearsal):
    """Every reason a job is not a whole one, or is not what it claims."""
    name = f'job {job.number}'
    problems = []
    if job.number is None:
        return ['a file names no job']
    if not job.done:
        problems.append(f'{name}: the file does not end with "done true"')
    if not job.commit or job.commit.endswith('-dirty') or job.commit == 'unknown':
        problems.append(f'{name}: no clean commit in the file ("{job.commit}")')
    if job.step != STEP or job.scenes != SCENE:
        problems.append(f'{name}: not a step 3 file (step "{job.step}", scenes "{job.scenes}")')
    if job.rehearsal != rehearsal:
        problems.append(f'{name}: rehearsal is {job.rehearsal}, this judging is for rehearsal {rehearsal}')
    if job.block_ticks <= 0 or (not rehearsal and job.block_ticks != BLOCK_TICKS):
        problems.append(f'{name}: a block of {job.block_ticks} ticks, the run is {BLOCK_TICKS} (5 minutes)')
    if job.clock is None or len(job.clock) != 3 or not st.clock_test_passes(*job.clock):
        problems.append(f'{name}: the clock test is missing or failed: {job.clock}')
    for kind, text in job.faults:
        problems.append(f'{name}: fault "{kind}": {text}')
    if job.bad_rows:
        problems.append(f'{name}: {job.bad_rows} row(s) with the wrong number of columns')
    order = expected_order(job)
    if job.order != order:
        problems.append(f'{name}: the blocks run {list(job.order)}, the job\'s order is {list(order)}')
    blocks = blocks_of(job)
    for number in sorted(set(blocks) - set(range(1, len(order) + 1))):
        problems.append(f'{name}: rows of block {number}, which is not in the order')
    for number, side in enumerate(order, start=1):
        if number not in blocks:
            problems.append(f'{name}: block {number} ({side}) is missing')
            continue
        problems += block_problems(job, number, side, blocks[number], job.block_ticks)
    return problems


# ---- the figures ----

def block_figures(rows):
    """Mean and 95th percentile of the whole tick in ms, the longest tick, and the ticks over 50 ms."""
    whole = [r.whole_ms for r in rows]
    return (st.mean(whole), percentile_95(whole), max(whole), sum(1 for w in whole if w > st.SLOW_TICK_MS))


def side_rows(jobs, side):
    return [r for job in jobs.values() for r in job.rows if r.side == side]


def side_blocks(jobs, side):
    """One (job, block, rows) for each block of the side, in job and block order."""
    found = []
    for number in sorted(jobs):
        for block, rows in sorted(blocks_of(jobs[number]).items()):
            if rows and rows[0].side == side:
                found.append((number, block, rows))
    return found


def _fmt(spread_of, digits=4):
    sd = 'n/a' if spread_of.stdev is None else f'{spread_of.stdev:.{digits}f}'
    return f'{spread_of.low:.{digits}f} to {spread_of.high:.{digits}f}, sd {sd}'


def figure_lines(jobs):
    """The pooled figures of each side, the spread over its blocks, and the difference between the sides."""
    lines = ['| Side | Blocks | Ticks | Mean (ms) | 95th percentile (ms) | Mean of a block: range, sd | '
             '95th percentile of a block: range, sd | Ticks over 50 ms |', '|---|---|---|---|---|---|---|---|']
    pooled = {}
    for side in SIDES:
        blocks = side_blocks(jobs, side)
        whole = [r.whole_ms for r in side_rows(jobs, side)]
        if not whole:
            continue
        means = [block_figures(rows)[0] for _, _, rows in blocks]
        p95s = [block_figures(rows)[1] for _, _, rows in blocks]
        pooled[side] = (st.mean(whole), percentile_95(whole), means)
        lines.append(f'| {side} | {len(blocks)} | {len(whole)} | {pooled[side][0]:.4f} | {pooled[side][1]:.4f} | '
                     f'{_fmt(spread(means))} | {_fmt(spread(p95s))} | {sum(1 for w in whole if w > st.SLOW_TICK_MS)} |')
    if len(pooled) == len(SIDES):
        lines.append('')
        lines.append(f'The rule less no rule: mean {pooled["rule"][0] - pooled["norule"][0]:+.4f} ms, 95th percentile '
                     f'{pooled["rule"][1] - pooled["norule"][1]:+.4f} ms (pooled over all ticks of the side).')
        lines += job_difference_lines(jobs)
    return lines


def job_difference_lines(jobs):
    """Within one job, the mean of its blocks with the rule less the mean of its blocks without: the noise of one
    machine start shows here, since each job is one start."""
    differences = []
    for number in sorted(jobs):
        means = {side: [block_figures(rows)[0] for _, _, rows in side_blocks({number: jobs[number]}, side)]
                 for side in SIDES}
        if means['rule'] and means['norule']:
            differences.append(st.mean(means['rule']) - st.mean(means['norule']))
    if not differences:
        return []
    found = spread(differences)
    return [f'By job (the two blocks of each side of a start), the mean with the rule less without: '
            f'{", ".join(f"{d:+.4f}" for d in differences)} ms; range {found.low:+.4f} to {found.high:+.4f}, '
            f'sd {"n/a" if found.stdev is None else f"{found.stdev:.4f}"}.']


def collection_ms(ordered):
    """Garbage collection time inside a block: the running total the last tick wrote less the first tick's."""
    return ordered[-1].gc_ms - ordered[0].gc_ms


def block_table(jobs):
    lines = ['| Job | Block | Side | Mean (ms) | 95th percentile (ms) | Longest (ms) | Over 50 ms | Targeting, lowest | '
             'Targeting, median | No opponent (ticks) | Companion\'s own tick, mean (ms) | Collections in the block (ms) | '
             'Watching, median (ms) |', '|---|---|---|---|---|---|---|---|---|---|---|---|---|']
    for number in sorted(jobs):
        for block, rows in sorted(blocks_of(jobs[number]).items()):
            mean, p95, longest, slow = block_figures(rows)
            watching = st.median([r.observing_ms for r in rows])
            ordered = sorted(rows, key=lambda r: r.tick)
            targets = [r.targeting for r in rows]
            own = st.mean([r.own_ms for r in rows])
            alone = sum(1 for r in rows if r.opponent != 1) if rows[0].side == 'rule' else '-'
            lines.append(f'| {number} | {block} | {rows[0].side} | {mean:.4f} | {p95:.4f} | {longest:.4f} | {slow} | '
                         f'{min(targets)} | {st.median(targets)} | {alone} | {own:.4f} | {collection_ms(ordered)} | '
                         f'{watching:.4f} |')
    return lines


def report(jobs, rehearsal):
    """(the text, the problems). Figures are printed only for a run with no problem."""
    problems = []
    commits = {job.commit for job in jobs.values()}
    if len(commits) > 1:
        problems.append(f'the files name {len(commits)} different commits ({", ".join(sorted(commits))}): '
                        'one run measures one commit')
    platforms = {job.platform for job in jobs.values()}
    if len(platforms) > 1:
        problems.append(f'the files are of {len(platforms)} platforms ({", ".join(sorted(platforms))}): the whole tick '
                        'of two platforms is not one measurement, so one judging is of one platform')
    for platform in sorted(platforms - set(PLATFORMS)):
        problems.append(f'a file names the platform "{platform}", which is not one of {", ".join(sorted(PLATFORMS))}')
    if not rehearsal:
        for number in range(1, JOBS + 1):
            if number not in jobs:
                problems.append(f'job {number} is lost: a lost job is never judged round, the whole run is repeated')
    for number in sorted(jobs):
        problems += job_problems(jobs[number], rehearsal)
    platform = next(iter(platforms)) if len(platforms) == 1 else 'paper'
    title = ('Server time, step 3: 200 mobs of one type near one companion, with the hunting rule and without it, on '
             + PLATFORMS.get(platform, platform))
    lines = [title, f'Jobs in the judging: {len(jobs)} of {1 if rehearsal else JOBS}.']
    if problems:
        lines.append(f'INVALID: {len(problems)} problem(s). No figure of this run is to be quoted.')
        lines += [f'  - {p}' for p in problems]
        return '\n'.join(lines), problems
    lines.append('Every block was what it claims: in every tick 200 mobs alive and within reach, the companion there, '
                 'the rule carried by all on the side "rule" and by none on the side "norule".')
    if rehearsal:
        lines.append('Rehearsal: short blocks, no figure below is a result.')
    lines.append('')
    lines += figure_lines(jobs)
    lines.append('')
    lines += block_table(jobs)
    lines.append('')
    lines.append(f'Whole tick: {WHOLE_TICK.get(platform, "not known for this platform")}, in ms. Figures of another '
                 'platform are not comparable to these as equals. "Watching" is the time the '
                 'scene spent counting the mobs, inside the whole tick on both sides alike. "Collections" is the '
                 'server\'s garbage collection time (a running total in the file) within the block.')
    lines.append('No pass line: S0.5.4 sets none; a threshold is proposed at the gate (S0.7.2).')
    return '\n'.join(lines), problems


def main(argv):
    rehearsal = argv[:1] == ['--rehearsal']
    paths = argv[1:] if rehearsal else argv
    if not paths or (rehearsal and len(paths) != 1):
        print(__doc__)
        return 2
    jobs = {}
    for path in paths:
        with open(path, encoding='utf-8') as handle:
            job = parse_job(handle.read())
        if job.number is None or not 1 <= job.number <= (st.JOBS if rehearsal else JOBS) or job.number in jobs:
            print('a file names no job, a job outside 1 to %d, or one that came twice' % (st.JOBS if rehearsal else JOBS),
                  file=sys.stderr)
            return 2
        jobs[job.number] = job
    text, problems = report(jobs, rehearsal)
    print(text)
    return 1 if problems else 0


if __name__ == '__main__':
    sys.exit(main(sys.argv[1:]))
