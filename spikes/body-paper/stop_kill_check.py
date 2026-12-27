"""Starts real servers of its own, stops one and kills two, and says whether the companion's pack is of the same moment
as its owner's inventory when the same id joins again, each item once.

How to call it: USAGE below. The Gradle task stopKillCheck calls it in every full run, after demo_start_check.py.

The page (docs/companion-persistence-stored-record.md, section 6, step 5, and section 10.8, slice 8) asks what a stop
and a kill leave, with the LIVE record. The plugin's own demo uses it only when the start option
-Dhallonia.spike.records=live is given and the server's main world is demo_start_check.py's own (WORLD). Each case
starts a server of that kind, lets the game's own player of StartCheckDriver join through the real join path (its player
file on disk, a connection in memory, no client), sets up a pack and the owner's things, ends the server one way, starts
it again and lets the same id join. Each case adds one row to the checks' results file, in the runner's own form.

The three cases and what each must show (the expected values are the page's, never what a run gave):

- stop: a stop with the pack window open, a stack in hand and a pick-up, as the demo's last tick has been and gone.
  Everything is as at the stop: the stack from the pack is once in the inventory, and not in the pack, and the pick-up
  is in the pack. Ended through the plugin's own
  stop (StartCheckDriver calls Bukkit#shutdown), which is the real stop with a player still online.
- save, then kill: a change and, in the same tick, the game's save of its players; then the process is killed. Pack and
  inventory are as at the save.
- change, then kill: the state is saved with the server's own save-all, then pack and inventory change, which no save
  sees, and the process is killed. Pack and inventory are as at the save before the change, for both.
- the option on another world: the demo keeps the shadow, says so, and the driver is not there.

The kill is process.kill() on the handle this script opened, never by name and never a process it did not start. It
writes only in a check server's folder (check_server.py), keeps and puts back the files demo_start_check.py changes, and
makes and removes one world folder of its own. It prints yes or no, and counts and item names of its made-up items:
never what a file holds, an id or a name of a player.

What this leaves for a person: no client is connected. The player is the game's own, joined without a network
connection, so what a launcher, a screen or a real log-out draws is not seen; the manual cases are in the page.
"""

import re
import shutil
import sys
import uuid
from dataclasses import dataclass, replace
from pathlib import Path

import check_server
import demo_start_check as start_check
from demo_start_check import DemoServer, Limits

USAGE = """Stops one server and kills two, and adds a row for each case to a headless run's results.

    python stop_kill_check.py <java> <server jar> <spike-results.tsv> <folder for the servers' output>

The server folder is the jar's own, and must be a check server's.
"""

# The start option (SpikePlugin: RECORDS_PROPERTY), and the world it counts in (SpikePlugin: START_CHECK_WORLD).
OPTION = "-Dhallonia.spike.records=live"
WORLD = start_check.WORLD
# A world of its own, made here and removed here. Its name begins with WORLD's, so copy-server.sh leaves it behind.
OTHER_WORLD = WORLD + "-other"

# The lines the plugin and the driver write (StartCheckDriver, SpikePlugin).
LIVE_IN_USE = "SPIKE|demo|records|in use: LIVE"
SHADOW_IN_USE = "SPIKE|demo|records|in use: SHADOW"
IGNORED = "SPIKE|demo|records|the option is ignored"
PLUGIN_STOPS = "Disabling HalloniaBodySpike"
SAVED = "Saved the game"
ANSWER = re.compile(r"SPIKE\|startcheck\|(\w+)\|(.*)$")

# What the driver puts in, by name and amount (StartCheckDriver: PACK_AT_FIRST, INVENTORY_AT_FIRST, ADDED_LATER).
BREAD, LOGS, COBBLESTONE, DIAMONDS, MORE_DIAMONDS, COAL = 8, 20, 10, 3, 5, 5

# How long to wait for the driver's answer to one line, and for the server to be saved, in seconds.
ANSWER_LIMIT = 30
# How long to listen for an answer that must not come.
SILENCE = 3

SOLD = "the stop, a save or a kill"


