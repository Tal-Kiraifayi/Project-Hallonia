"""TRIAL (branch trial/shut-in-cost, never merged): is giving up early on a goal that is shut in kept? Judges the files
of the twelve time jobs that SearchCostRun wrote, by the rule in pull request #582 (2027-01-02), fixed before any time
was taken and changed once after the first measurement (below). Nothing here is a measurement of its own.

Usage: python spikes/shut_in_cost.py <file> ...      (the time files, any order)
Exit status: 0 for KEEP and NOT KEPT; 1 for INVALID; 2 for a wrong call. Python 3.11 or later.

The rule. Keep it only if, on paired runs over at least ten valid jobs:
1. each scene with a shut-in goal of up to 150 cells takes at most half the time it took;
2. a long way that exists, and a shut-in goal of more than 150 cells, take at most 1.25 times as long, and at most 1 ms
   more for one search;
3. an open way of up to 64 cells takes at most 1.05 times as long;
4. every scene gives the same route as before.
Otherwise it is not merged, or the look starts later and is measured again.

CHANGED AFTER THE FIRST MEASUREMENT (run 53272287988, NOT KEPT; the PO, 2027-01-02): point 1 said "up to 200 cells" and
point 2 "more than 200"; both now say 150. This narrows what is promised and loosens no limit on time: every ratio and the
1 ms stay. A room of 150 to 200 cells is no longer seen early. The look now starts at 384 cells, where it was 64, and ends
once it has found more than 150, where it was 200 looked beyond.

Amended before any time was taken (the PO, 2027-01-02): point 1 first spoke of every shut-in goal. The look back ended at
200 cells then, so a larger goal couldn't be seen to be shut in, and no time could have met that point. Its cost is bounded as a
long way's is.

How it is read here, fixed before any time was taken too:
- A job's value for a scene is the median over its 200 pairs: of the ratio, early / full, and of the difference, early -
  full, in milliseconds ("early" gives up early, "full" is the search as before). The interval over the jobs is that of
  server_time.interval: third lowest to third highest of twelve, second lowest to second highest of ten or eleven.
- A limit holds when the UPPER end of the interval is at or under it. An interval across a limit doesn't hold: the rule
  says "keep it only if". So there is no "inconclusive".
- KEEP: every scene holds its point, the same route everywhere. NOT KEPT: anything else on ten or more valid jobs.
- The same route: the same steps, and a way from both or from neither; "out of budget" may become "no route" (section 9
  of docs/search-cost-design.md). One row of any file with another route, an unfinished file's too, is NOT KEPT, however
  many jobs are valid.
- A job is valid when its file is finished, has a known header, no fault line, and each scene and sample once, with
  times above 0 and the order alternating as declared. How long anything took is never a reason. A job that isn't valid,
  or has no file, is named and left out.
- INVALID, nothing judged: fewer than ten valid jobs, a job with two files, valid files of more than one build, commit,
  run or attempt, or a scene that isn't what its point speaks of (SCENES) or not the same in every job.
- The cells expected come from a copy of the search outside the build, and from the run of slice 1. Others are shown and
  decide nothing.

Expected (Hypothesis), said before the second run: KEEP, every point holds. Ratios: closed_box about 0.36, walled_cell and
fence_pen about 0.20, goal_in_air about 0.19, long_way about 1.10 (0.32 to 0.51 ms more), uneven and open_way about 1.0 (no
look takes place), large_shut_in about 1.04. large_shut_in has the thinnest margin: 0.47 to 0.78 ms more, and in the slowest
job 0.92 of the 1.0 ms allowed.
"""
import pathlib
import sys
from collections import namedtuple

import server_time as st

JOBS = 12
VALID_JOBS_NEEDED = 10
SAMPLES = 200
SHORT_WAY_CELLS = 64
HALF, LONG_WAY, SHORT_WAY = 0.5, 1.25, 1.05
LONG_WAY_MORE_MS = 1.0
NO_WAY = ('NO_ROUTE', 'OUT_OF_BUDGET')

