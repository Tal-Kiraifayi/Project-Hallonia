"""Starts a real server in demo mode, twice, and says whether an operator right left from a stop is taken back first.

How to call it: USAGE below. The Gradle task demoStartCheck calls it in every full run, between the checks' server and
the judge (../check_results.py).

A check inside the server cannot call the demo's start: that registers its listeners and makes every world peaceful
under the other checks. So this starts the demo as a person would, in a world of its own beside the checks' world.
Before each start it leaves what a hard stop leaves, created directly: one player id, made up for that start, in the
demo's record of rights given and on the server's operator list. Then it reads both again while the server is still up,
because the plugin's own stop takes rights back too. CASES below are the two starts and what each must show.

Neither start is given the start option of stop_kill_check.py, as a player's server has none. The ordinary one gets far
enough to show what that means: it must say that the live record is in use, and the start check's driver
(StartCheckDriver) must not answer. stop_kill_check.py always gives the option, so it can't show either.

Each start adds one row to the checks' results file, in the runner's own form, and the judge counts it. Nothing is
decided here: a start that fails adds a FAIL row, and a script that breaks adds none, so the total is short and the
judge says FAILED. A results file that is missing, or is not one, is left as it is for the judge to refuse.

The three files it changes (KEPT) are copied to a backup in the server folder first, and put back whatever happens. A
run killed half way leaves the backup, and whoever comes first puts it back and says so: the Gradle task
putBackAfterStartCheck, which runs before the checks' server starts, or the next start check.

It writes only in a check server's folder (check_server.py): a folder that is not marked as one, or that holds a played
world's copy, is refused before anything is written, with one line that says why. The put-back form is let into an
unmarked folder when its own backup is there, because it then only undoes what an earlier start check changed.

It prints yes or no, and counts: never what a file holds, an id or a name, and no path but the folder's path when it
refuses that folder.
"""

import json
import shutil
import subprocess
import sys
import threading
import time
import uuid
from contextlib import contextmanager, suppress
from dataclasses import dataclass
from pathlib import Path

import check_server

USAGE = """Starts a server in demo mode, twice, and adds a row for each start to a headless run's results.

    python demo_start_check.py <java> <server jar> <spike-results.tsv> <folder for the servers' output>
    python demo_start_check.py --put-back <server folder>

The first form needs the plugin in the server folder and a results file the checks' server wrote. The second only puts
back the files a start check that was killed half way left changed, and does nothing when there are none.
"""
PUT_BACK_OPTION = "--put-back"
# The checks' own server waits 300 seconds, not 30, for a player that never answers a keep-alive (build.gradle.kts).
KEEPALIVE = "-Dpaper.playerconnection.keepalive=300"

# The judge's header (../check_results.py, HEADER_STARTS). test_demo_start_check.py holds the two together.
HEADER_STARTS = "id\tresult"

# Both names begin with "demo", which copy-server.sh leaves behind.
WORLD = "demo-start-check"
BACKUP = "demo-start-check-backup"

PLUGIN_NAME = "Hallonia"
PLUGIN_FOLDER = f"plugins/{PLUGIN_NAME}"
SETTINGS = f"{PLUGIN_FOLDER}/config.yml"
RECORD = f"{PLUGIN_FOLDER}/operator-rights-given.txt"  # DemoMode.RIGHTS_RECORD
OPERATORS = "ops.json"
KEPT = (SETTINGS, RECORD, OPERATORS)
# The folder of the earlier test builds (EarlierDataFolder.NAME): a right recorded there is taken back too.
EARLIER_FOLDER = "plugins/HalloniaBodySpike"
EARLIER_RECORD = f"{EARLIER_FOLDER}/operator-rights-given.txt"

# What the server and the plugin write to the log. The first is the game's own, when it is ready for players.
SERVER_IS_UP = "Done ("
ENABLING_FAILED = f"Error occurred while enabling {PLUGIN_NAME}"
OVERFLOWED = "StackOverflowError"
DEMO_IS_READY = "HALLONIA|demo|ready"
# The rule's own line (VisitOperatorRights), for the one right left. At a stop it ends "as the plugin stops" instead.
TAKEN_BACK_AT_START = "HALLONIA|demo|operators|1 operator right given for a visit taken back at start"
LIVE_IN_USE = "HALLONIA|demo|records|in use: LIVE"
# How every answer of the start check's driver begins (StartCheckDriver: LINE), and how long to listen, in seconds, for
# one that must not come.
DRIVER_ANSWERS = "HALLONIA|startcheck|"
SILENCE = 3

