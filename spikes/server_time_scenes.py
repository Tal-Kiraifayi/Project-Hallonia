"""Server time of a companion's reflexes, step 2 (four scenes at 25 companions, on Paper): validity of each scene,
values, intervals and the verdict, from the files the twelve jobs wrote. The rules are those of the design
(docs/server-time-measurement-design.md), sections 2 to 4, and step 2's section; nothing here is a measurement of its
own. The shared rules (median, the 99th percentile, the interval, the order of the blocks, the clock test) are those of
server_time.py, imported, not copied.

Usage: python spikes/server_time_scenes.py <file of job 1> ... <file of job 12>
       python spikes/server_time_scenes.py --rehearsal <file of one job>

The counted run: exit status 0 with a verdict of within, over or inconclusive, 3 with no verdict, 2 for a wrong call.
The rehearsal (one block of each side for each scene, a file that says "# rehearsal true") gives no verdict, whatever
it holds: exit status 0 only if every block of every scene was what it claims, 1 if any was not, 2 for a wrong call.

The file of one job: "#" lines are tab separated notes ("# job", "# commit", "# step 2", "# rehearsal", "# scenes" with
the order, "# clock test", "# fault <scene <name> <block>>", "# member <scene> <block> <n> <walked> <catch-ups> <landed>
<taken>", "# owner <scene> <block> <blocks moved>", "# pre <scene> <block> <companions with no way> <ticks since the
last search, least>", "# done"); every other line is one measured tick with the columns of ROW_COLUMNS.

Python 3.11 or later.
"""
import pathlib
import sys
from collections import namedtuple

sys.path.insert(0, str(pathlib.Path(__file__).parent))
import server_time as st  # noqa: E402  (the path line above has to come first)

SCENES = ('crowd', 'following', 'fighting', 'noway')
TITLES = {'crowd': 'Crowd', 'following': 'Following', 'fighting': 'Fighting', 'noway': 'No way'}
COMPANIONS = 25
BLOCK_TICKS = 1200
JOBS = st.JOBS
EPS = st.EPS
# The marks of section 2, in ms, for all 25 together.
MARKS = {'typical': 2.5, 'slow': 5.0, 'search': 25.0}
# Which marks a scene is judged on: the search tick only in "No way" (section 4).
MARKS_OF = {'crowd': ('typical', 'slow'), 'following': ('typical', 'slow'), 'fighting': ('typical', 'slow'),
            'noway': ('typical', 'slow', 'search')}
# "It counts only if" (section 3), as numbers.
COWS = 20
ZOMBIES = 25
LEAST_WALKED = 20.0
LEAST_CATCH_UPS = 1
LEAST_BLOWS = 5
# "No way": every owner changes place at tick 1 and every 100 ticks (12 times, 3 blocks each); all search at once,
# and again 40 ticks later: ticks 1, 41, 101, 141 ... 1101, 1141, written out and not derived.
SEARCH_TICKS = frozenset((1, 41, 101, 141, 201, 241, 301, 341, 401, 441, 501, 541, 601, 641, 701, 741, 801, 841, 901,
                          941, 1001, 1041, 1101, 1141))
OWNER_MOVED_NO_WAY = 36.0
LEAST_QUIET_AGE = 40
# Causes of an invalid block that are shown to have nothing to do with speed, written before any number (design, 5a): a
# fault of the set-up, found before the first tick of the block. Anything else (a body that lost ticks, a tick that threw,
# a rule that was not met) is not shown unrelated: the scene then has no verdict, however many jobs are valid.
UNRELATED_TO_SPEED = ('putAt did not succeed', 'not in its intended cell')
# Calculated in the design: a search there looks at 1,800 to 2,000 cells (2,000 is the limit). Shown, never judged.
CELLS_LOW, CELLS_HIGH = 1800, 2000

ROW_COLUMNS = ('job', 'scene', 'block', 'side', 'tick', 'own_ns', 'whole_ms', 'aged', 'opponent', 'walking',
               'searched', 'searching', 'said', 'gc_ms', 'cows', 'zombies', 'stuck', 'cells', 'observing_ns',
               'damage_ns')
