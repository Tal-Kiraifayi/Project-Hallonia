"""Measures the server's tick time with 200 mobs near one companion, and writes down what it measured.

A measurement, not a check: nothing in the full run calls it, it adds no row to the checks' results, and it decides
nothing about a build. How to call it: USAGE below; what is measured and why: README.md, "Measuring the tick time".

It runs a plan block by block. A block is two or three kinds of scene, each in a fresh server in a world of its own,
which is cleared before each start. The block's file is written as it goes, partly here and partly by the plugin
(TickTimeRun), and its last line says how it ended: finished, or set aside and why. So the files in the results folder
are all there is to know: started again, it leaves the finished blocks, gives a cut-off one a name that says so, and
goes on. It ends only the server it started itself. No file is ever written over.

A block set aside is run again, and the whole set has at most REPEATS such repeats, counted from the files, however
often it is started. An interruption is no repeat. It is told apart by what the file does not say: this script writes
the last line only after it has judged a reading, so a file without one belongs to a run that ended before anything was
judged. If the server goes first, as it may when the machine restarts, its reading is not whole: then the script judges
nothing either, names the block cut off, and stops.

What a reading is, what sets a block aside and the table: tick_time_results.py.
"""

import math
import shutil
import subprocess
import sys
import time
from dataclasses import dataclass
from datetime import datetime, timezone
from pathlib import Path

from demo_start_check import ENABLING_FAILED, DemoServer
from tick_time_results import (BASELINE_OVER, FINISHED, GUARD_BROKEN, IDLE, LOAD, RESULT, SET_ASIDE, TOOK, WARM_UP,
                               START_AND_STOP, Attempt, Block, BlockFile, Lengths, Limit, Plan, block_line, ending_of,
                               fault_in, fits, is_finished, line, phases_of, read_idle, seconds_needed, set_of_blocks,
                               settings_line, table, turn_of)

USAGE = """Measures the server's tick time with 200 mobs near one companion.

    python tick_time.py idle    <java> <server jar> <results folder> [--until <time>]
    python tick_time.py measure <java> <server jar> <results folder> [--until <time>] [--one-block]
    python tick_time.py dry-run <java> <server jar> <results folder> [--until <time>] [--one-block]
    python tick_time.py trial   <java> <server jar> <results folder> [--until <time>] [--one-block]
    python tick_time.py table   <results folder>
    python tick_time.py stop    <results folder>

idle     ten minutes of the machine's processor load with no server of the measurement, run before the set
measure  the whole set, or what is left of it; with --one-block the next block only
dry-run  two kinds at full length, with no limit: their baselines are what the limit is set from
trial    the whole set with every block cut down to a minute or two, with no limit
table    the table once more, from the finished blocks' files alone
stop     asks the one that is running in this folder to stop: its server ends by its stop command, and the block it was
         in is set aside as cut off. The same command as before goes on from there
--until  the latest end time, in UTC, as 2026-01-31T12:00Z. A block that could not be over by then is not started

The plugin has to be in the server folder (./gradlew installPlugin). Each plan needs a results folder of its own.
"""

# What a block's two baselines may be at most, in mean tick time and in other load; the other load also in the mean of
# each kind's measured minutes. Set from the dry runs on the machine that measures, before the first measured block.
LIMIT = Limit(baseline_ms=0.2, other_load_percent=5.0)

FULL = Lengths(empty_warm_up=2400, baseline=1200, warm_up=3600, measured=6000, empty_settle=200)
SHORT = Lengths(empty_warm_up=200, baseline=200, warm_up=300, measured=300, empty_settle=100)
IDLE_SECONDS = 600

PLANS = {plan.name: plan for plan in (
    Plan("measure", set_of_blocks(), FULL, LIMIT),
    Plan("dry-run", (Block(1, "D", ("SEEN_WITH",)), Block(2, "D", ("BOXED_WITH",))), FULL),
    Plan("trial", set_of_blocks(), SHORT),
)}
ONE_BLOCK = "--one-block"
UNTIL, UNTIL_FORM = "--until", "%Y-%m-%dT%H:%MZ"

# How many blocks that were set aside are run again in the whole set. A third is not: the measurement is then not done.
REPEATS = 2

# It begins with "demo", which copy-server.sh leaves behind.
WORLD = "demo-tick-time"

# In seconds. A start takes about 10, a stop about 5. A server that needs three times a tick's own 50 ms is given up.
START_LIMIT = 180
STOP_LIMIT = 60
LOOK_EVERY = 1
SLOWEST_TICK = 0.15

CUT_OFF = "cut off"
# The plugin's own lines (TickTimeRun), as they stand in the server's output.
BROKEN_OFF = "SPIKE|measure|broken off"
PLUGIN_JAR = "plugins/hallonia-body-spike.jar"
IDLE_CLASS = "dev.hallonia.spike.paper.IdleLoad"