# point: of the rule. cells: looked at by full and early, as expected; None where nothing says it.
Scene = namedtuple('Scene', 'point what cells')
SCENES = {
    'closed_box': Scene(1, 'a closed box, the leader inside', (1496, 527)),
    'walled_cell': Scene(1, 'one walled-in cell', (2000, 393)),
    'goal_in_air': Scene(1, 'a goal in the air', (2000, 384)),
    'fence_pen': Scene(1, 'a shut pen of fences', (2000, 409)),
    'large_shut_in': Scene(2, 'a shut-in goal of 441 cells', (2000, 2105)),
    'long_way': Scene(2, 'a long way round a wall', (565, 692)),
    'uneven': Scene(2, 'a way over uneven ground', (204, 204)),
    'open_way': Scene(3, 'an open way', (46, 46)),
}
SHUT_IN = {'closed_box', 'walled_cell', 'goal_in_air', 'fence_pen', 'large_shut_in'}
RATIO_LIMIT = {1: HALF, 2: LONG_WAY, 3: SHORT_WAY}

# The keys SearchCostRun writes (a test reads them out of its source).
KNOWN = {'mode', 'job', 'version', 'java', 'processor', 'build', 'machine', 'measured', 'run', 'attempt', 'done'}
ONE_VALUE = ('build', 'measured', 'run', 'attempt')
KEEP, NOT_KEPT, INVALID = 'KEEP', 'NOT KEPT', 'INVALID'

Row = namedtuple('Row', 'scene sample order early_ns full_ns same full_outcome full_steps full_cells '
                        'early_outcome early_steps early_cells')
File = namedtuple('File', 'job notes rows problems')
Result = namedtuple('Result', 'ratio more_ms full_ms early_ms holds')
Report = namedtuple('Report', 'verdict points results facts notes jobs')


def parse_row(parts):
    if len(parts) != len(Row._fields):
        raise ValueError('another number of columns')
    return Row(parts[0], int(parts[1]), parts[2], *(int(x) for x in parts[3:6]), parts[6], *(int(x) for x in parts[7:9]),
               parts[9], *(int(x) for x in parts[10:12]))


def parse(text):
    """One file, with all that keeps its job from being valid, as texts."""
    notes, rows, problems = {}, [], []
    for line in text.splitlines():
        if not line.strip():
            continue
        parts = line.split('\t')
        if not parts[0].startswith('#'):
            try:
                rows.append(parse_row(parts))
            except ValueError:
                problems.append('a row that cannot be read')
            continue
        key = parts[0][1:].strip()
        if key == 'fault':
            problems.append('fault line: ' + ' '.join(parts[1:]))
        elif key not in KNOWN or key in notes:
            problems.append(f'{"unknown" if key not in KNOWN else "doubled"} header "{key}"')
        else:
            notes[key] = parts[1] if len(parts) > 1 else ''
    job = notes.get('job', '')
    number = int(job) if job.isdecimal() else 0
    return File(number, notes, rows, problems + file_problems(number, notes, rows))


def file_problems(job, notes, rows):
    problems = []
    if not 1 <= job <= JOBS:
        problems.append(f'its job number is not from 1 to {JOBS}')
    if notes.get('mode') != 'shut-in time':
        problems.append(f'its mode is "{notes.get("mode", "")}"')
    if notes.get('done') != 'true':
        problems.append('not finished')
    if sorted((r.scene, r.sample) for r in rows) != sorted((s, n) for s in SCENES for n in range(SAMPLES)):
        problems.append('not each scene and sample exactly once')
    if any(r.early_ns <= 0 or r.full_ns <= 0 for r in rows):
        problems.append('a time that is not above 0')
    if any(r.order != ('early-first' if (r.sample + job) % 2 == 0 else 'full-first') for r in rows):
        problems.append('the order does not alternate as declared')
    return problems


def is_same_route(row):
    """The run compared the cells of the steps; what it wrote beside that must agree."""
    return (row.same == 1 and row.full_steps == row.early_steps
            and (row.full_outcome == row.early_outcome or {row.full_outcome, row.early_outcome} <= set(NO_WAY)))


def scene_problems(facts):
    """What is wrong with the scenes, from what came out of them in the valid jobs; the search as before says it."""
    problems = []
    for name, scene in SCENES.items():
        if len(facts[name]) != 1:
            problems.append(f'{name}: not the same scene in every job: {sorted(facts[name])}')
            continue
        (outcome, _, cells, *_), = facts[name]
        if name in SHUT_IN and outcome not in NO_WAY:
            problems.append(f'{name}: its goal is not shut in ({outcome})')
        if name not in SHUT_IN and outcome != 'FOUND':
            problems.append(f'{name}: there is no way ({outcome})')
        if scene.point == 2 and cells <= SHORT_WAY_CELLS:
            problems.append(f'{name}: not a long way, {cells} cells')
        if scene.point == 3 and cells > SHORT_WAY_CELLS:
            problems.append(f'{name}: a way of more than {SHORT_WAY_CELLS} cells, {cells}')
    return problems