Row = namedtuple('Row', 'job scene block side tick own_ms whole_ms aged opponent walking searched searching said '
                 'gc_ms cows zombies stuck cells observing_ms damage_ms')
Member = namedtuple('Member', 'walked catch_ups landed taken attempts', defaults=(0,))
Job = namedtuple('Job', 'number done clock faults rows members owners pres commit rehearsal scenes order routes doubled',
                 defaults=((), '', False, (), (), {}, frozenset()))
Block = namedtuple('Block', 'state reason side rows unrelated', defaults=(False,))
SceneValue = namedtuple('SceneValue', 'typical slow search drift drift_abs mean_own p99_whole per_companion '
                        'without_us halves')
Verdict = namedtuple('Verdict', 'code question text')


def scene_order(job):
    """The scenes in a job's order: each job starts one scene further on."""
    start = (job - 1) % len(SCENES)
    return SCENES[start:] + SCENES[:start]


def position_of(scene, job):
    return scene_order(job).index(scene) + 1


# ---- reading a file ----

def parse_job(text):
    number, done, clock, faults, rows = None, False, None, [], []
    members, owners, pres, commit, rehearsal, scenes, order, routes = {}, {}, {}, '', False, (), (), {}
    doubled = set()
    for line in text.splitlines():
        if not line.strip():
            continue
        if line.startswith('#'):
            parts = line[1:].lstrip().split('\t')
            key = parts[0]
            if key == 'job':
                number = int(parts[1])
            elif key == 'done':
                done = parts[1] == 'true'
            elif key == 'clock test':
                clock = tuple(float(p) for p in parts[1:4])
            elif key == 'commit':
                commit = parts[1].strip()
            elif key == 'rehearsal':
                rehearsal = parts[1].strip() == 'true'
            elif key == 'scenes':
                scenes = tuple(parts[1].strip().split(','))
            elif key == 'block order':
                order = tuple(parts[1].strip().split(','))
            elif key == 'fault':
                faults.append((parts[1], parts[2] if len(parts) > 2 else ''))
            elif key == 'member':
                # A list, not a map: a companion named twice is seen, not overwritten.
                members.setdefault((parts[1], int(parts[2])), []).append((int(parts[3]), Member(
                    float(parts[4]), int(parts[5]), int(parts[6]), int(parts[7]),
                    int(parts[8]) if len(parts) > 8 else 0)))
            elif key == 'owner':
                if (parts[1], int(parts[2])) in owners:
                    doubled.add(('owner', parts[1], int(parts[2])))
                owners[(parts[1], int(parts[2]))] = float(parts[3])
            elif key == 'route':
                if (parts[1], int(parts[2])) in routes:
                    doubled.add(('route', parts[1], int(parts[2])))
                routes[(parts[1], int(parts[2]))] = int(parts[3])
            elif key == 'pre':
                if (parts[1], int(parts[2])) in pres:
                    doubled.add(('pre', parts[1], int(parts[2])))
                pres[(parts[1], int(parts[2]))] = (int(parts[3]), int(parts[4]))
            continue
        cells = line.split('\t')
        if cells[0] == 'job':
            continue
        rows.append(Row(int(cells[0]), cells[1], int(cells[2]), cells[3], int(cells[4]), int(cells[5]) / 1e6,
                        float(cells[6]) if cells[6] != '' else None, *(int(c) for c in cells[7:14]),
                        *(int(c) for c in cells[14:18]),
                        # A field that is not there stays None: it is refused, not read as zero (which would make the
                        # cost look smaller).
                        int(cells[18]) / 1e6 if len(cells) > 18 and cells[18] != '' else None,
                        int(cells[19]) / 1e6 if len(cells) > 19 and cells[19] != '' else None))
    return Job(number, done, clock, faults, rows, members, owners, pres, commit, rehearsal, scenes, order, routes,
               frozenset(doubled))


def classify_job(job):
    if job is None:
        return st.Status(st.PERHAPS_SLOW, 'no file')
    if job.done:
        return st.Status(st.COMPLETE, '')
    return st.Status(st.PERHAPS_SLOW, 'the file does not end with "done"')


