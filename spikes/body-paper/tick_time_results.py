"""What a tick time reading is, when one is thrown away, when a block is over the limit, and the table of them all.

No server and no file is touched here: text in, values and text out. tick_time.py runs the servers and keeps the files.

A block's file is tab-separated lines, the first cell saying what the line is:

    block     turn, the block's number and letter, its kinds in order
    settings  what it was run with: lengths in ticks, the limit
    server    kind, server version, plugin version, Java, processors, memory     (the plugin writes from here ...)
    tick      phase, the tick's number, its time in ms
    second    phase, tick number, living, after the companion, hurt, the machine's processor load in percent, the server
              process's own, how far the companion moved, the server's own average tick time in ms, and this
              measurement's own work in ms a tick, which that average has in it
    end       kind                                                                  (... to here, for each server)
    took      kind, seconds from the server's start to its end
    set aside why
    finished
"""

import math
from dataclasses import dataclass
from statistics import fmean, median

CROWD = 200  # CrowdScene.CROWD

EMPTY_WARM_UP, BASELINE_BEFORE, WARM_UP, MEASURED, EMPTY_SETTLE, BASELINE_AFTER = (
    "EMPTY_WARM_UP", "BASELINE_BEFORE", "WARM_UP", "MEASURED", "EMPTY_SETTLE", "BASELINE_AFTER")
BASELINES = (BASELINE_BEFORE, BASELINE_AFTER)
WITH_THE_CROWD = (WARM_UP, MEASURED)

BLOCK, SETTINGS, SERVER, TICK, SECOND, END, TOOK, SET_ASIDE, FINISHED = (
    "block", "settings", "server", "tick", "second", "end", "took", "set aside", "finished")


@dataclass(frozen=True)
class Kind:
    """One of the five scenes. Its name is the plugin's own (TickTimeRun.Kind)."""
    number: int
    name: str
    title: str
    with_a_target: int  # Of the crowd, once settled. With 0 it holds from the start.


KINDS = {kind.name: kind for kind in (
    Kind(1, "SEEN_WITH", "in sight, with the rule", CROWD),
    Kind(2, "SEEN_WITHOUT", "in sight, without the rule", 0),
    Kind(3, "SEEN_BY_HAND", "in sight, no rule, the target given by hand", CROWD),
    Kind(4, "BOXED_WITH", "boxed in, with the rule", 0),
    Kind(5, "BOXED_WITHOUT", "boxed in, without the rule", 0),
)}

# What each difference between two kinds is the cost of.
DIFFERENCES = (
    ("SEEN_WITH", "SEEN_BY_HAND", "the rule while targets are held"),
    ("BOXED_WITH", "BOXED_WITHOUT", "the rule searching with nothing to find"),
    ("SEEN_BY_HAND", "SEEN_WITHOUT", "the attack itself"),
)


@dataclass(frozen=True)
class Block:
    number: int
    letter: str
    kinds: tuple


def set_of_blocks():
    """The whole set: A and B in turn, three of each, the order inside turned so that no kind is always first."""
    orders = (("SEEN_WITH", "SEEN_BY_HAND", "SEEN_WITHOUT"), ("BOXED_WITH", "BOXED_WITHOUT"),
              ("SEEN_BY_HAND", "SEEN_WITHOUT", "SEEN_WITH"), ("BOXED_WITHOUT", "BOXED_WITH"),
              ("SEEN_WITHOUT", "SEEN_WITH", "SEEN_BY_HAND"), ("BOXED_WITH", "BOXED_WITHOUT"))
    return tuple(Block(number, "AB"[(number - 1) % 2], kinds) for number, kinds in enumerate(orders, 1))


@dataclass(frozen=True)
class Lengths:
    """In ticks, 20 to a second."""
    empty_warm_up: int
    baseline: int
    warm_up: int
    measured: int
    empty_settle: int


@dataclass(frozen=True)
class Limit:
    """What a block's two baselines must stay under. None: no limit is set."""
    baseline_ms: float | None
    other_load_percent: float | None

    def is_set(self):
        return self.baseline_ms is not None and self.other_load_percent is not None


@dataclass(frozen=True)
class Plan:
    """What is to be run: these blocks in this order, each server so long, each block under this limit."""
    name: str
    blocks: tuple
    lengths: Lengths
    limit: Limit = Limit(None, None)


