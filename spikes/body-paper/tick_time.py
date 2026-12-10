"""Measures the server's tick time with 200 mobs near one companion, and writes down what it measured.

A measurement, not a check: nothing in the full run calls it, it adds no row to the checks' results, and it decides
nothing about a build. How to call it: USAGE below; what is measured and why: README.md, "Measuring the tick time".

It runs a plan block by block. A block is two or three kinds of scene, each in a fresh server in a world of its own,
which is cleared before each start. The block's file is written as it goes, partly here and partly by the plugin
(TickTimeRun), and gets its last line, "finished", only when all of it holds. So the files in the results folder are all
there is to know: started again, it leaves the finished blocks, gives a cut-off one a name that says so, and goes on.
It ends only the server it started itself. No file is ever written over.

What a reading is, when one is thrown away, the limit and the table: tick_time_results.py.
"""

import shutil
import sys
import time
from pathlib import Path

from demo_start_check import ENABLING_FAILED, DemoServer
from tick_time_results import (FINISHED, SET_ASIDE, TOOK, Block, BlockFile, Lengths, Limit, Plan, baselines, block_line,
                               broken_guards, is_finished, line, over_the_limit, phases_of, set_of_blocks,
                               settings_line, table, turn_of)

USAGE = """Measures the server's tick time with 200 mobs near one companion.

    python tick_time.py measure <java> <server jar> <results folder> [--one-block]
    python tick_time.py dry-run <java> <server jar> <results folder> [--one-block]
    python tick_time.py trial   <java> <server jar> <results folder> [--one-block]
    python tick_time.py table   <results folder>
    python tick_time.py stop    <results folder>

measure  the whole set, or what is left of it; with --one-block the next block only
dry-run  two kinds at full length, with no limit: their baselines are what the limit is set from
trial    the whole set with every block cut down to a minute or two, with no limit
table    the table once more, from the finished blocks' files alone
stop     asks the one that is running in this folder to stop: its server ends by its stop command, and the block it was
         in is set aside as cut off. The same command as before goes on from there

The plugin has to be in the server folder (./gradlew installPlugin). Each plan needs a results folder of its own.
"""

# The limit a block's two baselines must stay under, set from the dry runs on the machine that measures, before the
# first measured block. The set is not measured until both are filled in.
LIMIT = Limit(baseline_ms=None, other_load_percent=None)

FULL = Lengths(empty_warm_up=2400, baseline=1200, warm_up=2400, measured=6000, empty_settle=200)
SHORT = Lengths(empty_warm_up=200, baseline=200, warm_up=300, measured=300, empty_settle=100)

PLANS = {plan.name: plan for plan in (
    Plan("measure", set_of_blocks(), FULL, LIMIT),
    Plan("dry-run", (Block(1, "D", ("SEEN_WITH",)), Block(2, "D", ("BOXED_WITH",))), FULL),
    Plan("trial", set_of_blocks(), SHORT),
)}
ONE_BLOCK = "--one-block"

# How often one block is run again in one go, after a run that was over the limit or thrown away, before it is given up.
REPEATS = 2

# It begins with "demo", which copy-server.sh leaves behind.
WORLD = "demo-tick-time"

# In seconds. A start takes about 10, a stop about 5. A server that needs three times a tick's own 50 ms is given up.
START_LIMIT = 180
STOP_LIMIT = 60
LOOK_EVERY = 1
SLOWEST_TICK = 0.15

CUT_OFF, OVER_THE_LIMIT, THROWN_AWAY = "cut-off", "over-the-limit", "thrown-away"
STOP_ASKED = "stop-asked"  # A file of this name in the results folder is the question.


class NotRun(Exception):
    """Why nothing more was run."""


class Stopped(NotRun):
    """Somebody asked."""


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
    aside = free_name(path.with_name(f"{path.stem}.{why}{path.suffix}"))
    path.rename(aside)
    return aside


def is_aside(path):
    return "." in path.stem


def next_turn(folder):
    return 1 + max((turn_of(text_of(path)) for path in folder.glob("block-*.tsv")), default=0)


def finished_blocks(folder, plan):
    """The numbers of the finished blocks. A cut-off one is renamed first; one of another plan is refused."""
    finished = set()
    for block in plan.blocks:
        path = file_of(folder, block)
        if not path.exists():
            continue
        if not is_finished(text_of(path)):
            say(f"{path.name} was cut off: now {rename_aside(path, CUT_OFF).name}, and its block is run again")
        elif read(path).settings != settings_line(plan):
            raise NotRun(f"{path.name} was run with other settings than this plan's. Give it a folder of its own")
        else:
            finished.add(block.number)
    return finished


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