def faulted_blocks(job, scene):
    found = {}
    for kind, text in job.faults:
        words = kind.split()
        if len(words) == 3 and words[0] == 'scene' and words[1] == scene:
            found.setdefault(int(words[2]), []).append(text)
    return found


# ---- is it all there, and as scheduled ----

def sides_of(job):
    """The sides of the blocks of a job: the plain order of section 5, or with and without once in a rehearsal."""
    return ('with', 'without') if job.rehearsal else st.block_sides(job.number)


def block_numbers(job):
    return range(1, len(sides_of(job)) + 1)


def _sound(value):
    """A time or a distance: a finite number, not below zero."""
    return st._finite(value) and value >= 0


def _block_problem(job, scene, number, rows):
    side = sides_of(job)[number - 1]
    for row in rows:
        if row.job != job.number or row.scene != scene or row.block != number:
            return f'a row of job {row.job}, scene {row.scene}, block {row.block} among its own'
        if row.side != side:
            return f'tick {row.tick} is "{row.side}", the schedule has "{side}"'
        if not all(_sound(v) for v in (row.own_ms, row.whole_ms, row.observing_ms, row.damage_ms)):
            return f'tick {row.tick} has a time that is not finite and not below zero'
    if sorted(r.tick for r in rows) != list(range(1, BLOCK_TICKS + 1)):
        return 'ticks missing, doubled or out of range'
    return None


def completeness_problem(job):
    """The first thing that keeps a finished job from being a whole one, or None; asked before any fault is read."""
    if job.number is None or not 1 <= job.number <= JOBS:
        return 'no job number'
    if not job.commit or job.commit.endswith('-dirty') or job.commit == 'unknown':
        return f'no clean commit in the file ("{job.commit}")'
    if job.clock is None or len(job.clock) != 3:
        return 'no clock test with its timed wait'
    if not all(_sound(c) for c in job.clock):
        return f'the clock test has a reading that is not finite or is below zero: {job.clock}'
    if job.scenes != scene_order(job.number):
        return f'the scenes are {list(job.scenes)}, the job\'s order is {list(scene_order(job.number))}'
    for row in job.rows:
        if row.scene not in SCENES or row.block not in block_numbers(job):
            return f'a row of scene {row.scene}, block {row.block}, which is not in the schedule'
    for scene in SCENES:
        for number in block_numbers(job):
            rows = [r for r in job.rows if r.scene == scene and r.block == number]
            if not rows:
                return f'scene {scene}, block {number} is missing'
            problem = _block_problem(job, scene, number, rows)
            if problem:
                return f'scene {scene}, block {number}: {problem}'
    return None


# ---- is it what it claims: "it counts only if" ----

def _rule_everywhere(rows):
    """Bodies really ticked: on both sides, every body grew one tick older in every tick."""
    for row in rows:
        if row.aged != COMPANIONS:
            return f'tick {row.tick}: {row.aged} of {COMPANIONS} bodies grew older'
    return ''


def _rule_crowd(job, number, side, rows):
    for row in rows:
        if row.opponent:
            return f'tick {row.tick}: {row.opponent} companions have a target'
        if row.cows != COMPANIONS:
            return f'tick {row.tick}: {row.cows} of {COMPANIONS} companions have all {COWS} cows within 10 blocks'
        if row.walking or row.searched or row.said:
            return f'tick {row.tick}: not at rest'
    return ''


def _members(job, scene, number):
    listed = job.members.get((scene, number), [])
    if sorted(n for n, _ in listed) != list(range(1, COMPANIONS + 1)):
        return None
    return dict(listed)


def _route(job, scene, number):
    """The owner's actual route is the same in every block of the job (both sides get the same script): a hash of its
    moves, written by the run. A missing or different one makes the block invalid."""
    mine = job.routes.get((scene, number))
    first = job.routes.get((scene, 1))
    if mine is None or first is None:
        return 'the owner\'s route is not written down'
    if mine != first:
        return f'the owner\'s route differs from that of block 1 ({mine} against {first})'
    return ''


