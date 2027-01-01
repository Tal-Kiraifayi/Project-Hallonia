"""Proves, by a recorded run, that a world set up on a Paper server and converted by paper_world_to_vanilla.py has the
same game rules, weather, day time, border and seed on the NeoForge server.

How to call it: USAGE below. One run: in a world of its own name, made by the Paper check server, it stamps values by
the console that are none of them the default, saves and stops; converts that world with the tool into this spike's
run folder; starts the NeoForge server on the copy by the run serverModOff (the mod's mode property absent, so the mod
does nothing); reads the values back by the console; stops; and judges. The stamp, the read-back and every expected
answer are the literals below, the texts the game printed on 26.3 in the runs made by hand before this script.

Answers are read from each server's own output, with colour codes stripped first (plain); the log files are not read.
Any line at WARN, ERROR or FATAL fails the run unless it begins with a text on that server's allowed list.

The harness itself writes only its output folder and, in check servers' folders (check_server.py), its own world: the
Paper server's folder, beside the jar it is given, and this spike's run folder, which copy-run.sh makes and marks. The
servers it starts write their own files in their folders (logs, caches, their lists), as any start does. Neither server
is started in checks mode: a command line that holds mode=checks is refused. It makes one world name per run and
refuses to start if that name is taken in either folder. After a passing run it removes those two worlds; after a
failing or interrupted one it leaves them for reading and prints their name. It reads and writes no settings file. It
ends only the processes it started, with their children, and before it reports, it asks whether either world's lock is
still held. Gradle's own daemon, which gradlew starts or reuses, is left running, as Gradle intends (Read).

NeoForge is started by gradlew under bash. On Windows that is Git for Windows' bash, found beside git on PATH;
Windows' own bash.exe (the launcher for WSL, in System32 or WindowsApps) is refused. Elsewhere, bash on PATH.

It prints one line per value, and the verdict: "proof: PASS" (exit 0) or "proof: FAIL" (exit 1).
"""
import os
import re
import shutil
import subprocess
import sys
import time
import uuid
from contextlib import suppress
from dataclasses import dataclass
from pathlib import Path

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE.parent / "body-paper"))
import check_server  # noqa: E402  (the path line above has to come first)
import paper_world_to_vanilla as tool  # noqa: E402
from demo_start_check import DemoServer, Limits  # noqa: E402

USAGE = ("usage: python prove_paper_world_conversion.py <java> <the Paper check server's jar>"
         " <folder for this run's output, which must not exist>\n"
         "NeoForge is started by gradlew under bash: on Windows, Git for Windows' bash, found beside git on PATH.")
RUN_FOLDER = HERE / "run"
LIMITS = Limits(start=600, stop=120)  # Gradle's first start of the day is the slow one.
REPLY_LIMIT = 15
# Paper's plugin starts companions when its mode is left unset, so it is given a value that is no mode of it.
PAPER_MODE_OFF = "-Dhallonia.spike.mode=off"
# The mod with no mode, the plugin with it off: they do nothing and say so. The mod's lines still start with SPIKE, the
# plugin's with HALLONIA (owner decision of 2026-12-29, relayed: the plugin's shown name; the mod is not touched).
NEOFORGE_NOT_STARTED = "SPIKE|not started"
PAPER_NOT_STARTED = "HALLONIA|not started"
CHAT = "System chat: "  # How each server prints a console command's answer.
MISSING_PACK = "Missing data pack paper"
COLOUR = re.compile(r"\x1b\[[0-9;?]*[ -/]*[@-~]")
# A line at a level: the NeoForge run's form, Paper's form (with a logger or plugin name in brackets), the log setup's.
AT_LEVEL = re.compile(r"^(?:\[\d\d:\d\d:\d\d\] \[[^\]]*/(?:WARN|ERROR|FATAL)\] \[[^\]]*\]: "
                      r"|\[\d\d:\d\d:\d\d (?:WARN|ERROR|FATAL)\]: (?:\[[\w.$-]+\] )?"
                      r"|\S+Z \S+ (?:WARN|ERROR|FATAL) )")

