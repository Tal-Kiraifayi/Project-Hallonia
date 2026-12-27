# Not counted: two Paper starts for #417 (#425), faults for the last round on the night (2026-12-26).
# Start a: (1) MonsterClearance: a monster counts 10 blocks up or down again. (2) Sleep.findsABedOnALook: a guard gives up for
# good after one look in vain. (3) Sleep.choosePost: it says each time that it goes to stand guard.
# Start b: (4) MonsterClearance: a monster counts only 3 blocks up or down. (5) Sleep.walkToBed: a walk that got stuck closes the
# bed for the night. (1) and (4) are opposites, and (3) and (5) fail the same check, so they are in two starts.
# Other checks may change too; the report lists them for reading.
# Usage: python3 faults.py <spikes/body-paper> <output folder> <counted spike-results.tsv>   (--check: only that every edit fits)
import re, shutil, subprocess, sys
from pathlib import Path

# A row that is there only when a stand-in player was asked something untaught outside any check (#391).
OUTSIDE_ROW = "stand_in_untaught_calls_outside_a_check"

EIGHT_BELOW = "sleep_goes_to_bed_over_a_monster_8_blocks_below"
FOUR_BELOW = "sleep_stands_guard_over_a_monster_4_blocks_below"
MONSTER_GONE = "sleep_goes_to_bed_once_the_monster_has_gone"
STUCK = "sleep_tries_a_bed_again_after_it_got_stuck"
SLEEP = "src/main/java/dev/hallonia/spike/paper/Sleep.java"
CLEARANCE = "../../core/src/main/java/dev/hallonia/spike/core/MonsterClearance.java"
HEIGHT = "UP_OR_DOWN_FROM_A_BED = 5.0;"
TEN_UP_OR_DOWN = (CLEARANCE, HEIGHT, "UP_OR_DOWN_FROM_A_BED = 10.0;")
THREE_UP_OR_DOWN = (CLEARANCE, HEIGHT, "UP_OR_DOWN_FROM_A_BED = 3.0;")
LOOKS_IN_VAIN_ONCE = (SLEEP, "        if (bed == null) {\n            return false;\n        }\n        roundOver = false;",
                      "        if (bed == null) {\n            ticksOnGuard = Integer.MIN_VALUE;\n            return false;\n"
                      "        }\n        roundOver = false;")
SAYS_IT_EACH_TIME = (SLEEP, "if (!saidItStandsGuard) {", "if (true || !saidItStandsGuard) {")
STUCK_CLOSES_THE_BED = (SLEEP, "if (walk == Walk.STUCK || (walk == Walk.ARRIVED", "if ((walk == Walk.ARRIVED")

# Each start: edits (file, exact old text found once, new text) and proofs (name, check, wanted verdict, pattern in its detail).
# "only" is not set: a start has several faults; any other change is listed in the report. Expected there in start a:
# sleep_stands_guard_over_a_monster_4_blocks_below, whose second half needs both the height and a second look.
STARTS = {
    "a": {"edits": [TEN_UP_OR_DOWN, LOOKS_IN_VAIN_ONCE, SAYS_IT_EACH_TIME],
          "proofs": [("#417 (1) a monster in a cave keeps it up", EIGHT_BELOW, "FAIL", r"^it went to stand guard at tick \d+"),
                     ("#417 (2) gives up after a look in vain", MONSTER_GONE, "FAIL", r"^on guard at tick \d+; asleep: false"),
                     ("#417 (3) says it each time", STUCK, "FAIL", r"it said [2-9] time\(s\) that it was going to stand guard")]},
    "b": {"edits": [THREE_UP_OR_DOWN, STUCK_CLOSES_THE_BED],
          "proofs": [("#417 (4) to bed over a monster 4 below", FOUR_BELOW, "FAIL", r"^it set off for the bed by tick \d+"),
                     ("#417 (5) stuck once, closed for the night", STUCK, "FAIL",
                      r"^held from tick \d+, gave the walk up at tick [1-9]\d*;.*it never lay down in it")]},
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


def main():
    root = Path(sys.argv[1]).resolve()
    for start in STARTS.values():
        edited(root, start["edits"])
    if "--check" in sys.argv:
        print("every edit fits once")
        return
    out = Path(sys.argv[2]).resolve()
    out.mkdir(parents=True, exist_ok=True)
    counted = rows(Path(sys.argv[3]))

    def say(line):
        print(line, flush=True)
        with open(out / "report.txt", "a", encoding="utf-8") as report:
            report.write(line + "\n")

    for name, start in STARTS.items():
        if not one_start(root, out, name, start, counted, say):
            break


if __name__ == "__main__":
    main()