def _rule_following(job, number, side, rows):
    moved = job.owners.get(('following', number))
    if not (moved is not None and _sound(moved) and moved >= LEAST_WALKED):
        return f'the owner walked {moved} blocks, {LEAST_WALKED:g} are needed'
    problem = _route(job, 'following', number)
    if problem:
        return problem
    if side != 'with':
        return ''
    got = _members(job, 'following', number)
    if got is None:
        return 'the notes do not name all 25 companions'
    for n, member in sorted(got.items()):
        if not (_sound(member.walked) and member.walked >= LEAST_WALKED - EPS):
            return f'companion {n} walked {member.walked:.3f} blocks, {LEAST_WALKED:g} are needed'
        if member.catch_ups < LEAST_CATCH_UPS:
            return f'companion {n} never caught up'
    return ''


def _rule_fighting(job, number, side, rows):
    for row in rows:
        if row.zombies != ZOMBIES:
            return f'tick {row.tick}: {row.zombies} of {ZOMBIES} zombies stand'
    if side != 'with':
        return ''
    got = _members(job, 'fighting', number)
    if got is None:
        return 'the notes do not name all 25 companions'
    for n, member in sorted(got.items()):
        if member.landed < LEAST_BLOWS:
            return f'companion {n} landed {member.landed} blows, {LEAST_BLOWS} are needed'
        if member.taken < LEAST_BLOWS:
            return f'companion {n} took {member.taken} blows, {LEAST_BLOWS} are needed'
    return ''


def _rule_noway(job, number, side, rows):
    moved = job.owners.get(('noway', number))
    if not (moved is not None and _sound(moved) and abs(moved - OWNER_MOVED_NO_WAY) <= 1e-3):
        return f'the owner moved {moved} blocks, {OWNER_MOVED_NO_WAY:g} are expected'
    problem = _route(job, 'noway', number)
    if problem:
        return problem
    if side != 'with':
        return ''
    pre = job.pres.get(('noway', number))
    if pre is None:
        return 'no check before the first measured tick'
    if pre[0] != COMPANIONS or pre[1] < LEAST_QUIET_AGE:
        return (f'before tick 1: {pre[0]} of {COMPANIONS} with no way, last search {pre[1]} ticks old '
                f'({LEAST_QUIET_AGE} needed)')
    for row in rows:
        if row.stuck != COMPANIONS:
            return f'tick {row.tick}: {row.stuck} of {COMPANIONS} say no way or none nearer'
        wanted = COMPANIONS if row.tick in SEARCH_TICKS else 0
        if row.searching != wanted:
            return f'tick {row.tick}: {row.searching} companions searched, {wanted} expected'
    return ''


_RULES = {'crowd': _rule_crowd, 'following': _rule_following, 'fighting': _rule_fighting, 'noway': _rule_noway}


def judge_blocks(job, scene):
    """The blocks of a scene, each with its state. Missing or not as scheduled comes before a fault, a fault before
    the scene's own rule."""
    faults = faulted_blocks(job, scene)
    blocks = {}
    for number in block_numbers(job):
        rows = sorted((r for r in job.rows if r.scene == scene and r.block == number), key=lambda r: r.tick)
        side = sides_of(job)[number - 1]
        problem = _block_problem(job, scene, number, rows) if rows else 'no rows'
        if problem:
            state, reason = st.MISSING, problem
        else:
            # All the rules run on every block, and every fault line is kept: a block is unrelated to speed only if a
            # listed set-up fault is its only cause.
            causes = list(faults.get(number, []))
            doubled = [k for k in ('owner', 'route', 'pre') if (k, scene, number) in job.doubled]
            if doubled:
                causes.append(f'the line "{doubled[0]}" is written twice')
            rule = _rule_everywhere(rows) or _RULES[scene](job, number, side, rows)
            if rule:
                causes.append(rule)
            state = st.INVALID if causes else st.OK
            reason = '; '.join(causes)
            blocks[number] = Block(state, reason, side, rows,
                                   bool(causes) and all(is_unrelated(c) for c in causes))
            continue
        blocks[number] = Block(state, reason, side, rows)
    return blocks


# ---- values ----

