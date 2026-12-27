# Not counted: two Paper starts for #417 (#425), faults for the owner's second answer on the night (2026-12-26).
# Start a: (1) Sleep.tryAnother: one bed that failed ends the round, as before. (2) Sleep.findsABedOnALook: a guard never looks
# again. (3) Posture.ask: the sleeping pose may be asked for.
# Start b: (4) Sleep.goodBedFor: a monster near the companion no longer keeps it from a bed. (5) Sleep.tick: asleep, it no longer
# asks if its bed is there. (3) and (5) fail the same check, each at its own tick, so they are in two starts.
# Other checks may change too; the report lists them for reading.
# Usage: python3 faults.py <spikes/body-paper> <output folder> <counted spike-results.tsv>   (--check: only that every edit fits)
import re, shutil, subprocess, sys
from pathlib import Path

# A row that is there only when a stand-in player was asked something untaught outside any check (#391).
OUTSIDE_ROW = "stand_in_untaught_calls_outside_a_check"

SECOND_BED = "sleep_second_bed_after_one_out_of_reach"
MONSTER_GONE = "sleep_goes_to_bed_once_the_monster_has_gone"
MONSTER_AT_THE_BED = "sleep_goes_on_guard_when_a_monster_is_near_it_at_the_bed"
MONSTER_STAYS = "sleep_stays_on_guard_while_the_monster_stays"
ONLY_IN_A_BED = "sleep_only_ever_in_a_bed"
BROKEN = "sleep_bed_broken_under_it"
SLEEP = "src/main/java/dev/hallonia/spike/paper/Sleep.java"
ONE_BED_ENDS_THE_ROUND = (SLEEP, "if (beds.isRoundOver()) {", "if (true || beds.isRoundOver()) {")
NEVER_LOOKS_AGAIN = (SLEEP, "if (ticksOnGuard < NightBeds.LOOK_AGAIN_AFTER || !marks.scans().take()) {",
                     "if (true || ticksOnGuard < NightBeds.LOOK_AGAIN_AFTER || !marks.scans().take()) {")
SLEEPING_MAY_BE_ASKED = ("../../core/src/main/java/dev/hallonia/spike/core/Posture.java",
                         "if (canBeAsked(pose)) {", "if (true || canBeAsked(pose)) {")
NO_LOOK_ROUND_ITSELF = (SLEEP, "if (isMonsterNear(here)) {", "if (false && isMonsterNear(here)) {")
SLEEPS_WITHOUT_ITS_BED = (SLEEP, "if (isAsleep() && (!marks.stands(marked) || !isWithin(body, lyingAt, LIES_WITHIN))) {",
                          "if (isAsleep() && !isWithin(body, lyingAt, LIES_WITHIN)) {")

# Each start: edits (file, exact old text found once, new text) and proofs (name, check, wanted verdict, pattern in its detail).
# "only" is not set: a start has several faults; any other change is listed in the report. Expected there in start b:
# sleep_goes_to_bed_once_the_monster_has_gone, which then sets off too early, and sleep_bed_replaced_and_slept_in_is_left_to_the_sleeper.
STARTS = {
    "a": {"edits": [ONE_BED_ENDS_THE_ROUND, NEVER_LOOKS_AGAIN, SLEEPING_MAY_BE_ASKED],
          "proofs": [("#417 (1) one failed bed closes all", SECOND_BED, "FAIL", r"^it went on guard with a free bed in reach"),
                     ("#417 (2) never looks again", MONSTER_GONE, "FAIL", r"^on guard at tick \d+; asleep: false"),
                     ("#417 (2) never tries the bed again", MONSTER_AT_THE_BED, "FAIL", r"the monster gone, it never lay down"),
                     ("#417 (3) the sleeping pose for the asking", ONLY_IN_A_BED, "FAIL",
                      r"^at tick 10 it has the sleeping pose and lies in no bed")]},
    "b": {"edits": [NO_LOOK_ROUND_ITSELF, SLEEPS_WITHOUT_ITS_BED],
          "proofs": [("#417 (4) to bed with a monster near it", MONSTER_STAYS, "FAIL", r"^it set off for a bed at tick"),
                     ("#417 (5) sleeps on where its bed was", ONLY_IN_A_BED, "FAIL", r"was broken at tick [1-9]\d*;"),
                     ("#417 (5) not up when its bed is broken", BROKEN, "FAIL", r"up on the next tick: false")]},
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
