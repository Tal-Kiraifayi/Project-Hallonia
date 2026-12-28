# Not counted: four planted faults of #491 and #492, on their join with #490 at 1bcec7ead90fa7fa215f417f9266f7c4fbdf2139.
# Usage: python3 faults.py <spikes/body-paper> <output folder> <counted spike-results.tsv>   (--check: only that every edit
# fits once; the environment variable TRIAL_RUN names the Paper job, and only the starts of that run are made)
import os, re, shutil, subprocess, sys
from pathlib import Path

# A row that is there only when a stand-in player was asked something untaught outside any check (#391).
OUTSIDE_ROW = "stand_in_untaught_calls_outside_a_check"

CORE = "../../core/src/main/java/dev/hallonia/spike/core/"
TURNS = CORE + "WayTurns.java"
COMPANION = "src/main/java/dev/hallonia/spike/paper/DemoCompanion.java"
SIX = "follow_six_asking_together_five_start_the_sixth_next_tick"
SHARED = "follow_companions_of_one_server_share_one_search_queue"

# WayTurns.take: ten may start on a tick, so all six do.
TEN_AT_ONCE = (TURNS, "        if (position >= mostAtOnce - startedOnTick) {\n",
               "        if (position >= 2 * mostAtOnce - startedOnTick) {\n")
# DemoCompanion: each companion has turns of its own.
ONE_QUEUE_EACH = (COMPANION, "        this.wayTurns = beds.wayTurns();\n",
                  "        this.wayTurns = WayTurns.unlimited();\n")

STARTS = {
    # m: Planted fault unread-fault2-a
    'joinm': {
        'run': 1,
        'only': True,
        'edits': [
            ('../../core/src/main/java/dev/hallonia/spike/core/RecordAtJoin.java',
             '            unreadLine = Optional.of(JoinLines.cannotReadSomeOfWhatTheyCarry(count));\n',
             ''),
        ],
        'proofs': [('Planted fault unread-fault2-a',
                    'join_an_unreadable_item_is_kept_and_told', 'FAIL', r'')],
    },
    # n: Planted fault unread-fault2-b
    'joinn': {
        'run': 2,
        'only': True,
        'edits': [
            ('../../core/src/main/java/dev/hallonia/spike/core/RecordAtJoin.java',
             '            log.once(UNREAD_ITEMS, JoinLines.unreadItemsForTheLog(count, owner));\n',
             ''),
        ],
        'proofs': [('Planted fault unread-fault2-b',
                    'join_an_unreadable_item_is_kept_and_told', 'FAIL', r'')],
    },
    # o: Planted fault a: the MONITOR cancel of a click left out (never pushed)
    'joino': {
        'run': 3,
        'only': True,
        'edits': [
            ('src/main/java/dev/hallonia/spike/paper/PackScreens.java',
             '        if (takesNoClick(pack) || owner == null) {\n',
             '        if (pack.takesNothing() || owner == null) {\n            return;\n        }\n        if (takesNoClick(pack)) {\n'),
        ],
        'proofs': [('Planted fault a: the MONITOR cancel of a click left out (never pushed)',
                    'shut_pack_stays_shut_when_a_cancel_is_lifted', 'FAIL', r''),
                   ('Planted fault a: the MONITOR cancel of a click left out (never pushed)',
                    'handed_over_pack_stays_shut_when_a_cancel_is_lifted', 'FAIL', r''),
                   ('Planted fault a: the MONITOR cancel of a click left out (never pushed)',
                    'not_the_owners_pack_moves_nothing', 'FAIL', r''),
                   ('Planted fault a: the MONITOR cancel of a click left out (never pushed)',
                    'live_shut_pack_stays_shut_when_a_cancel_is_lifted', 'FAIL', r''),
                   ('Planted fault a: the MONITOR cancel of a click left out (never pushed)',
                    'live_handed_over_pack_stays_shut_when_a_cancel_is_lifted', 'FAIL', r''),
                   ('Planted fault a: the MONITOR cancel of a click left out (never pushed)',
                    'live_not_the_owners_pack_moves_nothing', 'FAIL', r'')],
    },
    # p: Planted fault b: the MONITOR cancel of a drag left out (never pushed)
    'joinp': {
        'run': 4,
        'only': True,
        'edits': [
            ('src/main/java/dev/hallonia/spike/paper/PackScreens.java',
             '            return;\n        }\n        if (takesNoDrag(event.getWhoClicked(), pack)) {\n            // Refused again, as at HIGHEST ({@link #onPackDragLast}) and as a click is.\n',
             '            return;\n        }\n        if (pack.takesNothing() || ownerOf(event.getWhoClicked(), pack) == null) {\n            return;\n        }\n        if (takesNoDrag(event.getWhoClicked(), pack)) {\n            // Refused again, as at HIGHEST ({@link #onPackDragLast}) and as a click is.\n'),
        ],
        'proofs': [('Planted fault b: the MONITOR cancel of a drag left out (never pushed)',
                    'shut_pack_stays_shut_when_a_cancel_is_lifted', 'FAIL', r''),
                   ('Planted fault b: the MONITOR cancel of a drag left out (never pushed)',
                    'handed_over_pack_stays_shut_when_a_cancel_is_lifted', 'FAIL', r''),
                   ('Planted fault b: the MONITOR cancel of a drag left out (never pushed)',
                    'not_the_owners_pack_moves_nothing', 'FAIL', r''),
                   ('Planted fault b: the MONITOR cancel of a drag left out (never pushed)',
                    'live_shut_pack_stays_shut_when_a_cancel_is_lifted', 'FAIL', r''),
                   ('Planted fault b: the MONITOR cancel of a drag left out (never pushed)',
                    'live_handed_over_pack_stays_shut_when_a_cancel_is_lifted', 'FAIL', r''),
                   ('Planted fault b: the MONITOR cancel of a drag left out (never pushed)',
                    'live_not_the_owners_pack_moves_nothing', 'FAIL', r'')],
    },
}
# The judge's own line for a check, whole (spikes/check_results.py).
JUDGED = {"FAIL": "  {}: failed", "ERROR": "  {}: the check itself threw; see its detail in the results"}