def scene_value(job, scene):
    """The job's values for one scene, or None if any of its four blocks has none."""
    blocks = judge_blocks(job, scene)
    if any(b.state != st.OK for b in blocks.values()):
        return None
    wholes = {n: [r.whole_ms for r in blocks[n].rows] for n in blocks}
    withs = [n for n in blocks if blocks[n].side == 'with']
    withouts = [n for n in blocks if blocks[n].side == 'without']
    deltas = []
    for pair in ((1, 2), (3, 4)):
        w = next(n for n in pair if blocks[n].side == 'with')
        wo = next(n for n in pair if blocks[n].side == 'without')
        deltas.append(st.median(wholes[w]) - st.median(wholes[wo]))
    typical = st.mean(deltas)
    with_rows = [r for n in withs for r in blocks[n].rows]
    # The slow tick leaves out the ticks in which all N search; the search tick is those, in "No way" only.
    slow = st.percentile_99([r.own_ms for r in with_rows if r.searching != COMPANIONS])
    search = None
    if 'search' in MARKS_OF[scene]:
        searching = [r.own_ms for r in with_rows if r.searching == COMPANIONS]
        search = st.median(searching) if searching else None
    drift = st.median(wholes[withouts[0]]) - st.median(wholes[withouts[1]])
    mean_own = st.mean([st.mean([r.own_ms for r in blocks[n].rows]) for n in withs])
    p99_whole = (st.percentile_99([r.whole_ms for r in with_rows])
                 - st.percentile_99([r.whole_ms for n in withouts for r in blocks[n].rows]))
    without_us = st.median([r.whole_ms for n in withouts for r in blocks[n].rows])
    return SceneValue(typical, slow, search, drift, abs(drift), mean_own, p99_whole, typical / COMPANIONS,
                      without_us, tuple(deltas))


def is_unrelated(reason):
    return any(reason.startswith(prefix) for prefix in UNRELATED_TO_SPEED)


class Analysis:
    """What the jobs say of one scene."""
    def __init__(self, scene, jobs):
        self.scene = scene
        self.values = {n: scene_value(j, scene) for n, j in jobs.items() if j is not None and j.done}
        got = [v for v in self.values.values() if v is not None]
        for name in ('typical', 'slow', 'search', 'drift', 'drift_abs', 'mean_own', 'p99_whole', 'per_companion',
                     'without_us'):
            series = [getattr(v, name) for v in got if getattr(v, name) is not None]
            setattr(self, name + '_series', series)
            setattr(self, name + '_interval', st.interval(series))
        self.valid = len(got)
        # Blocks that are invalid for a cause not shown to be unrelated to speed: the scene has no verdict (design, 5a).
        self.unexplained = [(n, b, blk.reason) for n, j in sorted(jobs.items()) if j is not None and j.done
                            for b, blk in judge_blocks(j, scene).items()
                            if blk.state == st.INVALID and not blk.unrelated]
        self.without_us = st.median(self.without_us_series) if self.without_us_series else None


# ---- the verdict ----

def mark_verdict(analysis, mark):
    """Questions 2 to 5 of section 4, for one mark of one scene (questions 1 and the lost jobs come before, for all)."""
    name = TITLES[analysis.scene]
    if analysis.unexplained:
        n, block, reason = analysis.unexplained[0]
        return Verdict(st.NO_VERDICT, 2, f'{name}: {len(analysis.unexplained)} block(s) invalid for a cause not shown '
                       f'unrelated to speed (job {n}, block {block}: {reason})')
    if analysis.valid < 9:
        return Verdict(st.NO_VERDICT, 2, f'{name}: valid in {analysis.valid} jobs, nine are needed')
    drift = analysis.drift_interval
    if drift[0] < -st.DRIFT_LIMIT_MS - EPS or drift[1] > st.DRIFT_LIMIT_MS + EPS:
        return Verdict(st.NO_VERDICT, 3, f'{name}: too much drift, {drift[0]:.3f} to {drift[1]:.3f} ms')
    found = getattr(analysis, mark + '_interval')
    if found is None:
        return Verdict(st.NO_VERDICT, 2, f'{name}: no interval for the {mark} tick')
    low, high = found
    limit = MARKS[mark]
    if high <= limit + EPS:
        return Verdict(st.WITHIN, 4, f'{name}, {mark} tick: upper end {high:.3f} ms at or below the mark {limit} ms')
    if low > limit + EPS:
        return Verdict(st.OVER, 5, f'{name}, {mark} tick: lower end {low:.3f} ms above the mark {limit} ms')
    return Verdict(st.INCONCLUSIVE, 5, f'{name}, {mark} tick: interval {low:.3f} to {high:.3f} ms holds the mark '
                   f'{limit} ms')