def things(pack, inventory, cursor=None):
    """The four places an item can be, as the driver tells them: each a mapping of kind to amount."""
    return Things(online=True, pack=pack, inventory=inventory, cursor=cursor or {}, ground={})


@dataclass(frozen=True)
class Things:
    """What one look at the owner and the pack showed (StartCheckDriver#show): kind to amount, for each place."""
    online: bool
    pack: dict
    inventory: dict
    cursor: dict
    ground: dict

    def totals(self):
        found = {}
        for place in (self.pack, self.inventory, self.cursor, self.ground):
            for kind, amount in place.items():
                found[kind] = found.get(kind, 0) + amount
        return found


# What the page demands, case by case. The state before the end is what the case staged: if the look just before the end
# does not show it, the case proves nothing. The state after is what the same id finds when it joins again.
FIRST_PACK = {"BREAD": BREAD, "OAK_LOG": LOGS, "COBBLESTONE": COBBLESTONE}
FIRST_INVENTORY = {"DIAMOND": DIAMONDS}
AS_FIRST = things(FIRST_PACK, FIRST_INVENTORY)
# (a) The stack of logs is in hand and 5 coal were picked up in the last tick when the server stops; the plugin's stop
# puts the logs in the inventory and writes the pack with the coal.
IN_HAND = things({"BREAD": BREAD, "COBBLESTONE": COBBLESTONE, "COAL": COAL}, FIRST_INVENTORY, {"OAK_LOG": LOGS})
AT_THE_STOP = things({"BREAD": BREAD, "COBBLESTONE": COBBLESTONE, "COAL": COAL},
                     {"DIAMOND": DIAMONDS, "OAK_LOG": LOGS})
# (c) The cobblestone went to the inventory and 5 diamonds came, and no save has seen it.
CHANGED = things({"BREAD": BREAD, "OAK_LOG": LOGS},
                 {"DIAMOND": DIAMONDS + MORE_DIAMONDS, "COBBLESTONE": COBBLESTONE})


@dataclass(frozen=True)
class Case:
    """One way a server ends, and what it must leave. ends: "stop" or "kill"."""
    id: str
    claim: str
    ends: str
    staged: Things
    expected: Things


CASES = (
    Case("stop_with_a_stack_in_hand_keeps_every_item_once",
         "A stop with the pack window open, a stack in hand and a pick-up after the demo's last tick: when the same id"
         " joins again the pack and the inventory are of the stop, the stack is once in the inventory and not in the"
         " pack, the pick-up is in the pack, and there is no second kit (live record)",
         "stop", IN_HAND, AT_THE_STOP),
    Case("kill_after_a_save_keeps_pack_and_inventory_as_saved",
         "The process killed after a save that came in the tick of a change: when the same id joins again the pack and"
         " the inventory are of that save, each item once (live record)",
         "kill", AS_FIRST, AS_FIRST),
    Case("kill_after_a_change_no_save_saw_keeps_the_save_before",
         "The process killed after a change that no save has seen: when the same id joins again the pack and the"
         " inventory are both as at the save before the change, each item once (live record)",
         "kill", CHANGED, AS_FIRST),
)

OPTION_CASE = Case(
    "live_start_option_is_ignored_on_another_world",
    "The start option for the live record, set on a server whose main world is not the start check's own, is ignored:"
    " the demo says so, keeps the shadow, and the start check's driver is not there",
    "stop", AS_FIRST, AS_FIRST)


@dataclass(frozen=True)
class Facts:
    """What one case showed. None where nothing was read because an earlier step did not come."""
    first_up: bool
    first_in_use: bool
    joined: bool
    staged: Things | None
    ended: bool
    plugin_stopped: bool
    second_up: bool
    second_in_use: bool
    rejoined: bool
    after: Things | None


@dataclass(frozen=True)
class OptionFacts:
    up: bool
    said_ignored: bool
    shadow_in_use: bool
    live_in_use: bool
    driver_answered: bool
    ended_by_stop: bool


# ---- judging ----

def describe(place):
    return ", ".join(f"{kind} {amount}" for kind, amount in sorted(place.items())) or "nothing"