STOP_ASKED = "stop-asked"  # A file of this name in the results folder is the question.


class NotRun(Exception):
    """Why nothing more was run."""


class CutOff(NotRun):
    """The server was gone before its reading was whole, and nothing of the reading was judged."""


class Stopped(CutOff):
    """Somebody asked."""


@dataclass(frozen=True)
class Run:
    """What the command line says: with what, where the files go, and the latest end time or None."""
    java: str
    jar: Path
    folder: Path
    until: datetime | None = None


def now():
    return datetime.now(timezone.utc)


def is_past(until):
    return not fits(0, now(), until)


# ---- the results folder ----

def file_of(folder, block):
    return folder / f"block-{block.number}-{block.letter}.tsv"


def free_name(path):
    """This name, or the first of name-2, name-3 and so on that nothing has."""
    number, free = 1, path
    while free.exists():
        number += 1
        free = path.with_name(f"{path.stem}-{number}{path.suffix}")
    return free


def text_of(path):
    return path.read_text(encoding="utf-8")


def read(path):
    return BlockFile(text_of(path))


def add(path, text):
    """On a line of its own, also after a line the server did not live to end."""
    begun = text_of(path)
    with path.open("a", encoding="utf-8", newline="\n") as file:
        file.write(text if begun.endswith("\n") else "\n" + text)


def rename_aside(path, why):
    """why: CUT_OFF, or one of the three reasons a block is set aside for."""
    name = why.replace(":", "").replace(" ", "-")
    aside = free_name(path.with_name(f"{path.stem}.{name}{path.suffix}"))
    path.rename(aside)
    return aside


def is_aside(path):
    return "." in path.stem


def next_turn(folder):
    return 1 + max((turn_of(text_of(path)) for path in folder.glob("block-*.tsv")), default=0)


def finished_blocks(folder, plan):
    """The numbers of the finished blocks. One not finished is renamed first; one of another plan is refused."""
    finished = set()
    for block in plan.blocks:
        path = file_of(folder, block)
        if not path.exists():
            continue
        ending = ending_of(text_of(path))
        if ending != FINISHED:
            why = ending or CUT_OFF
            say(f"{path.name} was {why}: now {rename_aside(path, why).name}, and its block is run again")
        elif read(path).settings != settings_line(plan):
            raise NotRun(f"{path.name} was run with other settings than this plan's. Give it a folder of its own")
        else:
            finished.add(block.number)
    return finished


def set_aside_so_far(folder):
    """How many blocks were set aside, in this start and all before it. The cut-off ones are not among them."""
    return sum((ending_of(text_of(path)) or "").startswith(SET_ASIDE) for path in folder.glob("block-*.tsv"))


# ---- one server ----

def server_command(java, jar, block, kind, lengths, file):
    planned = ",".join(f"{phase}:{ticks}" for phase, ticks in phases_of(block, kind, lengths))
    return [java, "-Xms2G", "-Xmx2G", "-Dhallonia.spike.mode=measure", f"-Dhallonia.measure.kind={kind}",
            f"-Dhallonia.measure.phases={planned}", f"-Dhallonia.measure.file={file}",
            "-jar", jar.name, "--nogui", "--world", WORLD]


def clear_the_world(server):
    """So that every reading starts from the same: no mob, no block and no hour left by the one before it."""
    try:
        if (server / WORLD).exists():
            shutil.rmtree(server / WORLD)
    except OSError as error:
        raise NotRun("the measurement's world cannot be cleared. A server that an earlier run left running may hold it:"
                     " it ends by itself when its reading is over") from error


def begun(kind, phase):
    return f"SPIKE|measure|{kind}|{phase}"


class Watch:
    """What may end a server before its time: somebody asked, the latest end time came, or its first baseline is over
    the limit. That one is read once, when the crowd comes: until then the file is the plugin's alone."""

    def __init__(self, path, kind, planned, limit, until):
        self._path, self._kind, self._planned, self._limit = path, kind, planned, limit
        self._stop_asked = path.parent / STOP_ASKED
        self._until = until
        self._is_judged = False

    def seconds_left(self):
        return (self._until - now()).total_seconds() if self._until else math.inf

    def says_stop(self, output):
        if self._stop_asked.exists() or is_past(self._until):
            return True
        if self._is_judged or not any(begun(self._kind, WARM_UP) in each for each in output):
            return False
        self._is_judged = True
        reason, _ = fault_in(read(self._path).readings[-1], self._planned, self._limit) or (None, None)
        return reason == BASELINE_OVER