def all_marks(analyses):
    return [(scene, mark, mark_verdict(analyses[scene], mark)) for scene in SCENES for mark in MARKS_OF[scene]]


def verdict(jobs):
    """Section 4's order: the clock and the whole files (question 1), lost jobs (2), then each mark of each scene. The
    whole is decided by the PO (2026-12-27): over if any mark of any scene is over, even if another has none (a flag,
    not 96% sure); else no verdict if any mark has none; else inconclusive if any is; else within."""
    statuses = {n: classify_job(jobs.get(n)) for n in range(1, JOBS + 1)}
    done = {n: j for n, j in jobs.items() if j is not None and j.done}
    for n, job in sorted(done.items()):
        problem = completeness_problem(job)
        if problem:
            return Verdict(st.NO_VERDICT, 1, f'job {n}: {problem}: mend, run all anew')
    commits = {j.commit for j in jobs.values() if j is not None}
    if len(commits) > 1:
        return Verdict(st.NO_VERDICT, 1, f'the jobs come from {len(commits)} builds: {sorted(commits)}')
    for n, job in sorted((n, j) for n, j in jobs.items() if j is not None):
        if job.rehearsal:
            return Verdict(st.NO_VERDICT, 1, f'job {n} is a rehearsal: it gives no verdict')
        if job.clock is not None and not st.clock_test_passes(*job.clock):
            return Verdict(st.NO_VERDICT, 1, f'job {n}: the clock did not pass its test: mend, run all anew')
    lost = [n for n, s in statuses.items() if s.kind == st.PERHAPS_SLOW]
    if lost:
        return Verdict(st.NO_VERDICT, 2, f'job(s) {lost} lost, and may have been too slow')
    results = all_marks({scene: Analysis(scene, jobs) for scene in SCENES})
    for code in (st.OVER, st.NO_VERDICT, st.INCONCLUSIVE):
        hit = [r for r in results if r[2].code == code]
        if hit:
            return Verdict(code, max(r[2].question for r in hit),
                           '; '.join(r[2].text for r in hit))
    return Verdict(st.WITHIN, 4, f'all {len(results)} marks of the four scenes are within')


# ---- the report ----

def _span(found):
    return 'no interval (fewer than nine values)' if found is None else f'{found[0]:.4f} to {found[1]:.4f} ms'


def split_lines(scene, a):
    """The typical tick of a scene by the order of the blocks and by the scene's position, beside the verdict."""
    got = {n: v.typical for n, v in a.values.items() if v is not None}
    by_order = {'ABBA': [], 'BAAB': []}
    by_position = {p: [] for p in range(1, len(SCENES) + 1)}
    for n, typical in sorted(got.items()):
        by_order['ABBA' if st.abba(n) else 'BAAB'].append(typical)
        by_position[position_of(scene, n)].append(typical)
    lines = [f'  {TITLES[scene]}, typical tick by the order of the blocks and by the scene\'s position (shown beside '
             'the verdict; nothing is left out):']
    gaps = []
    for table in (by_order, by_position):
        medians = []
        for key, values in table.items():
            lines.append(f'    {key}: {len(values)} jobs, median '
                         + (f'{st.median(values):.4f} ms' if values else 'none'))
            medians += [st.median(values)] if values else []
        gaps.append(max(medians) - min(medians) if medians else 0.0)
    if max(gaps) > st.SPLIT_LIMIT_MS + EPS:
        lines.append(f'    SPLIT, flagged for the owner: {gaps[0]:.4f} ms by order, {gaps[1]:.4f} ms by position')
    else:
        lines.append(f'    no split: {gaps[0]:.4f} ms by order, {gaps[1]:.4f} ms by position')
    return lines