def phases(lengths, first, last):
    """What one server goes through, as (phase, ticks): the block's first server has the baseline before the crowd
    comes, its last one the baseline after it is taken away."""
    before = [(EMPTY_WARM_UP, lengths.empty_warm_up), (BASELINE_BEFORE, lengths.baseline)] if first else []
    after = [(EMPTY_SETTLE, lengths.empty_settle), (BASELINE_AFTER, lengths.baseline)] if last else []
    return [*before, (WARM_UP, lengths.warm_up), (MEASURED, lengths.measured), *after]


def phases_of(block, kind, lengths):
    return phases(lengths, first=kind == block.kinds[0], last=kind == block.kinds[-1])


# ---- the lines this side writes ----

def block_line(turn, block):
    return line(BLOCK, turn, block.number, block.letter, ",".join(block.kinds))


def settings_line(plan):
    lengths, limit = plan.lengths, plan.limit
    return line(SETTINGS, plan.name, f"empty warm-up {lengths.empty_warm_up}", f"baseline {lengths.baseline}",
                f"warm-up {lengths.warm_up}", f"measured {lengths.measured}", f"empty settle {lengths.empty_settle}",
                f"limit {limit.baseline_ms} ms, {limit.other_load_percent} %" if limit.is_set() else "no limit")


def line(*cells):
    return "\t".join(str(cell) for cell in cells) + "\n"


# ---- reading a block's file ----

@dataclass(frozen=True)
class Second:
    living: int
    after_the_companion: int
    hurt: int
    machine_load: float
    server_load: float
    companion_moved: float
    server_average_ms: float
    own_work_ms: float

    @property
    def other_load(self):
        return self.machine_load - self.server_load


class Reading:
    """What one server wrote."""

    def __init__(self, kind, about):
        self.kind = KINDS[kind]
        self.about = tuple(about)
        self.ended = False
        self.numbers = []  # Of every tick, in the order written.
        self.ticks = {}    # Phase to the ticks' times, in ms.
        self.seconds = {}  # Phase to its Seconds.

    def add_tick(self, phase, number, milliseconds):
        self.numbers.append(int(number))
        self.ticks.setdefault(phase, []).append(float(milliseconds))

    def add_second(self, phase, _number, living, after, hurt, *others):
        self.seconds.setdefault(phase, []).append(Second(int(living), int(after), int(hurt), *map(float, others)))


def is_finished(text):
    """Whether this is a finished block's file: its last line says so."""
    return text.endswith(f"\n{FINISHED}\n")


def turn_of(text):
    """The turn any block's file was begun in, whatever became of it; 0 for one that was cut off before it said."""
    cells = text.partition("\n")[0].split("\t")
    return int(cells[1]) if len(cells) > 4 else 0


class BlockFile:
    """The file of a block that is finished or still being run, read. A last line cut off before its end is left out."""

    def __init__(self, text):
        self.turn = self.block = self.settings = None
        self.readings = []
        for each in text.splitlines(keepends=True):
            if each.endswith("\n"):
                self._read(*each.rstrip("\n").split("\t"))

    def _read(self, what, *cells):
        if what == BLOCK:
            self.turn = int(cells[0])
            self.block = Block(int(cells[1]), cells[2], tuple(cells[3].split(",")))
        elif what == SETTINGS:
            self.settings = line(what, *cells)
        elif what == SERVER:
            self.readings.append(Reading(cells[0], cells[1:]))
        elif what == TICK:
            self.readings[-1].add_tick(*cells)
        elif what == SECOND:
            self.readings[-1].add_second(*cells)
        elif what == END:
            self.readings[-1].ended = True
        elif what not in (TOOK, FINISHED):
            raise ValueError(f"not a line of a block's file: {what}")


# ---- when a reading is thrown away ----

