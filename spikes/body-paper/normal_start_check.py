"""Starts a real server with the plugin a server owner installs and no flag, and says whether that start
changed the server's difficulty or its operators, or ended it (docs/design/normal-start.md).

How to call it: USAGE below; the Gradle task normalStartCheck puts the owner's jar in the folder and calls it. It is no
part of a full run and adds no row to the checks' results: it says PASS or FAIL itself, by its exit status too.

Two starts in a world of their own. The first has the plugin switched off (a mode it does not know), and shows what the
server's difficulty and operators are without it. The second has no flag. The same answers, asked of the server's own
console and read from its own operator list, are what "changed nothing" means here. A difficulty that is peaceful
without the plugin proves nothing, and says so. What a join changes is not seen here, for nobody joins: a manual case.

It writes only in a check server's folder (check_server.py). The settings file it changes, to give the AI loop a port
of its own (never the test server's) and no "enabled" line, is kept and put back as the demo's start check does
(demo_start_check.py: files_kept). With no "enabled" line a normal start has the loop off (owner decision of 2026-12-29,
relayed): the check asks the port itself, and reads the log's line that says it is off.
"""

import re
import socket
import sys
from dataclasses import dataclass
from pathlib import Path

import demo_start_check as start_check

USAGE = """Starts a server twice, once with the plugin off and once with no flag, and compares what they show.

    python normal_start_check.py <java> <server jar> <folder for the servers' output>

The plugin must be in the server folder: the task normalStartCheck puts it there.
"""
# Begins with "demo", which copy-server.sh leaves behind.
WORLD = "demo-normal-start"
MODE_OFF = "-Dhallonia.spike.mode=off"
NOT_STARTED = "HALLONIA|not started"
# The known error beside it (core KnownError.START_MODE).
START_MODE_ERROR = "HALLONIA|error|start-mode|"
NORMAL_START = "HALLONIA|normal start"
# LoopLines.off and LoopLines.listening; the first begins the line that says how to switch the port on.
LOOP_IS_OFF = "HALLONIA|ai-loop|off|"
LOOP_IS_LISTENING = "HALLONIA|ai-loop|listening|"
HOW_TO_SWITCH_ON = '"enabled: true" under "ai-loop:"'
# A file of the loop's that would let an AI find its way in; none exists in the plugin (checked: nothing writes one).
ENTRY_FILE_WORDS = ("token", "address", "endpoint")
# The game's own answer to its command "difficulty" (its English text commands.difficulty.query, read in 26.1.2).
DIFFICULTY = re.compile(r"The difficulty is (\w+)")
PEACEFUL = "Peaceful"
# The checks' run would have begun its arenas by then; the server has to be up still.
STAYS_UP_SECONDS = 5
ANSWER_LIMIT = 15


@dataclass(frozen=True)
class Shown:
    """What one start showed."""
    up: bool
    stayed_up: bool
    ended_by_stop: bool
    not_started: bool
    normal_start: bool
    ready: bool
    failed: bool
    difficulty: str | None
    operators: int
    operators_changed: bool
    loop_off_said: bool = True
    loop_listening_said: bool = False
    port_answers: bool | None = False
    entry_files: tuple = ()
    start_mode_error: bool = False


def command(java, jar, *flags):
    return [java, "-Xmx2G", *flags, "-jar", jar.name, "--nogui", "--world", WORLD]


def problems(off, normal):
    """Everything that is not as it must be, one phrase each. Empty when the start changed nothing."""
    found = []
    for name, shown in (("with the plugin off", off), ("with no flag", normal)):
        if not shown.up:
            found.append(f"the server was not up in time {name}")
        elif not shown.stayed_up:
            found.append(f"the server ended by itself {name}")
        elif not shown.ended_by_stop:
            found.append(f"the server did not end by its stop command {name}")
        elif shown.difficulty is None:
            found.append(f"the server did not say its difficulty {name}")
        if shown.operators_changed:
            found.append(f"the operator list changed {name}")
    if not off.not_started:
        found.append("the plugin was not off in the first start, so there is nothing to compare with")
    elif not off.start_mode_error:
        found.append("the log has no line of the known error start-mode with the plugin off")
    if off.difficulty == PEACEFUL:
        found.append("the difficulty is peaceful without the plugin, so this proves nothing: give the check server"
                     " another one")
    if normal.failed or normal.not_started or not normal.normal_start or not normal.ready:
        found.append("the plugin did not start its normal start")
    found += loop_problems(normal)
    if None not in (off.difficulty, normal.difficulty) and off.difficulty != normal.difficulty:
        found.append(f"the difficulty was {off.difficulty} without the plugin and {normal.difficulty} with it")
    return found