# Lines at WARN or above that do not fail a run, each from the starts made by hand on 26.3 before this script, and
# nothing else.
_SET_UP = "every start on this machine, not about the world"
NEOFORGE_ALLOWED = (
    (NEOFORGE_NOT_STARTED, "the mod with its mode property absent: it does nothing and says so at ERROR"),
    (MISSING_PACK, "Paper's own data pack entry, dropped on the first start of a converted copy; asked once below"),
    ("Ambiguity between arguments", f"the game's command tree, {_SET_UP}"),
    ("Failed to get system info for", f"the system report, {_SET_UP}"),
    ("Unable to locate English counter names", f"the performance counters, {_SET_UP}"),
    ("Invalid registry value type detected for PerfOS counters", f"the performance counters, {_SET_UP}"),
    ("DedicatedLanServerPinger: Invalid argument: sendto", f"the LAN pinger, {_SET_UP}"),
    ("Advanced terminal features are not available in this environment", f"the console is a pipe, {_SET_UP}"),
)
PAPER_ALLOWED = (
    (PAPER_NOT_STARTED, "the plugin with its mode property off: it does nothing and says so at ERROR"),
    ("Failed to get system info for", f"the system report, {_SET_UP}"),
    ("Unable to locate English counter names", f"the performance counters, {_SET_UP}"),
    ("Invalid registry value type detected for PerfOS counters", f"the performance counters, {_SET_UP}"),
    ("Advanced terminal features are not available in this environment", f"the console is a pipe, {_SET_UP}"),
    ("No key layers in MapLike[{}]", "DedicatedServerProperties, the dedicated server's settings reader: the flat"
     " world's generator settings fail to parse, logged at ERROR, and the default flat layers are used (Read in the"
     " 26.3 source)"),
)

SEED = object()  # The answer is "Seed: [<n>]"; on NeoForge n must be Paper's.
NOTED = object()  # Recorded, not judged.


@dataclass(frozen=True)
class Step:
    name: str
    command: str
    expected: object
    skip: tuple = ()  # Answers passed over on the way to the one judged.
    pause_before: float = 0


WEATHER = 'execute if predicate {type:"minecraft:weather_check",thundering:%s}'
AT_X = 'execute if predicate {type:"minecraft:location_check",predicate:{position:{x:%d,y:70,z:-200}}}'
PAPER_STEPS = (
    Step("keep_inventory stamped", "gamerule keep_inventory true", "Game rule keep_inventory is now set to true"),
    Step("players_sleeping_percentage stamped", "gamerule players_sleeping_percentage 37",
         "Game rule players_sleeping_percentage is now set to 37"),
    Step("thunder stamped", "weather thunder 1000000", "Set the weather to rain and thunder"),
    Step("clock paused", "time pause", "Paused clock minecraft:overworld"),
    Step("clock set", "time set 13000", "Set minecraft:overworld to 13000 tick(s)"),
    Step("border stamped", "worldborder set 4321", "Set the world border to 4321.0 block(s) wide"),
    Step("spawn stamped", "setworldspawn 100 70 -200",
         "Set the world spawn point to 100, 70, -200 [0.0, 0.0] in minecraft:overworld"),
    Step("seed on Paper", "seed", SEED),
    Step("saved", "save-all flush", "Saved the game", skip=("Saving the game (this may take a moment!)",)),
)
PAPER_SEED = next(index for index, step in enumerate(PAPER_STEPS) if step.expected is SEED)
CLOCK = "Clock minecraft:overworld is at 13000 tick(s)"
NEOFORGE_STEPS = (
    Step("keep_inventory", "gamerule keep_inventory", "Game rule keep_inventory is currently set to true"),
    Step("players_sleeping_percentage", "gamerule players_sleeping_percentage",
         "Game rule players_sleeping_percentage is currently set to 37"),
    Step("thundering", WEATHER % "true", "Test passed"),
    Step("not without thunder", WEATHER % "false", "Test failed"),
    Step("clock", "time query time", CLOCK),
    Step("clock five seconds later", "time query time", CLOCK, pause_before=5),
    Step("border", "worldborder get", "The world border is currently 4321 block(s) wide"),
    Step("seed on NeoForge, equal to Paper's", "seed", SEED),
    Step("spawn at x 100 (recorded: Test passed; not part of the claim)", AT_X % 100, NOTED),
    Step("spawn at x 101 (recorded: Test failed; not part of the claim)", AT_X % 101, NOTED),
    Step("difficulty (the server's own setting; noted)", "difficulty", NOTED),
    Step("clock still paused", "time pause", "Clock minecraft:overworld is already paused"),
)