def broken_guards(reading, planned):
    """Everything that spoils a reading, one phrase each; planned is its phases. Empty for a reading that holds."""
    if not reading.ended:
        return ["the server ended before the reading was whole"]
    found = []
    if reading.numbers != list(range(reading.numbers[0], reading.numbers[0] + len(reading.numbers))):
        found.append("a tick is missing or doubled")
    for phase, ticks in planned:
        written = len(reading.ticks.get(phase, ()))
        if written != ticks:
            found.append(f"{phase} has {written} ticks, not {ticks}")
    if not reading.seconds.get(MEASURED):
        return [*found, "nothing was counted while it was measured"]
    if not all(0 <= load <= 100 for seconds in reading.seconds.values() for second in seconds
               for load in (second.machine_load, second.server_load)):
        found.append("the processor load could not be read at every second")
    living = fewest_living(reading)
    if living != CROWD:
        found.append(f"{living} zombies living at the fewest, not {CROWD}")
    if any(second.hurt for second in seconds_with_the_crowd(reading)):
        found.append("a zombie was hurt")
    wanted = reading.kind.with_a_target
    fewest, most = with_a_target(reading)
    if (fewest, most) != (wanted, wanted):
        found.append(f"{fewest} to {most} zombies after the companion, not {wanted}")
    return found


def seconds_with_the_crowd(reading):
    return [second for phase in WITH_THE_CROWD for second in reading.seconds.get(phase, ())]


def fewest_living(reading):
    return min(second.living for second in seconds_with_the_crowd(reading))


def with_a_target(reading):
    """The fewest and the most zombies after the companion: once settled where all should be, throughout where none."""
    when = reading.seconds[MEASURED] if reading.kind.with_a_target else seconds_with_the_crowd(reading)
    counts = [second.after_the_companion for second in when]
    return min(counts), max(counts)


# ---- the limit ----

@dataclass(frozen=True)
class Baseline:
    phase: str
    tick_ms: float
    other_load_percent: float


def baselines(reading):
    """The reading's baselines: the mean tick time and the mean other load of each."""
    return [Baseline(phase, fmean(reading.ticks[phase]), other_load(reading, phase))
            for phase in BASELINES if reading.ticks.get(phase) and reading.seconds.get(phase)]


def other_load(reading, phase):
    return fmean(second.other_load for second in reading.seconds[phase])


def over_the_limit(found, limit):
    """How these baselines are over the limit, one phrase each. Empty when they are not, or when no limit is set."""
    if not limit.is_set():
        return []
    over = []
    for baseline in found:
        if baseline.tick_ms > limit.baseline_ms:
            over.append(f"{baseline.phase} tick time {baseline.tick_ms:.3f} ms, over {limit.baseline_ms}")
        if baseline.other_load_percent > limit.other_load_percent:
            over.append(f"{baseline.phase} other load {baseline.other_load_percent:.1f} %, over"
                        f" {limit.other_load_percent}")
    return over


# ---- the table ----

def percentile(values, percent):
    """By nearest rank: of 6,000 values the 95th percentile is number 5,700 in order."""
    ordered = sorted(values)
    return ordered[max(math.ceil(len(ordered) * percent / 100), 1) - 1]


@dataclass(frozen=True)
class Summary:
    """One reading's numbers, all of its measured ticks."""
    block: Block
    kind: Kind
    mean: float
    p95: float
    median: float
    slowest: float
    server_average: float
    other_load: float
    living: int
    with_a_target: tuple
    companion_moved: float


def summary(block, reading):
    ticks, seconds = reading.ticks[MEASURED], reading.seconds[MEASURED]
    return Summary(block, reading.kind, fmean(ticks), percentile(ticks, 95), median(ticks), max(ticks),
                   fmean(second.server_average_ms - second.own_work_ms for second in seconds),
                   other_load(reading, MEASURED), fewest_living(reading), with_a_target(reading),
                   max(second.companion_moved for second in seconds))


def table(finished, left_aside):
    """The result as markdown, from finished blocks' files alone. left_aside: the other files' turns and names."""
    finished = sorted(finished, key=lambda each: each.block.number)
    summaries = [summary(each.block, reading) for each in finished for reading in each.readings]
    return "\n\n".join(("\n".join(part) for part in (
        _made_from(finished), _kinds_table(summaries), _differences_table(summaries), _readings_table(summaries),
        _baselines_table(finished), _order_list(finished, left_aside)))) + "\n"


def _made_from(finished):
    blocks = ", ".join(f"{each.block.number} ({each.block.letter})" for each in finished)
    servers = {" / ".join(reading.about) for each in finished for reading in each.readings}
    settings = {each.settings.strip().replace("\t", " / ") for each in finished}
    return [f"Made from {len(finished)} finished blocks: {blocks}.", "",
            *[f"- {each}" for each in (*sorted(servers), *sorted(settings))]]