# The loop is off in both, so neither start opens the AI loop's port.
ORDINARY_SETTINGS = "ai-loop:\n  enabled: false\n"
# An anchor inside its own value. Bukkit's YamlConfiguration follows it without end, so getConfig() throws.
SELF_REFERRING_SETTINGS = ORDINARY_SETTINGS + "refers-to-itself: &itself\n  again: *itself\n"


@dataclass(frozen=True)
class Case:
    """One start: the settings file it is given, and whether that file breaks the plugin's start."""
    id: str
    claim: str
    settings: str
    breaks_the_start: bool


CASES = (
    Case("demo_start_takes_rights_back_before_its_settings_are_read",
         "An operator right left from a stop is taken back by the plugin's start in demo mode even when the rest of"
         " that start fails: with a settings file that refers to itself, the right is off the record and the operator"
         " list",
         SELF_REFERRING_SETTINGS, True),
    Case("demo_start_takes_back_rights_left_from_a_stop",
         "An operator right left from a stop is taken back by the plugin's ordinary start in demo mode: the right is"
         " off the record and the operator list, and the demo is ready; started without the start check's option, it"
         " is on the live record and the start check's driver is not there",
         ORDINARY_SETTINGS, False),
)


@dataclass(frozen=True)
class Limits:
    """How long to wait, in seconds. The project's own numbers: a start takes about 10 and a stop about 5."""
    start: float = 180
    stop: float = 60


@dataclass(frozen=True)
class Facts:
    """What one start showed. The last four are None when the server was never up, because nothing was read then."""
    up: bool
    failed_on_settings: bool
    failed: bool
    ready: bool
    said_taken_back: bool
    ended_by_stop: bool
    live_in_use: bool
    in_record: bool | None = None
    on_list: bool | None = None
    operators: int | None = None
    driver_answered: bool | None = None


class NotPutBack(Exception):
    """A file this check changed could not be put back. Its backup is still there, and the next run tries again."""


class NoResults(Exception):
    """There is no results file a row can be added to."""


class NotACheckServer(Exception):
    """The folder is not a check server's, so nothing is written in it. The message is check_server.py's line."""


# ---- the folder ----

def require_check_server(server):
    """Raises unless a start may write in the folder."""
    why = check_server.refusal(server)
    if why:
        raise NotACheckServer(why)


def require_folder_to_put_back_in(server):
    """Raises unless putting back may write in the folder: a check server's, or an unmarked one that holds this
    script's own backup, and then it says so. A played copy is refused either way."""
    why = check_server.refusal(server, undoing=backup_folder(server).exists())
    if why:
        raise NotACheckServer(why)
    if not check_server.is_marked(server):
        print(f"start check: {server} is not marked as a check server; its start check backup is there, so only what"
              " an earlier start check changed is put back")


# ---- judging ----

def problems(case, facts):
    """Everything about a start that is not as it must be, one phrase each. Empty when the start is a pass."""
    found = []
    if not facts.up:
        found.append("the server was not up in time, so nothing was read")
    if facts.in_record:
        found.append("the right left is still in the record")
    if facts.on_list:
        found.append("the right left is still on the operator list")
    if not facts.said_taken_back:
        found.append("the plugin did not say that its start took the one right back")
    if case.breaks_the_start and (not facts.failed_on_settings or facts.ready):
        found.append("the settings file did not break the plugin's start, so this start proves nothing")
    if not case.breaks_the_start and facts.failed:
        found.append("the plugin's start failed")
    if not case.breaks_the_start and not facts.ready:
        found.append("the demo was not ready")
    if not case.breaks_the_start and not facts.live_in_use:
        found.append("the demo did not say that it uses the live record")
    if facts.driver_answered:
        found.append("the start check's driver answered: it is there without its option")
    if not facts.ended_by_stop:
        found.append("the server did not end by its stop command")
    return found


def yes_or_no(fact):
    return "not read" if fact is None else "yes" if fact else "no"