def observing(jobs, scene, side, damage=False, total=False):
    """Time the run spent observing and scripting the scene in each tick (ms), over all jobs: median and 99th. With
    `damage` the time of counting blows, booked to the tick it happened in and shown on its own; with `total` both."""
    def pick(r):
        return (r.observing_ms + r.damage_ms) if total else (r.damage_ms if damage else r.observing_ms)
    values = [pick(r) for j in jobs.values() if j is not None for r in j.rows if r.scene == scene and r.side == side]
    return (st.median(values), st.percentile_99(values)) if values else None


def observing_lines(jobs):
    """What the scene's own script and counting cost inside the whole tick: charged to the typical tick, not taken
    off (it errs on the strict side). Shown for each scene and side."""
    lines = ['observing (the scene\'s script and counting, inside the whole tick, charged to it, not taken off):']
    for scene in SCENES:
        for side in ('with', 'without'):
            found = observing(jobs, scene, side)
            lines.append(f'  {TITLES[scene]}, {side}: '
                         + ('none' if found is None else f'median {found[0]:.4f} ms, 99th percentile {found[1]:.4f} ms'))
    lines.append('counting blows (booked to the tick it happened in, shown on its own, not in the figures above):')
    for scene in SCENES:
        for side in ('with', 'without'):
            found = observing(jobs, scene, side, damage=True)
            lines.append(f'  {TITLES[scene]}, {side}: '
                         + ('none' if found is None else f'median {found[0]:.4f} ms, 99th percentile {found[1]:.4f} ms'))
    return lines


def near_miss_lines(jobs, analyses):
    """A mark that is over by less than the observing's difference between the sides: said in a line of its own; the
    verdict stays."""
    lines = []
    for scene, mark, result in all_marks(analyses):
        if result.code != st.OVER:
            continue
        low = getattr(analyses[scene], mark + '_interval')[0]
        mine = observing(jobs, scene, 'with', total=True)
        theirs = observing(jobs, scene, 'without', total=True)
        if mine is None or theirs is None:
            continue
        difference = mine[0] - theirs[0]
        if low - MARKS[mark] < difference:
            lines.append(f'  {TITLES[scene]}, {mark} tick: over by {low - MARKS[mark]:.4f} ms, less than the '
                         f'observing\'s difference between the sides, blows included ({difference:.4f} ms); the verdict stays')
    return lines


def attempts_line(jobs):
    """Blows taken beside attempts (every blow aimed at a companion, cancelled or not) in "Fighting", side "with"."""
    taken, attempts = [], []
    for job in jobs.values():
        if job is None:
            continue
        for (scene, number), listed in job.members.items():
            if scene == 'fighting' and sides_of(job)[number - 1] == 'with':
                taken += [m.taken for _, m in listed]
                attempts += [m.attempts for _, m in listed]
    if not taken:
        return 'blows in "Fighting": none seen'
    return (f'blows in "Fighting", side with, for each companion and block: taken median {st.median(taken)}, least '
            f'{min(taken)}; attempts (cancelled ones too, never judged) median {st.median(attempts)}')


def cells_line(jobs):
    searches = sum(r.searching for j in jobs.values() if j is not None for r in j.rows
                   if r.scene == 'noway' and r.side == 'with')
    cells = sum(r.cells for j in jobs.values() if j is not None for r in j.rows
                if r.scene == 'noway' and r.side == 'with')
    if not searches:
        return 'cells looked at in "No way": no search seen'
    mean = cells / searches
    flag = '' if CELLS_LOW <= mean <= CELLS_HIGH else (f' OUTSIDE the calculated {CELLS_LOW} to {CELLS_HIGH}: '
                                                       'flagged for the owner, not judged')
    return f'cells looked at in "No way": {mean:.0f} for each search, over {searches} searches{flag}'