def differences(found, expected, when):
    """Each way a look differs from what must be so, one phrase each: an item twice or gone first, then the places."""
    problems = []
    seen, wanted = found.totals(), expected.totals()
    for kind in sorted(set(seen) | set(wanted)):
        if seen.get(kind, 0) != wanted.get(kind, 0):
            problems.append(f"{when}: {kind} is there {seen.get(kind, 0)} in all, and must be {wanted.get(kind, 0)}")
    for name in ("pack", "inventory", "cursor", "ground"):
        has, should = getattr(found, name), getattr(expected, name)
        if has != should:
            problems.append(f"{when}: the {name} holds {describe(has)}, and must hold {describe(should)}")
    return problems


def problems(case, facts):
    """Everything about a case that is not as it must be, one phrase each. Empty when the case is a pass."""
    found = []
    if not facts.first_up:
        found.append("the first server was not up in time, so nothing was staged")
    elif not facts.first_in_use:
        found.append("the first server did not say that it uses the live record, so this case proves nothing")
    elif not facts.joined:
        found.append("no companion came when the player joined, so nothing was staged")
    elif facts.staged is None:
        found.append("the staged state was not read, so this case proves nothing")
    elif not facts.staged.online:
        found.append("the player was no longer on the server before the end, so this case proves nothing")
    elif differences(facts.staged, case.staged, "staged"):
        found.extend(differences(facts.staged, case.staged, "staged") + ["so this case proves nothing"])
    if case.ends == "stop" and not facts.ended:
        found.append("the server did not end by its own stop in time")
    if case.ends == "stop" and not facts.plugin_stopped:
        found.append("the log has no line of the plugin being stopped, so it did not end through the plugin's stop")
    if case.ends == "kill" and not facts.ended:
        found.append("the process was not there to be killed")
    if not facts.second_up:
        found.append("the second server was not up in time, so nothing was read")
    elif not facts.second_in_use:
        found.append("the second server did not say that it uses the live record")
    elif not facts.rejoined:
        found.append("no companion came when the same id joined again")
    elif facts.after is None:
        found.append("what the same id has was not read")
    else:
        found.extend(differences(facts.after, case.expected, "after"))
    return found


def option_problems(facts):
    found = []
    if not facts.up:
        found.append("the server was not up in time, so nothing was read")
    if not facts.said_ignored:
        found.append("the plugin did not say that it ignores the option")
    if not facts.shadow_in_use or facts.live_in_use:
        found.append("the demo is not on the shadow")
    if facts.driver_answered:
        found.append("the start check's driver answered: it is there in a world it must not be")
    if not facts.ended_by_stop:
        found.append("the server did not end by its stop command")
    return found


def yes_or_no(fact):
    return "not read" if fact is None else "yes" if fact else "no"


def look(found):
    if found is None:
        return "not read"
    return (f"pack {describe(found.pack)}; inventory {describe(found.inventory)}; cursor {describe(found.cursor)};"
            f" ground {describe(found.ground)}")


def row(case, facts):
    """The results row for one case."""
    found = problems(case, facts)
    ending = {"stop": "ended through the plugin's stop", "kill": "killed by its own handle"}[case.ends]
    seen = (f"first server up: {yes_or_no(facts.first_up)}, live: {yes_or_no(facts.first_in_use)}; joined:"
            f" {yes_or_no(facts.joined)}; before the end: [{look(facts.staged)}]; {ending}:"
            f" {yes_or_no(facts.ended)}; second server up: {yes_or_no(facts.second_up)}, live:"
            f" {yes_or_no(facts.second_in_use)}; the same id joined: {yes_or_no(facts.rejoined)}; it has:"
            f" [{look(facts.after)}]; the files changed are put back")
    detail = "; ".join(found) + ". Seen: " + seen if found else seen
    return start_check.results_row(case, not found, detail)