def run_server(command, server, output, ticks, watch):
    """Starts the server and waits until it ends by itself, or stops it when the watch says so. What was wrong if the
    reading was given up, None if not."""
    clear_the_world(server)
    with DemoServer(command, server, output) as running:
        up = running.wait_until_up(min(START_LIMIT, watch.seconds_left()))
        if not up or any(ENABLING_FAILED in each for each in running.lines):
            running.stop(STOP_LIMIT)
            raise CutOff(f"the server did not start its reading: see {output.name}")
        latest = time.monotonic() + ticks * SLOWEST_TICK + STOP_LIMIT
        while not running.ended_by_itself(LOOK_EVERY):
            if watch.says_stop(running.lines):
                running.stop(STOP_LIMIT)
            elif time.monotonic() > latest:
                running.stop(STOP_LIMIT)
                return "the server needed more than three times its ticks' own time"
    if any(BROKEN_OFF in each for each in running.lines):
        return "the plugin broke the reading off"
    return None


# ---- a block, and the plan ----

def run_block(block, plan, run):
    """Runs the block once. True if it is finished; if not, its file says why, under a name that says so."""
    turn = next_turn(run.folder)
    path = file_of(run.folder, block)
    with path.open("x", encoding="utf-8", newline="\n") as file:
        file.write(block_line(turn, block) + settings_line(plan))
    try:
        for kind in block.kinds:
            say(f"block {block.number} ({block.letter}): {kind} started")
            fault = run_kind(block, kind, plan, run, path, f"turn-{turn}-{kind}.log")
            if fault:
                return set_aside(path, *fault)
    except CutOff:
        rename_aside(path, CUT_OFF)
        (run.folder / STOP_ASKED).unlink(missing_ok=True)
        raise
    add(path, line(FINISHED))
    say(f"block {block.number} ({block.letter}): finished")
    return True


def run_kind(block, kind, plan, run, path, log):
    """One kind in its own server. Why its block cannot stand, as fault_in says it; None when it can."""
    out_of_time = CutOff("the latest end time came before the block was over, and its server is stopped. The same"
                         " command with a later time goes on from here")
    if is_past(run.until):
        raise out_of_time
    planned = phases_of(block, kind, plan.lengths)
    logs = path.parent / "logs"
    logs.mkdir(exist_ok=True)
    started = time.monotonic()
    given_up = run_server(server_command(run.java, run.jar, block, kind, plan.lengths, path), run.jar.parent,
                          free_name(logs / log), sum(ticks for _, ticks in planned),
                          Watch(path, kind, planned, plan.limit, run.until))
    took = round(time.monotonic() - started)
    if (path.parent / STOP_ASKED).exists():
        raise Stopped("as asked. The same command goes on from here")
    if given_up:
        return GUARD_BROKEN, [f"{kind}: {given_up}"]
    reading = next((each for each in read(path).readings if each.kind.name == kind), None)
    fault = fault_in(reading, planned, plan.limit) if reading else None
    if fault and fault[0] == BASELINE_OVER:
        return fault
    if not reading or not reading.ended:
        if is_past(run.until):
            raise out_of_time
        raise CutOff("the server ended before its reading was whole, and nothing here had ended it. The same command"
                     f" goes on from here. If it happens again, {log} may say why")
    if not fault:
        add(path, line(TOOK, kind, took))
    return fault


def set_aside(path, reason, why):
    add(path, line(reason, "; ".join(why)))
    say(f"{reason}, as {rename_aside(path, reason).name}: {'; '.join(why)}")
    return False


def run_until_finished(block, plan, run, missing):
    """missing: this block and the ones after it, by name."""
    while True:
        if set_aside_so_far(run.folder) > REPEATS:
            raise NotRun(f"and the measurement is NOT done. To run block {block.number} ({block.letter}) again would be"
                         f" repeat number {REPEATS + 1}, and the whole set has at most {REPEATS}. Every file is kept,"
                         " and those set aside say why")
        needed = seconds_needed(block, plan.lengths)
        if not fits(needed, now(), run.until):
            raise NotRun(f"and the measurement is NOT done. Block {block.number} ({block.letter}) needs up to"
                         f" {needed / 60:.0f} minutes and would not be over by {run.until:{UNTIL_FORM}}, so it is not"
                         f" started. Missing: {missing}. Every file is kept. The same command with a later time goes on"
                         " from here")
        if run_block(block, plan, run):
            return


def run_plan(plan, run, one_block=False):
    """Runs what is left of the plan, or its next block only. Writes the table when every block is finished."""
    folder = run.folder
    folder.mkdir(parents=True, exist_ok=True)
    (folder / STOP_ASKED).unlink(missing_ok=True)  # Asked when nothing ran here.
    finished = finished_blocks(folder, plan)
    left = [block for block in plan.blocks if block.number not in finished]
    for number, block in enumerate(left[:1] if one_block else left):
        missing = ", ".join(f"{each.number} ({each.letter})" for each in left[number:])
        run_until_finished(block, plan, run, missing)
        finished.add(block.number)
    say(f"{len(finished)} of {len(plan.blocks)} blocks finished")
    if len(finished) == len(plan.blocks):
        write_table(folder)