def report(jobs, result):
    lines = [f'VERDICT: {result.code} (question {result.question}): {result.text}',
             'Step 2, four scenes at 25 companions, on Paper. Marks: typical 2.5 ms, slow 5 ms, search 25 ms.', '']
    analyses = {scene: Analysis(scene, jobs) for scene in SCENES}
    for scene in SCENES:
        a = analyses[scene]
        lines += [f'{TITLES[scene]}: valid in {a.valid} of {JOBS} jobs',
                  f'  typical tick:       {_span(a.typical_interval)}',
                  f'  slow tick:          {_span(a.slow_interval)}']
        if 'search' in MARKS_OF[scene]:
            lines.append(f'  search tick:        {_span(a.search_interval)}')
        lines += [f'  per companion:      {_span(a.per_companion_interval)} (typical tick over 25)',
                  f'  mean own time:      {_span(a.mean_own_interval)} (shown only, no mark)',
                  f'  p99 whole tick:     {_span(a.p99_whole_interval)} (with less without; shown only, no mark)',
                  f'  drift, signed:      {_span(a.drift_interval)}',
                  f'  drift, unsigned:    {_span(a.drift_abs_interval)}',
                  '  used without us (median whole tick, without blocks): '
                  + ('none' if a.without_us is None else f'{a.without_us:.3f} ms')]
    lines += ['', 'each mark of each scene:']
    lines += [f'  {r.code}: {r.text}' for _, _, r in all_marks(analyses)]
    lines += ['', 'both raw differences of each job (with less without, whole tick, ms, as measured):']
    for scene in SCENES:
        for n in sorted(analyses[scene].values):
            v = analyses[scene].values[n]
            if v is not None:
                lines.append(f'  {scene}, job {n}: {v.halves[0]!r} and {v.halves[1]!r}')
    lines.append('')
    for scene in SCENES:
        lines += split_lines(scene, analyses[scene])
    lines += ['', cells_line(jobs), attempts_line(jobs), ''] + observing_lines(jobs)
    near = near_miss_lines(jobs, analyses)
    if near:
        lines += ['', 'over by less than what the observing may have added:'] + near
    lines += ['', 'blocks that are not valid, and why:']
    invalid = [f'  job {n}, {scene}, block {b}: {blk.state}: {blk.reason}'
               + (' [unrelated to speed]' if blk.unrelated else '')
               for n, j in sorted(jobs.items()) if j is not None and j.done
               for scene in SCENES for b, blk in judge_blocks(j, scene).items() if blk.state != st.OK]
    lines += invalid or ['  none']
    lines += ['', f'ticks over {st.SLOW_TICK_MS:.0f} ms of the whole tick, by side (all kept in):']
    for side in ('with', 'without'):
        over = sum(1 for j in jobs.values() if j is not None for r in j.rows
                   if r.side == side and r.whole_ms is not None and r.whole_ms > st.SLOW_TICK_MS)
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


def rehearsal_report(job):
    """One job, one block of each side for each scene: which were what they claim. No interval, no verdict."""
    lines = ['REHEARSAL: no verdict is given, whatever the blocks hold.']
    problem = completeness_problem(job)
    if problem:
        lines.append(f'the file is not whole: {problem}')
    bad = 1 if problem else 0
    if job.clock is None or not st.clock_test_passes(*job.clock):
        lines.append('the clock did not pass its test')
        bad += 1
    for scene in SCENES:
        for number, block in judge_blocks(job, scene).items():
            lines.append(f'  {TITLES[scene]}, block {number} ({block.side}): {block.state}'
                         + (f': {block.reason}' if block.reason else ''))
            bad += block.state != st.OK
    lines.append(cells_line({job.number: job}))
    lines.append('every scene was what it claims' if not bad else f'{bad} problem(s): the rehearsal fails')
    return '\n'.join(lines), bad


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
        if job.number is None or not 1 <= job.number <= JOBS or job.number in jobs:
            print('a file names no job, a job outside 1 to 12, or one that came twice', file=sys.stderr)
            return 2
        if job.rehearsal != rehearsal:
            print('a rehearsal file is judged with --rehearsal, and only that; a counted file never with it',
                  file=sys.stderr)
            return 2
        jobs[job.number] = job
    if rehearsal:
        text, bad = rehearsal_report(next(iter(jobs.values())))
        print(text)
        return 1 if bad else 0
    result = verdict(jobs)
    print(report(jobs, result))
    return 3 if result.code == st.NO_VERDICT else 0


if __name__ == '__main__':
    sys.exit(main(sys.argv[1:]))