def option_row(facts):
    found = option_problems(facts)
    seen = (f"server up: {yes_or_no(facts.up)}; the plugin said the option is ignored: {yes_or_no(facts.said_ignored)};"
            f" the shadow in use: {yes_or_no(facts.shadow_in_use)}, the live record in use:"
            f" {yes_or_no(facts.live_in_use)}; the start check's driver answered: {yes_or_no(facts.driver_answered)};"
            " the server started here is gone, ended by its stop command: " + yes_or_no(facts.ended_by_stop)
            + "; the world made for it is removed")
    detail = "; ".join(found) + ". Seen: " + seen if found else seen
    return start_check.results_row(OPTION_CASE, not found, detail)


# ---- the driver's answers ----

def parse_tally(text):
    if text == "-":
        return {}
    return {kind: int(amount) for kind, amount in (part.split(":") for part in text.split(","))}


def parse_look(text):
    """A look from the driver's text: online=true|pack=A:1|inventory=B:2|cursor=-|ground=-. None if it is not one."""
    fields = dict(part.split("=", 1) for part in text.split("|") if "=" in part)
    try:
        return Things(online=fields["online"] == "true", pack=parse_tally(fields["pack"]),
                      inventory=parse_tally(fields["inventory"]), cursor=parse_tally(fields["cursor"]),
                      ground=parse_tally(fields["ground"]))
    except (KeyError, ValueError):
        return None


def answer_to(label):
    """A test for a line that is the driver's answer under this label."""
    def is_it(line):
        found = ANSWER.search(line)
        return bool(found) and found.group(1) == label
    return is_it


def text_of(line):
    return ANSWER.search(line).group(2).strip()


def ask(running, typed, label, limit=ANSWER_LIMIT):
    """Types a line into the console and returns the text of the driver's answer under the label; None if none came."""
    since = len(running.lines)
    running.send(typed)
    line = running.wait_for(answer_to(label), since, limit)
    return None if line is None else text_of(line)


def said(running, found):
    return any(found in line for line in running.lines)


# ---- the server ----

def command(java, jar, world, option=True):
    """The server in demo mode, with the start option unless it is left out. The world is named here, as the demo start
    check's own is."""
    asked = [java, "-Xmx2G", "-Dhallonia.spike.mode=demo"]
    if option:
        asked.append(OPTION)
    return asked + ["-jar", jar.name, "--nogui", "--world", world]


def start(server, java, jar, world, output, limits):
    """A server of this check, and whether it is up in time. Used in a with statement by the caller."""
    running = DemoServer(command(java, jar, world), server, output)
    return running, running.wait_until_up(limits.start)


def first_server(case, player, server, java, jar, output, limits):
    """The server that is ended: the player joins, the case is staged, and it ends. Returns what it showed."""
    staged = None
    joined = False
    ended = False
    with DemoServer(command(java, jar, WORLD), server, output) as running:
        up = running.wait_until_up(limits.start)
        in_use = up and said(running, LIVE_IN_USE)
        if in_use:
            joined = (ask(running, f"startcheck join {player}", "join") or "").endswith("companion=true")
        if joined:
            staged = stage(case, running, player)
        if staged is not None and case.ends == "kill":
            ended = running.kill(limits.stop)
        elif staged is not None:
            ended = running.wait_until_gone(limits.stop)
        plugin_stopped = said(running, PLUGIN_STOPS)
    return up, in_use, joined, staged, ended, plugin_stopped


def stage(case, running, player):
    """Sets the case up, as the driver does it, and returns the look just before the end; None if a step did not answer.
    The look comes before the end in a kill, and from the driver itself in the stop, which looks as it ends it."""
    if case.id == CASES[0].id:
        if ask(running, f"startcheck fill {player}", "fill") is None:
            return None
        return parse_look(ask(running, f"startcheck lastchange {player}", "beforeStop") or "")
    if case.id == CASES[1].id:
        if ask(running, f"startcheck fillsave {player}", "fillsave") is None:
            return None
    else:
        if ask(running, f"startcheck fill {player}", "fill") is None:
            return None
        since = len(running.lines)
        running.send("save-all flush")
        if running.wait_for(lambda line: SAVED in line, since, ANSWER_LIMIT) is None:
            return None
        if ask(running, f"startcheck change {player}", "change") is None:
            return None
    return parse_look(ask(running, f"startcheck show {player}", "show") or "")