def edited(root, edits):
    """The files as the edits leave them; an edit whose old text is not there exactly once stops everything."""
    new = {}
    for name, old, text in edits:
        before = new.get(name) or (root / name).read_text(encoding="utf-8")
        if before.count(old) != 1:
            raise SystemExit(f"{name}: found {before.count(old)} times: {old[:70]!r}")
        new[name] = before.replace(old, text)
    return new


def rows(tsv):
    """The rows by check; a check with two rows stops everything, as neither could be trusted."""
    found = {}
    for line in tsv.read_text(encoding="utf-8").splitlines()[1:]:
        cells = line.split("\t")
        if len(cells) >= 4:
            if cells[0] in found:
                raise SystemExit(f"{tsv.name}: two rows for {cells[0]}")
            found[cells[0]] = cells
    return found


def one_start(root, out, name, start, counted, say):
    """One start with its faults, and what it showed. False if no other start may follow."""
    say(f"## Start {name}")
    originals = {file: (root / file).read_bytes() for file, _, _ in start["edits"]}
    results = root / "server/spike-results.tsv"
    log = root / "build/headless-server.log"
    for old in (results, log):
        old.unlink(missing_ok=True)
    try:
        for file, text in edited(root, start["edits"]).items():
            (root / file).write_text(text, encoding="utf-8", newline="\n")
        with open(out / f"gradle-{name}.txt", "w", encoding="utf-8") as gradle:
            status = subprocess.run(["./gradlew", "--console=plain", "headlessChecks"], cwd=root, stdout=gradle,
                                    stderr=subprocess.STDOUT, timeout=720).returncode
    except subprocess.TimeoutExpired:
        say("INCONCLUSIVE: this start took over 12 minutes; no start after it, as its server may still run")
        return False
    finally:
        for file, content in originals.items():
            (root / file).write_bytes(content)
    say(f"exit status {status}")
    if log.is_file():
        say(f"'can't keep up' lines in the server log: {log.read_text(encoding='utf-8', errors='replace').count(chr(39) + 't keep up')}")
    if not results.is_file():
        say("INCONCLUSIVE: this start wrote no results")
        return True
    shutil.copy(results, out / f"results-{name}.tsv")
    if log.is_file():
        shutil.copy(log, out / f"server-{name}.log")
    now = rows(results)
    judged = (out / f"gradle-{name}.txt").read_text(encoding="utf-8").splitlines()
    for what, check, wanted, pattern in start["proofs"]:
        before = counted.get(check, ["", "missing"])[1]
        cells = now.get(check, [check, "missing", "", ""])
        # The judge says nothing of a check that passed.
        told = judged.count(JUDGED[wanted].format(check)) if wanted in JUDGED else 1
        # A start whose checks must all pass ends well; one with a check that must fail does not.
        shown = ((status != 0) == (wanted != "PASS") and told == 1 and before == ("missing" if check == OUTSIDE_ROW else "PASS") and cells[1] == wanted
                 and re.search(pattern, cells[3], re.S))
        say(f"{what}: {'SHOWN' if shown else 'NOT SHOWN'}; {check}: {before} in the counted pass, {cells[1]} here"
            + ("" if shown else f"; the judge's line {told} time(s); detail: {cells[3][:1200]}"))
    proved = {check for _, check, _, _ in start["proofs"]}
    others = sorted(check for check in counted.keys() | now.keys()
                    if check not in proved and counted.get(check, ["", "missing"])[1] != now.get(check, ["", "missing"])[1])
    say(f"other verdicts that changed with these faults: {len(others)}")
    if start.get("only"):
        say("ONLY THIS CHECK FAILED" if not others else "NOT ONLY THIS CHECK")
    for check in others:
        say(f"  {check}: {counted.get(check, ['', 'missing'])[1]} -> {now.get(check, ['', 'missing'])[1]}")
    return True