def loop_problems(normal):
    """What a normal start with no "enabled" line must show of the AI loop: off, said so, and no way in."""
    found = []
    if normal.port_answers:
        found.append("something listens on the AI port in a normal start with no setting")
    if normal.loop_listening_said:
        found.append("the log says the AI loop is listening in a normal start with no setting")
    if not normal.loop_off_said:
        found.append("the log does not say the AI loop is off and how to switch it on")
    if normal.entry_files:
        found.append(f"the plugin wrote {', '.join(normal.entry_files)}, which an AI could find its way in by")
    return found


def port_answers(port):
    """True if a connection to the loopback port is accepted."""
    with socket.socket(socket.AF_INET, socket.SOCK_STREAM) as probe:
        probe.settimeout(2)
        return probe.connect_ex(("127.0.0.1", port)) == 0


def free_port():
    """A loopback port nobody holds now, found as the Gradle task finds one for the checks (never the test server's)."""
    with socket.socket(socket.AF_INET, socket.SOCK_STREAM) as probe:
        probe.bind(("127.0.0.1", 0))
        return probe.getsockname()[1]


def entry_files(server):
    """The files in the plugin's folder that are named as a way in for an AI."""
    folder = server / start_check.PLUGIN_FOLDER
    return tuple(sorted(path.name for path in folder.rglob("*")
                        if path.is_file() and any(word in path.name.lower() for word in ENTRY_FILE_WORDS)))


def ask_difficulty(running):
    since = len(running.lines)
    running.send("difficulty")
    line = running.wait_for(DIFFICULTY.search, since, ANSWER_LIMIT)
    return None if line is None else DIFFICULTY.search(line).group(1)


def observe(start, server, output, limits, stays_up, port):
    before = start_check.read_operators(server)
    difficulty = None
    stayed_up = False
    answers = None
    with start_check.DemoServer(start, server, output) as running:
        up = running.wait_until_up(limits.start)
        if up:
            stayed_up = not running.wait_until_gone(stays_up)
        if stayed_up:
            difficulty = ask_difficulty(running)
            answers = port_answers(port)
        ended_by_stop = running.stop(limits.stop)
    after = start_check.read_operators(server)

    def said(text):
        return any(text in line for line in running.lines)

    def said_how_to_switch_on():
        return any(LOOP_IS_OFF in line and HOW_TO_SWITCH_ON in line for line in running.lines)

    return Shown(up=up, stayed_up=stayed_up, ended_by_stop=ended_by_stop, not_started=said(NOT_STARTED),
                 start_mode_error=said(START_MODE_ERROR),
                 normal_start=said(NORMAL_START), ready=said(start_check.DEMO_IS_READY),
                 failed=said(start_check.ENABLING_FAILED), difficulty=difficulty, operators=len(after),
                 operators_changed=after != before, loop_off_said=said_how_to_switch_on(),
                 loop_listening_said=said(LOOP_IS_LISTENING), port_answers=answers,
                 entry_files=entry_files(server))


def compare(starts, server, logs, limits=start_check.Limits(), stays_up=STAYS_UP_SECONDS):
    """Both starts, the settings file put back whatever happens; the problems and what was seen."""
    start_check.require_check_server(server)
    logs.mkdir(parents=True, exist_ok=True)
    with start_check.files_kept(server):
        settings = server / start_check.SETTINGS
        settings.parent.mkdir(parents=True, exist_ok=True)
        port = free_port()
        settings.write_text(f"ai-loop:\n  port: {port}\n", encoding="utf-8", newline="\n")
        off, normal = (observe(start, server, logs / f"normal_start_{name}.log", limits, stays_up, port)
                       for name, start in zip(("off", "no_flag"), starts))
    return problems(off, normal), (f"difficulty {off.difficulty} without the plugin and {normal.difficulty} with it;"
                                   f" operators {off.operators} and {normal.operators}")


def main(args):
    if len(args) != 3:
        sys.exit(USAGE)
    java, jar, logs = args[0], Path(args[1]).resolve(), Path(args[2]).resolve()
    try:
        found, seen = compare((command(java, jar, MODE_OFF), command(java, jar)), jar.parent, logs)
    except start_check.NotACheckServer as why:
        sys.exit(f"normal start check: {why}")
    print(f"normal start check: {'FAIL: ' + '; '.join(found) if found else 'PASS'}. Seen: {seen}")
    sys.exit(1 if found else 0)


if __name__ == "__main__":
    main(sys.argv[1:])