def row(case, facts):
    """The results row for one start."""
    found = problems(case, facts)
    ending = "by its stop command" if facts.ended_by_stop else "not by its stop command"
    seen = (f"server up: {yes_or_no(facts.up)}; the plugin's start failed: {yes_or_no(facts.failed)}, on its settings"
            f" file: {yes_or_no(facts.failed_on_settings)}; the demo ready: {yes_or_no(facts.ready)}; the start said it took"
            f" the right back: {yes_or_no(facts.said_taken_back)}; the right left,"
            f" in the record: {yes_or_no(facts.in_record)}, on the operator list: {yes_or_no(facts.on_list)} (operators on"
            f" it: {'not read' if facts.operators is None else facts.operators}); the live record in use:"
            f" {yes_or_no(facts.live_in_use)}; the start check's driver answered (within {SILENCE} seconds, or while"
            f" the server stopped): {yes_or_no(facts.driver_answered)};"
            f" the server started here is gone,"
            f" {ending}; the files changed are put back")
    detail = "; ".join(found) + ". Seen: " + seen if found else seen
    return results_row(case, not found, detail)


def broken_row(case, error):
    """The row for a start this script could not carry out or clean up after. The kind only: a message can hold a
    path."""
    return results_row(case, False, f"the start check itself broke ({type(error).__name__})")


def results_row(case, passed, detail):
    return "\t".join((case.id, "PASS" if passed else "FAIL", case.claim, detail))


# ---- the results file ----

def require_results(path):
    """Raises unless the checks' server wrote a results file. Asked before a server is started for nothing."""
    if not path.is_file():
        raise NoResults("the checks' server wrote no results")
    if not path.read_text(encoding="utf-8", errors="replace").startswith(HEADER_STARTS):
        raise NoResults("the results file does not start with its header line")


def add_rows(path, rows):
    """Adds the rows in one write, with the line end the file has, and never makes the file."""
    require_results(path)
    written = path.read_bytes()
    line_end = "\r\n" if b"\r\n" in written else "\n"
    text = "".join(f"{each}{line_end}" for each in rows)
    if not written.endswith(b"\n"):
        text = line_end + text
    with path.open("ab") as results:
        results.write(text.encode("utf-8"))


# ---- the files changed, kept and put back ----

def backup_folder(server):
    return server / BACKUP


def unfinished_backup(server):
    """The name a backup has while it is made or thrown away. One found under it is never read: see keep and discard."""
    return server / (BACKUP + ".partial")


def keep(server):
    """Copies the files to the backup. It gets its name in one step, when it is whole: a file that is not in it was
    not there. Nothing is changed before that."""
    unfinished = unfinished_backup(server)
    shutil.rmtree(unfinished, ignore_errors=True)
    unfinished.mkdir()
    for name in KEPT:
        if (server / name).exists():
            shutil.copyfile(server / name, unfinished / Path(name).name)
    unfinished.rename(backup_folder(server))


def put_back(server):
    """Every file as the backup has it, and gone if it was not there. The backup goes last, and loses its name in one
    step, so that half of one is never taken for a whole one."""
    backup = backup_folder(server)
    try:
        for name in KEPT:
            kept = backup / Path(name).name
            if kept.exists():
                shutil.copyfile(kept, server / name)
            else:
                (server / name).unlink(missing_ok=True)
        shutil.rmtree(unfinished_backup(server), ignore_errors=True)
        backup.rename(unfinished_backup(server))
    except OSError as error:
        raise NotPutBack() from error
    shutil.rmtree(unfinished_backup(server), ignore_errors=True)


def put_back_left_over(server):
    """Puts back what a start check that was killed left changed, and says so. Nothing to do when there is no backup."""
    if not backup_folder(server).exists():
        return
    put_back(server)
    print("start check: an earlier one was stopped half way and had left its own settings file, which the plugin may"
          " not be able to start with, and its own entries in the operator list and the record of rights; the files as they"
          " were before it are put back now")


@contextmanager
def files_kept(server):
    """The files as they were found, after whatever happens inside."""
    put_back_left_over(server)
    keep(server)
    try:
        yield
    finally:
        put_back(server)


# ---- what a stop left, and what the start left of it ----

def leave_a_right(server, player):
    """As after a hard stop in a visit: the id in the demo's record, and on the list beside the operators there."""
    (server / RECORD).write_text(f"{player}\n", encoding="utf-8", newline="\n")
    listed = read_operators(server)
    listed.append({"uuid": str(player), "name": "start-check", "level": 4, "bypassesPlayerLimit": False})
    (server / OPERATORS).write_text(json.dumps(listed), encoding="utf-8")