def run_server(command, server, output, ticks, stop_asked):
    """Starts the server and waits until it ends by itself. One that does not is stopped, and its reading has no end.
    Raises Stopped, with the server stopped, once there is a file stop_asked."""
    clear_the_world(server)
    with DemoServer(command, server, output) as running:
        up = running.wait_until_up(START_LIMIT)
        if not up or any(ENABLING_FAILED in each for each in running.lines):
            running.stop(STOP_LIMIT)
            return
        latest = time.monotonic() + ticks * SLOWEST_TICK + STOP_LIMIT
        while not running.ended_by_itself(LOOK_EVERY):
            if stop_asked.exists():
                running.stop(STOP_LIMIT)
                raise Stopped("as asked. The same command goes on from here")
            if time.monotonic() > latest:
                running.stop(STOP_LIMIT)


# ---- a block, and the plan ----

def run_block(block, plan, java, jar, folder):
    """Runs the block once. True if it is finished; if not, its file says why, under a name that says so."""
    turn = next_turn(folder)
    path = file_of(folder, block)
    with path.open("x", encoding="utf-8", newline="\n") as file:
        file.write(block_line(turn, block) + settings_line(plan))
    logs = folder / "logs"
    logs.mkdir(exist_ok=True)
    for kind in block.kinds:
        say(f"block {block.number} ({block.letter}): {kind} started")
        started = time.monotonic()
        try:
            run_server(server_command(java, jar, block, kind, plan.lengths, path), jar.parent,
                       free_name(logs / f"turn-{turn}-{kind}.log"),
                       sum(ticks for _, ticks in phases_of(block, kind, plan.lengths)), folder / STOP_ASKED)
        except Stopped:
            rename_aside(path, CUT_OFF)
            (folder / STOP_ASKED).unlink()
            raise
        took = round(time.monotonic() - started)
        fault = fault_of(path, block, kind, plan)
        if fault:
            return set_aside(path, *fault)
        add(path, line(TOOK, kind, took))
    add(path, line(FINISHED))
    say(f"block {block.number} ({block.letter}): finished")
    return True


def fault_of(path, block, kind, plan):
    """Why the block cannot stand after this kind's server, as the name it is set aside under and the reasons. None
    when the reading holds and its baselines are within the limit."""
    readings = read(path).readings
    if not readings or readings[-1].kind.name != kind:
        return THROWN_AWAY, [f"{kind}: the server never came to its reading"]
    broken = broken_guards(readings[-1], phases_of(block, kind, plan.lengths))
    if broken:
        return THROWN_AWAY, [f"{kind}: {each}" for each in broken]
    over = over_the_limit(baselines(readings[-1]), plan.limit)
    return (OVER_THE_LIMIT, over) if over else None


def set_aside(path, name, why):
    add(path, line(SET_ASIDE, "; ".join(why)))
    say(f"set aside as {rename_aside(path, name).name}: {'; '.join(why)}")
    return False


def run_with_repeats(block, plan, java, jar, folder):
    for _ in range(1 + REPEATS):
        if run_block(block, plan, java, jar, folder):
            return
    raise NotRun(f"block {block.number} ({block.letter}) was set aside {1 + REPEATS} times in a row, and is not tried"
                 " again. The set-aside files say why. Started again, it begins with this block")


def run_plan(plan, java, jar, folder, one_block=False):
    """Runs what is left of the plan, or its next block only. Writes the table when every block is finished."""
    folder.mkdir(parents=True, exist_ok=True)
    (folder / STOP_ASKED).unlink(missing_ok=True)  # Asked when nothing ran here.
    finished = finished_blocks(folder, plan)
    left = [block for block in plan.blocks if block.number not in finished]
    for block in left[:1] if one_block else left:
        run_with_repeats(block, plan, java, jar, folder)
        finished.add(block.number)
    say(f"{len(finished)} of {len(plan.blocks)} blocks finished")
    if len(finished) == len(plan.blocks):
        write_table(folder)


def write_table(folder):
    files = list(folder.glob("block-*.tsv"))
    finished = [read(path) for path in files if not is_aside(path) and is_finished(text_of(path))]
    if not finished:
        raise NotRun("there is no finished block to make a table from")
    left_aside = [(turn_of(text_of(path)), path.name) for path in files if is_aside(path)]
    path = free_name(folder / "table.md")
    path.write_text(table(finished, left_aside), encoding="utf-8", newline="\n")
    say(f"the table is in {path.name}")


def say(what):
    print(f"tick time: {what}", flush=True)


def main(args):
    one_block = ONE_BLOCK in args
    args = [each for each in args if each != ONE_BLOCK]
    try:
        if len(args) == 2 and args[0] == "table":
            write_table(Path(args[1]))
        elif len(args) == 2 and args[0] == "stop":
            (Path(args[1]) / STOP_ASKED).touch()
        elif len(args) == 4 and args[0] in PLANS:
            plan = PLANS[args[0]]
            if plan.name == "measure" and not plan.limit.is_set():
                raise NotRun("the limit is not set. Fill in LIMIT in tick_time.py from the dry runs' baselines first")
            run_plan(plan, args[1], Path(args[2]).resolve(), Path(args[3]).resolve(), one_block)
        else:
            sys.exit(USAGE)
    except NotRun as why:
        sys.exit(f"tick time: stopped, {why}")


if __name__ == "__main__":
    main(sys.argv[1:])