def over_jobs(files, scene, value):
    """The interval over the jobs of each job's median of this value of a row."""
    return st.interval([st.median([value(r) for r in f.rows if r.scene == scene]) for f in files])


def measure(files, name):
    point = SCENES[name].point
    ratio = over_jobs(files, name, lambda r: r.early_ns / r.full_ns)
    more_ms = over_jobs(files, name, lambda r: (r.early_ns - r.full_ns) / 1e6)
    holds = ratio[1] <= RATIO_LIMIT[point] and (point != 2 or more_ms[1] <= LONG_WAY_MORE_MS)
    return Result(ratio, more_ms, over_jobs(files, name, lambda r: r.full_ns / 1e6),
                  over_jobs(files, name, lambda r: r.early_ns / 1e6), holds)


def judge(files):
    valid = [f for f in files if not f.problems]
    numbers = [f.job for f in files]
    notes = [f'job {f.job} is not valid: {"; ".join(f.problems)}' for f in files if f.problems]
    notes += [f'job {n} has no file' for n in range(1, JOBS + 1) if n not in numbers]
    other_routes = sorted({r.scene for f in files for r in f.rows if not is_same_route(r)})
    facts = {name: {r[6:] for f in valid for r in f.rows if r.scene == name} for name in SCENES}

    invalid = [f'job {n} has {numbers.count(n)} files' for n in range(1, JOBS + 1) if numbers.count(n) > 1]
    for key in ONE_VALUE:
        values = {f.notes.get(key, '') for f in valid}
        if valid and (len(values) != 1 or '' in values):
            invalid.append(f'the valid files do not name one "{key}": {sorted(values)}')
    if len(valid) < VALID_JOBS_NEEDED:
        invalid.append(f'{len(valid)} valid jobs, {VALID_JOBS_NEEDED} are needed')
    else:
        invalid += scene_problems(facts)

    results = {} if invalid else {name: measure(valid, name) for name in SCENES}
    points = {p: [n for n, r in results.items() if SCENES[n].point == p and not r.holds] for p in RATIO_LIMIT}
    points[4] = other_routes
    if other_routes:
        verdict = NOT_KEPT
    elif invalid:
        verdict = INVALID
    else:
        verdict = NOT_KEPT if any(points.values()) else KEEP
    return Report(verdict, points, results, facts, [f'INVALID: {t}' for t in invalid] + notes, len(valid))


def span(bounds, digits=3):
    return f'{bounds[0]:.{digits}f} to {bounds[1]:.{digits}f}'


def scene_lines(name, report):
    scene, result = SCENES[name], report.results[name]
    limit = f'at most {RATIO_LIMIT[scene.point]}' + (f' and {LONG_WAY_MORE_MS} ms more' if scene.point == 2 else '')
    (_, _, full, _, _, early), = report.facts[name]
    expected = ' and '.join('not known' if cells is None else str(cells) for cells in scene.cells)
    same = 'ANOTHER ROUTE' if name in report.points[4] else 'same route'
    return [f'  {name} ({scene.what}), point {scene.point}: {"holds" if result.holds else "DOES NOT HOLD"}; {same}',
            f'    ratio early/full {span(result.ratio)}, one search {span(result.more_ms)} ms more; limit: {limit}',
            f'    one search {span(result.full_ms)} ms before, {span(result.early_ms)} ms now; '
            f'cells {full} before, {early} now (expected {expected})']


def report_text(report):
    out = [f'Verdict: {report.verdict} ({report.jobs} valid jobs)']
    for point, failed in report.points.items():
        said = 'DOES NOT HOLD: ' + ', '.join(failed) if failed else 'holds' if report.results else 'not judged'
        out.append(f'  point {point}: {said}')
    out += [f'  {note}' for note in report.notes]
    for name in report.results:
        out += scene_lines(name, report)
    return '\n'.join(out)


def main(argv):
    if len(argv) < 2:
        print(__doc__)
        return 2
    report = judge([parse(pathlib.Path(p).read_text(encoding='utf-8')) for p in argv[1:]])
    print(report_text(report))
    return 1 if report.verdict == INVALID else 0


if __name__ == '__main__':
    sys.exit(main(sys.argv))
