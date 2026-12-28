# Not counted: the staged starts for #483 (a meal ended by the clock) at a61b7f9ebd31dd79d725a5aaf88d5f3aef6a9f75.
# Each holds the server 1.7 s after the meal begins: with the old wait the named check must fail, mended it must pass.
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
    # a: Planted fault a2 for the meal mend: never for a pull request, never pushed
    '483a': {
        'run': 1,
        'only': True,
        'edits': [
            ('src/headless/java/dev/hallonia/spike/paper/MealWatch.java',
             '    }\n}\n',
             "    }\n\n    /** Planted fault: the check itself holds the server 1.7 s, so Paper's 1650 ms clock rule ends the meal. */\n    static void holdTheServer() {\n        try {\n            Thread.sleep(1700);\n        } catch (InterruptedException interrupted) {\n            Thread.currentThread().interrupt();\n        }\n    }\n}\n"),
            ('src/headless/java/dev/hallonia/spike/paper/ShadowRecordChecks.java',
             '                    }),\n                    whenAMealIsUnderWay(() -> {\n                        total.set(everything());\n',
             '                    }),\n                    until(() -> {\n                        if (companion.mealInHand() == null) {\n                            return false;\n                        }\n                        MealWatch.holdTheServer();\n                        return true;\n                    }),\n                    doIt(() -> {\n                        total.set(everything());\n'),
        ],
        'proofs': [('Planted fault a2 for the meal mend: never for a pull request, never pushed',
                    'record_while_leaving_and_put_away', 'FAIL', r'')],
    },
    # b: Planted fault b2 for the meal mend: never for a pull request, never pushed
    '483b': {
        'run': 2,
        'only': True,
        'edits': [
            ('src/headless/java/dev/hallonia/spike/paper/MealWatch.java',
             '    }\n}\n',
             "    }\n\n    /** Planted fault: the check itself holds the server 1.7 s, so Paper's 1650 ms clock rule ends the meal. */\n    static void holdTheServer() {\n        try {\n            Thread.sleep(1700);\n        } catch (InterruptedException interrupted) {\n            Thread.currentThread().interrupt();\n        }\n    }\n}\n"),
            ('src/headless/java/dev/hallonia/spike/paper/ShadowRecordChecks.java',
             '                    whenAMealIsUnderWay(() -> {\n                        total.set(everything());\n',
             '                    whenAMealIsUnderWay(() -> {\n                        MealWatch.holdTheServer();\n                        total.set(everything());\n'),
        ],
        'proofs': [('Planted fault b2 for the meal mend: never for a pull request, never pushed',
                    'record_while_leaving_and_put_away', 'PASS', r'')],
    },
    # c: Planted fault c2 for the meal mend: never for a pull request, never pushed
    '483c': {
        'run': 3,
        'only': True,
        'edits': [
            ('src/headless/java/dev/hallonia/spike/paper/MealWatch.java',
             '    }\n}\n',
             "    }\n\n    /** Planted fault: the check itself holds the server 1.7 s, so Paper's 1650 ms clock rule ends the meal. */\n    static void holdTheServer() {\n        try {\n            Thread.sleep(1700);\n        } catch (InterruptedException interrupted) {\n            Thread.currentThread().interrupt();\n        }\n    }\n}\n"),
            ('src/headless/java/dev/hallonia/spike/paper/ShadowRecordChecks.java',
             '                    // missed.\n                    whenAMealIsUnderWay(() -> {\n                        player.clickNow(1, 0, "PICKUP");\n',
             '                    // missed.\n                    until(() -> {\n                        if (companion.mealInHand() == null) {\n                            return false;\n                        }\n                        MealWatch.holdTheServer();\n                        return true;\n                    }),\n                    doIt(() -> {\n                        player.clickNow(1, 0, "PICKUP");\n'),
        ],
        'proofs': [('Planted fault c2 for the meal mend: never for a pull request, never pushed',
                    'record_at_a_quit', 'FAIL', r''),
                   ('Planted fault c2 for the meal mend: never for a pull request, never pushed',
                    'record_at_a_quit_seen_by_the_connections', 'FAIL', r'')],
    },
    # d: Planted fault d2 for the meal mend: never for a pull request, never pushed
    '483d': {
        'run': 4,
        'only': True,
        'edits': [
            ('src/headless/java/dev/hallonia/spike/paper/MealWatch.java',
             '    }\n}\n',
             "    }\n\n    /** Planted fault: the check itself holds the server 1.7 s, so Paper's 1650 ms clock rule ends the meal. */\n    static void holdTheServer() {\n        try {\n            Thread.sleep(1700);\n        } catch (InterruptedException interrupted) {\n            Thread.currentThread().interrupt();\n        }\n    }\n}\n"),
            ('src/headless/java/dev/hallonia/spike/paper/ShadowRecordChecks.java',
             '                    whenAMealIsUnderWay(() -> {\n                        player.clickNow(1, 0, "PICKUP");\n',
             '                    whenAMealIsUnderWay(() -> {\n                        MealWatch.holdTheServer();\n                        player.clickNow(1, 0, "PICKUP");\n'),
        ],
        'proofs': [('Planted fault d2 for the meal mend: never for a pull request, never pushed',
                    'record_at_a_quit', 'PASS', r''),
                   ('Planted fault d2 for the meal mend: never for a pull request, never pushed',
                    'record_at_a_quit_seen_by_the_connections', 'PASS', r'')],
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