class Refused(Exception):
    """Nothing was started or written. The message is one line."""


def plain(line):
    """The line with its colour codes and line end removed: every match is made on this."""
    return COLOUR.sub("", line).rstrip("\r\n")


def flagged(lines, allowed):
    """The lines at WARN, ERROR or FATAL whose text does not begin with an allowed one. A line with no level prefix is
    not judged: the JVM's "WARNING:" lines, the lines of an exception's trace, Gradle's "FAILURE:" and the like."""
    found = []
    for line in map(plain, lines):
        level = AT_LEVEL.match(line)
        if level and not line[level.end():].startswith(tuple(text for text, _ in allowed)):
            found.append(line)
    return found


def refuse_checks_mode(command):
    if any("mode=checks" in part for part in command):
        raise Refused("refused: a command line that starts a server in checks mode")


def paper_command(java, jar, world):
    return [java, "-Xmx2G", PAPER_MODE_OFF, "-jar", jar.name, "--nogui", "--world", world]


# Windows' own bash.exe starts WSL, where this checkout's gradlew and Java are not the ones meant.
WSL_LAUNCHER_FOLDERS = ("system32", "syswow64", "windowsapps")


def find_bash(which=shutil.which, windows=os.name == "nt"):
    """The bash gradlew runs under: on Windows Git for Windows' bash, beside git on PATH; else bash on PATH."""
    found = which("bash")
    if windows:
        git = which("git")
        beside_git = [folder / sub / "bash.exe" for folder in (Path(git).resolve().parents[:3] if git else ())
                      for sub in ("bin", "usr/bin")]
        found = next((str(each) for each in beside_git if each.is_file()), found)
        if found and Path(found).parent.name.lower() in WSL_LAUNCHER_FOLDERS:
            raise Refused("refused: the bash found is Windows' own launcher for WSL; install Git for Windows, whose"
                          " bash runs gradlew, and put git on PATH")
    if not found:
        raise Refused("refused: no bash found to run gradlew (on Windows: Git for Windows, with git on PATH)")
    return found


def neoforge_command(world):
    return [find_bash(), "gradlew", "runServerModOff", "-x", "downloadAssets", f"-PmodOffWorld={world}"]


def descendants(pid):
    """POSIX: the processes started by pid, and theirs, as pgrep sees them now."""
    found = []
    for child in subprocess.run(["pgrep", "-P", str(pid)], capture_output=True, text=True).stdout.split():
        found += [int(child)] + descendants(int(child))
    return found


class OwnServer(DemoServer):
    """The start check's server, ended with its children: gradlew's bash starts Java. The start check asks _end at exit
    while the process is running; once it is gone, its children can no longer be found by its id."""

    def exit_status(self):
        """The process's exit status once it has ended; None while it runs."""
        return self._process.poll()

    def _end(self, limit):
        if self._process.poll() is None:
            if os.name == "nt":
                subprocess.run(["taskkill", "/PID", str(self._process.pid), "/T", "/F"], capture_output=True)
            else:
                for pid in descendants(self._process.pid):
                    with suppress(OSError):
                        os.kill(pid, 9)
                self._process.kill()
        self._process.wait(limit)


def answer(server, step):
    """Types the step's command and returns the answer judged, without its prefix; None if none came in time."""
    time.sleep(step.pause_before)
    mark = len(server.lines)
    try:
        server.send(step.command)
    except OSError:  # The server is gone: this value, and each after it, reads None and fails by name.
        return None
    line = server.wait_for(lambda each: CHAT in plain(each) and plain(each).split(CHAT, 1)[1] not in step.skip,
                           mark, REPLY_LIMIT)
    return None if line is None else plain(line).split(CHAT, 1)[1]