def write_table(folder):
    files = [(path, text_of(path)) for path in folder.glob("block-*.tsv")]
    finished = [BlockFile(text) for path, text in files if is_finished(text) and not is_aside(path)]
    if not finished:
        raise NotRun("there is no finished block to make a table from")
    attempts = [Attempt(turn_of(text), " ".join(path.stem.partition(".")[0].split("-")[1:]), path.name,
                        what_became_of(path, text)) for path, text in files]
    idles = [read_idle(text) for text in map(text_of, sorted(folder.glob("idle*.tsv"))) if is_finished(text)]
    path = free_name(folder / "table.md")
    path.write_text(table(finished, attempts, idles), encoding="utf-8", newline="\n")
    say(f"the table is in {path.name}")


def what_became_of(path, text):
    if ending_of(text):
        return text.splitlines()[-1].replace("\t", ": ")
    return CUT_OFF if is_aside(path) else "not finished"


# ---- the idle reading ----

def idle_command(java, jar, seconds):
    return [java, "-cp", str(jar.parent / PLUGIN_JAR), IDLE_CLASS, str(seconds)]


def run_idle(run):
    """The machine's load with no server of the measurement, read as the blocks read it, every second with its time, so
    that a short load that comes back can be seen."""
    if not fits(IDLE_SECONDS + START_AND_STOP, now(), run.until):
        raise NotRun(f"the idle reading of {IDLE_SECONDS} seconds would not be over by {run.until:{UNTIL_FORM}}, so it"
                     " is not started")
    run.folder.mkdir(parents=True, exist_ok=True)
    path = free_name(run.folder / "idle.tsv")
    say(f"idle reading: {IDLE_SECONDS} seconds")
    with (path.open("x", encoding="utf-8", newline="\n") as file,
          subprocess.Popen(idle_command(run.java, run.jar, IDLE_SECONDS), stdout=subprocess.PIPE, text=True) as reader):
        file.write(line(IDLE, time.strftime("%Y-%m-%d"), f"{IDLE_SECONDS} seconds"))
        samples = []
        for sample in reader.stdout:
            samples.append(sample.split())
            file.write(line(LOAD, time.strftime("%H:%M:%S"), *samples[-1]))
            file.flush()
            if is_past(run.until):
                reader.terminate()
                break
    if len(samples) != IDLE_SECONDS or not all(0 <= float(load) <= 100 for sample in samples for load in sample):
        raise NotRun(f"the idle reading in {path.name} is not whole: it has {len(samples)} of {IDLE_SECONDS} seconds,"
                     " or one whose load could not be read")
    found = read_idle(text_of(path))
    result = (f"mean {found.mean:.1f} %", f"highest {found.highest:.1f} %")
    add(path, line(RESULT, *result) + line(FINISHED))
    say(f"idle reading: {', '.join(result)}, in {path.name}. The limit for a block is a mean of"
        f" {LIMIT.other_load_percent} %")


def say(what):
    print(f"tick time: {what}", flush=True)


def take_until(args):
    """The latest end time, taken out of the arguments; None when there is none."""
    if UNTIL not in args:
        return None
    at = args.index(UNTIL)
    given = args[at + 1:at + 2]
    del args[at:at + 2]
    try:
        return datetime.strptime("".join(given), UNTIL_FORM).replace(tzinfo=timezone.utc)
    except ValueError:
        raise NotRun(f"the end time cannot be read: {' '.join(given) or 'there is none'}. It is in UTC, as"
                     " 2026-01-31T12:00Z") from None


def main(args):
    one_block = ONE_BLOCK in args
    args = [each for each in args if each != ONE_BLOCK]
    try:
        until = take_until(args)
        if len(args) == 2 and args[0] == "table":
            write_table(Path(args[1]))
        elif len(args) == 2 and args[0] == "stop":
            (Path(args[1]) / STOP_ASKED).touch()
        elif len(args) == 4 and args[0] == "idle":
            run_idle(Run(args[1], Path(args[2]).resolve(), Path(args[3]).resolve(), until))
        elif len(args) == 4 and args[0] in PLANS:
            plan = PLANS[args[0]]
            if plan.name == "measure" and not plan.limit.is_set():
                raise NotRun("the limit is not set. Fill in LIMIT in tick_time.py from the dry runs' baselines first")
            run_plan(plan, Run(args[1], Path(args[2]).resolve(), Path(args[3]).resolve(), until), one_block)
        else:
            sys.exit(USAGE)
    except NotRun as why:
        sys.exit(f"tick time: stopped, {why}")


if __name__ == "__main__":
    main(sys.argv[1:])