def workflow_loads():
    """The trial workflow must parse, with BASELINE and RELOAD_COMMIT under env and its jobs (run 60 lost its env line).

    For use before a push, from .github/trial. A job moves this script out of the tested tree first, where no workflow
    stands beside it (run 61), and has no need of it: the workflow is running already."""
    here = Path(__file__).resolve().parent
    if (here.name, here.parent.name) != ("trial", ".github"):
        return "the workflow is not checked from here"
    import yaml
    path = here.parent / "workflows" / "server-checks-trial.yml"
    doc = yaml.safe_load(path.read_text(encoding="utf-8"))
    env = doc.get("env") or {}
    for name in ("BASELINE", "RELOAD_COMMIT"):
        if not re.fullmatch(r"[0-9a-f]{40}", str(env.get(name, ""))):
            sys.exit(f"{path.name}: env.{name} is missing or not a full sha")
    if not doc.get("jobs"):
        sys.exit(f"{path.name}: no jobs")
    return "the workflow loads with env.BASELINE, env.RELOAD_COMMIT and jobs"


def main():
    root = Path(sys.argv[1]).resolve()
    for start in STARTS.values():
        edited(root, start["edits"])
    if "--check" in sys.argv:
        print(f"every edit fits once; {workflow_loads()}")
        return
    out = Path(sys.argv[2]).resolve()
    out.mkdir(parents=True, exist_ok=True)
    counted = rows(Path(sys.argv[3]))

    def say(line):
        print(line, flush=True)
        with open(out / "report.txt", "a", encoding="utf-8") as report:
            report.write(line + "\n")

    run = int(os.environ.get("TRIAL_RUN", "0"))
    for name, start in STARTS.items():
        if start["run"] == run and not one_start(root, out, name, start, counted, say):
            break


if __name__ == "__main__":
    main()