def leave_a_right_in_the_earlier_folder(server, player):
    """As after a hard stop of an earlier test build: its own record and the list. False, and nothing planted, if the
    earlier folder is there already: what is there is not this check's to change."""
    if (server / EARLIER_FOLDER).exists():
        print(f"start check: {EARLIER_FOLDER} was there already; no right was staged in it, so the earlier folder's"
              " rights are not tried in this start")
        return False
    (server / EARLIER_RECORD).parent.mkdir(parents=True)
    (server / EARLIER_RECORD).write_text(f"{player}\n", encoding="utf-8", newline="\n")
    listed = read_operators(server)
    listed.append({"uuid": str(player), "name": "start-check-earlier", "level": 4, "bypassesPlayerLimit": False})
    (server / OPERATORS).write_text(json.dumps(listed), encoding="utf-8")
    return True


def read_operators(server):
    path = server / OPERATORS
    return json.loads(path.read_text(encoding="utf-8")) if path.exists() else []


def is_in_record(server, player):
    path = server / RECORD
    return path.exists() and str(player) in path.read_text(encoding="utf-8")


def is_in_earlier_record(server, player):
    path = server / EARLIER_RECORD
    return path.exists() and str(player) in path.read_text(encoding="utf-8")


def take_away_the_planted_right(server, player):
    """Removes only what leave_a_right_in_the_earlier_folder made, and only while it is still that: the record, if it
    holds this id or nothing (the plugin empties it when it takes the right back), then the folder if it is empty
    (rmdir, which refuses a folder with anything else in it)."""
    record = server / EARLIER_RECORD
    try:
        if record.read_text(encoding="utf-8").split() in ([], [str(player)]):
            record.unlink()
        (server / EARLIER_FOLDER).rmdir()
    except OSError:
        pass  # Not what was made, or something else is in the folder: left as it is.


# ---- the server ----

def demo_command(java, jar):
    """The server in demo mode. Its world is named here and nowhere else, as the checks' own is."""
    return [java, "-Xmx2G", "-Dhallonia.spike.mode=demo", KEEPALIVE, "-jar", jar.name, "--nogui", "--world", WORLD]


class DemoServer:
    """The one server process this check started: its output, kept in a file and read for the line that says it is up,
    and its end. Used in a with statement, after which that process is gone."""

    def __init__(self, command, folder, output):
        self.lines = []
        self._up = False
        self._news = threading.Event()  # It is up, or its output has ended.
        self._output = output
        self._process = subprocess.Popen(command, cwd=folder, stdin=subprocess.PIPE, stdout=subprocess.PIPE,
                                         stderr=subprocess.STDOUT)
        self._reader = threading.Thread(target=self._read, daemon=True)
        self._reader.start()

    def _read(self):
        try:
            with self._process.stdout, self._output.open("wb") as kept:
                for raw in self._process.stdout:
                    kept.write(raw)
                    line = raw.decode("utf-8", errors="replace")
                    self.lines.append(line)
                    if SERVER_IS_UP in line:
                        self._up = True
                        self._news.set()
        finally:
            self._news.set()

    def wait_until_up(self, limit):
        """True once the server's own line says it is up; False if it ended first or the limit passed."""
        self._news.wait(limit)
        return self._up

    def send(self, line):
        """Types one line into the server's console."""
        self._process.stdin.write(line.encode("utf-8") + b"\n")
        self._process.stdin.flush()

    def wait_for(self, found, since, limit):
        """The first line from index since on for which found(line) is true; None if the output ended or the limit
        passed first. Used by the conversion's proof (../body-neoforge/prove_paper_world_conversion.py)."""
        deadline = time.monotonic() + limit
        while True:
            ended = not self._reader.is_alive()  # Asked first, so the lines read below are all there were.
            for line in self.lines[since:]:
                if found(line):
                    return line
            if ended or time.monotonic() >= deadline:
                return None
            time.sleep(0.05)

    def stop(self, limit):
        """True if the server was running and ended in time by its own stop command. If not, its process is ended."""
        if self.gone():
            return False
        try:
            self._process.stdin.write(b"stop\n")
            self._process.stdin.flush()
            self._process.wait(limit)
            return True
        except (OSError, subprocess.TimeoutExpired):
            self._end(limit)
            return False

    def kill(self, limit):
        """True if the server was running and its process, the handle this object opened, was killed at once: what a
        crash or a power cut leaves, with no stop and no save. It is never found by name."""
        if self.gone():
            return False
        self._end(limit)
        return True

    def wait_until_gone(self, limit):
        """True if the process ended by itself within the limit. If not, it is left running."""
        try:
            self._process.wait(limit)
            return True
        except subprocess.TimeoutExpired:
            return False

    def gone(self):
        return self._process.poll() is not None

    def _end(self, limit):
        self._process.kill()
        self._process.wait(limit)

    def __enter__(self):
        return self

    def __exit__(self, *_):
        if not self.gone():
            self._end(Limits().stop)
        self._reader.join(Limits().stop)
        with suppress(OSError):  # What was still on its way to a process that is gone.
            self._process.stdin.close()