def _kinds_table(summaries):
    rows = ["All times in ms. Mean and 95th percentile: the average of the kind's readings, with the lowest and the"
            " highest of them. With a target: the fewest and the most.", "",
            "| Kind | Readings | Mean | 95th percentile | Slowest tick | Fewest living | With a target |",
            "|---|---|---|---|---|---|---|"]
    for kind in KINDS.values():
        own = [each for each in summaries if each.kind == kind]
        if own:
            rows.append(f"| {kind.number} {kind.title} | {len(own)} | {_average([each.mean for each in own])}"
                        f" | {_average([each.p95 for each in own])} | {max(each.slowest for each in own):.2f}"
                        f" | {min(each.living for each in own)}"
                        f" | {_span([count for each in own for count in each.with_a_target])} |")
    return rows


def _average(values):
    return f"{fmean(values):.3f} ({min(values):.3f} to {max(values):.3f})"


def _span(counts):
    return str(min(counts)) if min(counts) == max(counts) else f"{min(counts)} to {max(counts)}"


def _differences_table(summaries):
    rows = ["Each difference is taken inside a block, then averaged over the blocks.", "",
            "| Difference | Is the cost of | Blocks | Mean | 95th percentile |", "|---|---|---|---|---|"]
    for more, less, meaning in DIFFERENCES:
        pairs = [(one, other) for one in summaries for other in summaries
                 if one.block == other.block and (one.kind.name, other.kind.name) == (more, less)]
        if pairs:
            rows.append(f"| {KINDS[more].number} minus {KINDS[less].number} | {meaning} | {len(pairs)}"
                        f" | {_average([one.mean - other.mean for one, other in pairs])}"
                        f" | {_average([one.p95 - other.p95 for one, other in pairs])} |")
    return rows


def _readings_table(summaries):
    rows = ["Every reading. The server's own average, less what this measurement itself took, is a cross-check of the"
            " mean. Other load: the machine's processor load less the server's own, in percent of the machine.", "",
            "| Block | Kind | Mean | 95th percentile | Median | Slowest tick | Server's own average | Other load"
            " | Fewest living | With a target | Companion moved, blocks |",
            "|---|---|---|---|---|---|---|---|---|---|---|"]
    rows += [f"| {each.block.number} {each.block.letter} | {each.kind.number} {each.kind.title} | {each.mean:.3f}"
             f" | {each.p95:.3f} | {each.median:.3f} | {each.slowest:.2f} | {each.server_average:.3f}"
             f" | {each.other_load:.1f} | {each.living} | {_span(each.with_a_target)} | {each.companion_moved:.2f} |"
             for each in summaries]
    return rows


def _baselines_table(finished):
    rows = ["Baselines: the arena and the companion, no mobs.", "",
            "| Block | When | Mean tick time | Other load |", "|---|---|---|---|"]
    for each in finished:
        for reading in each.readings:
            for baseline in baselines(reading):
                rows.append(f"| {each.block.number} {each.block.letter} | {baseline.phase.lower().replace('_', ' ')}"
                            f" | {baseline.tick_ms:.3f} | {baseline.other_load_percent:.1f} |")
    return rows


def _order_list(finished, left_aside):
    broken = order_notes([(each.turn, each.block.number) for each in finished], left_aside)
    if not broken:
        return ["The order: as planned, with nothing between the blocks."]
    return ["The order was broken:", "", *[f"- {each}" for each in broken]]


def order_notes(finished, left_aside):
    """Where the blocks' planned order was broken. Both are lists of (turn, ...): a block's number, a file's name."""
    notes = []
    by_number = sorted(finished, key=lambda each: each[1])
    for (turn, number), (next_turn, next_number) in zip(by_number, by_number[1:]):
        if next_number != number + 1:
            notes.append(f"between block {number} and block {next_number} a block is missing")
        if next_turn < turn:
            notes.append(f"block {next_number} was run before block {number}")
        between = [name for aside, name in sorted(left_aside) if turn < aside < next_turn]
        if between:
            notes.append(f"between block {number} and block {next_number} lay {', '.join(between)}")
    if by_number:
        before = [name for aside, name in sorted(left_aside) if aside < by_number[0][0]]
        if before:
            notes.insert(0, f"before block {by_number[0][1]} lay {', '.join(before)}")
    return notes