def drive(command, cwd, output, steps, not_started):
    """Starts one server, asks each step once it is up and has said it does nothing, and stops it."""
    refuse_checks_mode(command)
    with OwnServer(command, cwd, output) as server:
        up = server.wait_until_up(LIMITS.start)
        idle = any(not_started in plain(line) for line in server.lines)
        answers = [answer(server, step) for step in steps] if up and idle else [None] * len(steps)
        stopped = server.stop(LIMITS.stop)
        status = server.exit_status()
    return {"up": up, "idle": idle, "answers": answers, "stopped": stopped, "status": status,
            "lines": list(server.lines)}


def seed_of(text):
    found = re.fullmatch(r"Seed: \[(-?\d+)\]", text or "")
    return found and found.group(1)


def judge(paper, converted, neoforge, locks_free=True):
    """Every judged and recorded value of a run: (verdict, what, expected, seen). Verdict is PASS, FAIL or noted."""
    rows = []

    def add(ok, what, expected, seen):
        rows.append(("noted" if ok is None else "PASS" if ok else "FAIL", what, expected, seen))

    for side, run, steps, allowed, not_started in (
            ("Paper", paper, PAPER_STEPS, PAPER_ALLOWED, PAPER_NOT_STARTED),
            ("NeoForge", neoforge, NEOFORGE_STEPS, NEOFORGE_ALLOWED, NEOFORGE_NOT_STARTED)):
        add(run["up"], f"{side} up", "Done", "yes" if run["up"] else "no")
        add(run["idle"], f"{side} did nothing of its own", not_started, "said" if run["idle"] else "not said")
        if side == "NeoForge":
            add(converted["unchanged"], "the tool: source unchanged", "source unchanged", converted["said"])
        paper_seed = seed_of(paper["answers"][PAPER_SEED])
        for step, seen in zip(steps, run["answers"]):
            if step.expected is NOTED:
                add(None, step.name, "-", seen)
            elif step.expected is SEED:
                ok = seed_of(seen) is not None and (side == "Paper" or seed_of(seen) == paper_seed)
                add(ok, step.name, "Seed: [<n>]" if side == "Paper" else f"Seed: [{paper_seed}]", seen)
            else:
                add(seen == step.expected, step.name, step.expected, seen)
        if side == "NeoForge":
            count = sum(plain(line).endswith(MISSING_PACK) for line in run["lines"])
            add(count == 1, f'"{MISSING_PACK}" once', "1", str(count))
        others = flagged(run["lines"], allowed)
        add(not others, f"{side} lines at WARN or above not on its list", "none", " | ".join(others) or "none")
        add(run["stopped"], f"{side} ended by its stop command", "yes", "yes" if run["stopped"] else "no")
        add(run["status"] == 0, f"{side} exit status after its stop", "0",
            "none" if run["status"] is None else str(run["status"]))
    add(locks_free, "both worlds' locks free after the stops", "yes", "yes" if locks_free else "no")
    return rows


def convert(source, target, entries=tool.MOVED):
    """The tool, called as a function, so a red run can leave one entry off (the tool's seam; the CLI has none)."""
    try:
        lines = tool.convert(source, target, entries)
    except (tool.Refused, tool.SourceChanged, OSError) as stop:
        return {"unchanged": False, "said": str(stop).splitlines()[0], "lines": [str(stop)]}
    said = next((line for line in lines if line.startswith("source unchanged: ")), "not said")
    return {"unchanged": said != "not said", "said": said, "lines": lines}