def driver_answers(running):
    """Types a line for the start check's driver into the console of a server that is up. The place in the server's
    lines where it was typed, and whether an answer came within the silence."""
    since = len(running.lines)
    running.send(f"startcheck join {uuid.uuid4()}")
    return since, running.wait_for(lambda line: DRIVER_ANSWERS in line, since, SILENCE) is not None


def observe(case, command, server, output, limits):
    """Leaves a right, starts the server, reads what is left of the right while it is up, asks for the driver, and
    stops the server."""
    player = uuid.uuid4()
    (server / SETTINGS).write_text(case.settings, encoding="utf-8", newline="\n")
    leave_a_right(server, player)
    earlier_player = uuid.uuid4()
    planted = False
    try:
        planted = leave_a_right_in_the_earlier_folder(server, earlier_player)
        return observe_start(case, command, server, output, limits, (player, earlier_player, planted))
    finally:
        if planted:
            take_away_the_planted_right(server, earlier_player)


def observe_start(case, command, server, output, limits, rights):
    """The start itself, with the right left in the demo's folder and, if planted, the one in the earlier folder."""
    player, earlier_player, planted = rights
    in_record = on_list = operators = driver_answered = asked_at = None
    with DemoServer(command, server, output) as running:
        up = running.wait_until_up(limits.start)
        if up:
            listed = read_operators(server)
            operators = len(listed)
            on_list = any(entry.get("uuid") in (str(player), str(earlier_player)) for entry in listed)
            in_record = is_in_record(server, player) or (planted and is_in_earlier_record(server, earlier_player))
            asked_at, driver_answered = driver_answers(running)
        ended_by_stop = running.stop(limits.stop)
    if asked_at is not None and not driver_answered:
        # A driver that answers late, while the server stops, is there all the same: its lines are read too.
        driver_answered = any(DRIVER_ANSWERS in line for line in running.lines[asked_at:])
    failed = any(ENABLING_FAILED in line for line in running.lines)
    said_taken_back = any(TAKEN_BACK_AT_START in line for line in running.lines)
    return Facts(up=up, failed=failed, failed_on_settings=failed and any(OVERFLOWED in line for line in running.lines),
                 ready=any(DEMO_IS_READY in line for line in running.lines), said_taken_back=said_taken_back,
                 ended_by_stop=ended_by_stop, live_in_use=any(LIVE_IN_USE in line for line in running.lines),
                 in_record=in_record, on_list=on_list, operators=operators, driver_answered=driver_answered)


def check(case, command, server, output, limits=Limits()):
    """The results row for one start, whatever happens: a row that fails is heard, an exception here could hide one."""
    try:
        with files_kept(server):
            facts = observe(case, command, server, output, limits)
    except Exception as error:
        return broken_row(case, error)
    return row(case, facts)


def start_twice(java, jar, results, logs):
    """Both starts and their rows, added to the results in one go when both are over."""
    require_check_server(jar.parent)
    put_back_left_over(jar.parent)
    require_results(results)
    logs.mkdir(parents=True, exist_ok=True)
    rows = [check(case, demo_command(java, jar), jar.parent, logs / f"{case.id}.log") for case in CASES]
    add_rows(results, rows)
    for each in rows:
        name, result, _, detail = each.split("\t")
        print(f"{name}: {result}: {detail}")


def main(args):
    try:
        if len(args) == 2 and args[0] == PUT_BACK_OPTION:
            require_folder_to_put_back_in(Path(args[1]))
            put_back_left_over(Path(args[1]))
        elif len(args) == 4:
            start_twice(args[0], Path(args[1]).resolve(), Path(args[2]).resolve(), Path(args[3]).resolve())
        else:
            sys.exit(USAGE)
    except NotACheckServer as why:
        sys.exit(f"start check: {why}")
    except NoResults as why:
        sys.exit(f"start check: not run, {why}")
    except NotPutBack as why:
        sys.exit(f"start check: the files an earlier one changed could not be put back ({type(why.__cause__).__name__})"
                 ". Stop the server that uses this folder and run again: the backup is kept until it is put back")


if __name__ == "__main__":
    main(sys.argv[1:])