def second_server(player, server, java, jar, output, limits):
    """The server that starts again: the same id joins and tells what it has, and the server is stopped."""
    after = None
    rejoined = False
    with DemoServer(command(java, jar, WORLD), server, output) as running:
        up = running.wait_until_up(limits.start)
        in_use = up and said(running, LIVE_IN_USE)
        if in_use:
            text = ask(running, f"startcheck join {player}", "join") or ""
            rejoined = text.endswith("companion=true")
            if rejoined:
                after = parse_look(ask(running, f"startcheck show {player}", "show") or "")
        running.stop(limits.stop)
    return up, in_use, rejoined, after


def observe(case, java, jar, server, logs, limits):
    player = uuid.uuid4()
    up, in_use, joined, staged, ended, plugin_stopped = first_server(
        case, player, server, java, jar, logs / f"{case.id}-first.log", limits)
    second_up, second_in_use, rejoined, after = second_server(
        player, server, java, jar, logs / f"{case.id}-second.log", limits)
    return Facts(first_up=up, first_in_use=in_use, joined=joined, staged=staged, ended=ended,
                 plugin_stopped=plugin_stopped, second_up=second_up, second_in_use=second_in_use,
                 rejoined=rejoined, after=after)


def observe_option(java, jar, server, logs, limits):
    folder = server / OTHER_WORLD
    shutil.rmtree(folder, ignore_errors=True)
    try:
        with DemoServer(command(java, jar, OTHER_WORLD), server, logs / f"{OPTION_CASE.id}.log") as running:
            up = running.wait_until_up(limits.start)
            said_ignored = said(running, IGNORED)
            shadow = said(running, SHADOW_IN_USE)
            live = said(running, LIVE_IN_USE)
            since = len(running.lines)
            running.send(f"startcheck join {uuid.uuid4()}")
            driver_answered = running.wait_for(answer_to("join"), since, SILENCE) is not None
            ended = running.stop(limits.stop)
    finally:
        shutil.rmtree(folder, ignore_errors=True)
    return OptionFacts(up=up, said_ignored=said_ignored, shadow_in_use=shadow, live_in_use=live,
                       driver_answered=driver_answered, ended_by_stop=ended)


def checked(case, work, server, logs, limits):
    """The results row for one case, whatever happens: a row that fails is heard, an exception here could hide one."""
    try:
        with start_check.files_kept(server):
            (server / start_check.SETTINGS).write_text(start_check.ORDINARY_SETTINGS, encoding="utf-8", newline="\n")
            return work()
    except Exception as error:
        return start_check.broken_row(case, error)


def run_cases(java, jar, results, logs, limits=Limits()):
    """All the rows, added to the results in one go when all are made."""
    server = jar.parent
    start_check.require_check_server(server)
    start_check.put_back_left_over(server)
    start_check.require_results(results)
    logs.mkdir(parents=True, exist_ok=True)
    rows = [checked(case, lambda case=case: row(case, observe(case, java, jar, server, logs, limits)), server, logs,
                    limits) for case in CASES]
    rows.append(checked(OPTION_CASE, lambda: option_row(observe_option(java, jar, server, logs, limits)), server, logs,
                        limits))
    start_check.add_rows(results, rows)
    for each in rows:
        name, result, _, detail = each.split("\t")
        print(f"{name}: {result}: {detail}")
    return rows


def main(args):
    try:
        if len(args) == 4:
            run_cases(args[0], Path(args[1]).resolve(), Path(args[2]).resolve(), Path(args[3]).resolve())
        else:
            sys.exit(USAGE)
    except start_check.NotACheckServer as why:
        sys.exit(f"stop and kill check: {why}")
    except start_check.NoResults as why:
        sys.exit(f"stop and kill check: not run, {why}")
    except start_check.NotPutBack as why:
        sys.exit(f"stop and kill check: the files an earlier start check changed could not be put back"
                 f" ({type(why.__cause__).__name__}). Stop the server that uses this folder and run again")


if __name__ == "__main__":
    main(sys.argv[1:])