def prove(java, jar, output, run_folder=RUN_FOLDER, paper_start=paper_command, neoforge_start=neoforge_command):
    """One run. Returns (passed, lines to print). Refused raises before anything is started or written. The two
    starts are arguments for the tests' stand-in servers; the command line offers neither."""
    paper_folder = jar.parent
    for folder in (paper_folder, run_folder):
        why = check_server.refusal(folder)
        if why:
            raise Refused(why)
    if not jar.is_file():
        raise Refused(f"refused: {jar} is not a file")
    if output.exists():
        raise Refused(f"refused: {output} exists; each run keeps its output in a folder of its own")
    world = f"convert-proof-{uuid.uuid4().hex[:12]}"
    source, target = paper_folder / world, run_folder / world
    if os.path.lexists(source) or os.path.lexists(target):
        raise Refused(f"refused: a world named {world} is already there")
    refuse_checks_mode(paper_start(java, jar, world))
    refuse_checks_mode(neoforge_start(world))
    output.mkdir(parents=True)
    try:
        lines = run_once(java, jar, world, source, target, output, paper_start, neoforge_start)
        passed = not any(line.startswith("FAIL") for line in lines)
    except BaseException as error:  # A break or an interrupt fails the run; the worlds are left for reading.
        lines, passed = [f"FAIL  the harness itself broke: {type(error).__name__}"], False
    interrupted = None
    if passed:
        try:
            for world_folder in (source, target):
                shutil.rmtree(world_folder)
            lines.append(f"the world {world} removed from both folders")
        except BaseException as error:  # An interrupt too: the result is written first, then the interrupt goes on.
            lines.append(f"the world {world} could not be removed from both folders ({type(error).__name__})")
            lines.append(left_for_reading(world, source, target, partly=True))
            if not isinstance(error, Exception):
                interrupted, passed = error, False
    else:
        lines.append(left_for_reading(world, source, target))
    lines.append(f"proof: {'PASS' if passed else 'FAIL'}")
    (output / "result.txt").write_text("\n".join(lines) + "\n", encoding="utf-8")
    if interrupted is not None:
        raise interrupted
    return passed, lines


def left_for_reading(world, source, target, partly=False):
    """Where the run's world is still found, by looking in each folder; partly: after a removal that stopped."""
    note = " (possibly partly removed)" if partly else ""
    where = [f"in {name}{note}" for name, folder in (("the Paper check server", source),
                                                      ("the NeoForge run folder", target)) if os.path.lexists(folder)]
    if not where:
        return f"the world {world} is in neither folder"
    return f"left for reading: the world {world}, {' and '.join(where)}"


def run_once(java, jar, world, source, target, output, paper_start, neoforge_start):
    """Stamp, convert, read back, judge: the lines of the judgement."""
    paper = drive(paper_start(java, jar, world), jar.parent, output / "paper-console.txt", PAPER_STEPS,
                  PAPER_NOT_STARTED)
    converted = convert(source, target) if paper["stopped"] else {"unchanged": False, "said": "not run", "lines": []}
    (output / "tool-output.txt").write_text("\n".join(converted["lines"]) + "\n", encoding="utf-8")
    neoforge = {"up": False, "idle": False, "answers": [None] * len(NEOFORGE_STEPS), "stopped": False, "status": None,
                "lines": []}
    if converted["unchanged"]:
        neoforge = drive(neoforge_start(world), HERE, output / "neoforge-console.txt", NEOFORGE_STEPS,
                         NEOFORGE_NOT_STARTED)
    locks_free = not any(tool.lock_is_held(world_folder) for world_folder in (source, target))
    return [f"{verdict}  {what}: expected {expected}; seen {seen}"
            for verdict, what, expected, seen in judge(paper, converted, neoforge, locks_free)]


def main(args):
    for stream in (sys.stdout, sys.stderr):  # A character the console cannot show is replaced, never an error.
        if hasattr(stream, "reconfigure"):
            stream.reconfigure(errors="replace")
    if len(args) != 3:
        print(USAGE, file=sys.stderr)
        return 2
    # A java given as a path is made absolute: Paper is started from its own folder.
    java = str(Path(args[0]).resolve()) if os.sep in args[0] or "/" in args[0] else args[0]
    try:
        passed, lines = prove(java, Path(args[1]).resolve(), Path(args[2]).resolve())
    except Refused as why:
        print(why, file=sys.stderr)
        return 2
    print("\n".join(lines))
    return 0 if passed else 1


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
