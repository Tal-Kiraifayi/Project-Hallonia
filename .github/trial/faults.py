# Not counted: two Paper starts for #424, slice 1a, as mended after its review (2026-12-26). The nine faults of run 31 are not
# repeated; these take out the new rules only. Each fault takes one rule out; the check named with it must fail for that reason.
# Start a: (1) GiveToOwner: a drop that is refused is forgotten, so the stew is lost. (2) BodyPresence: dead is also read from the
# return's own count, so a living body after a return that threw is not taken out.
# Start b: (3) DemoCompanion.putAway: the job is not dropped. (4) DemoCompanion.startsToLeave: no screen is closed.
# (5) Meal: what was kept never goes into the pack. (6) DemoCompanion: what is left of a meal is given to the owner and kept as
# well, a doubled stew: the count of every item must see it.
# (1) is not with (5) and (6): all three are about the same stew.
# Not here: the leave after a second login's wait, which only a unit test shows (LoopLeaveTest).
# Other checks may change too; the report lists them for reading.
# Usage: python3 faults.py <spikes/body-paper> <output folder> <counted spike-results.tsv>   (--check: only that every edit fits)
import re, shutil, subprocess, sys
from pathlib import Path

# A row that is there only when a stand-in player was asked something untaught outside any check (#391).
OUTSIDE_ROW = "stand_in_untaught_calls_outside_a_check"

PAPER = "src/main/java/dev/hallonia/spike/paper/"
CORE = "../../core/src/main/java/dev/hallonia/spike/core/"
DROP_REFUSED = "put_away_in_a_meal_with_the_drop_refused"
IN_A_MEAL = "put_away_in_a_meal_with_a_full_pack"
LIVING_BODY = "put_away_living_body_after_a_return_that_threw"
MID_CRAFT = "put_away_mid_craft_drops_the_job_and_keeps_the_items"
MID_SMELT = "put_away_mid_smelt_leaves_the_furnace_as_it_is"
SCREENS = "put_away_closes_its_screens"

LOSES_A_REFUSED_DROP = (PAPER + "GiveToOwner.java", "                refused.add(left);\n", "")
TRUSTS_THE_RETURN = (CORE + "BodyPresence.java", "        return presence() == Presence.DEAD;\n",
                     "        return presence() == Presence.DEAD || deathReturn.isUnderway();\n")
KEEPS_THE_JOB = (PAPER + "DemoCompanion.java", "        parts.run(work::forgetAll);\n        try {\n", "        try {\n")
CLOSES_NO_SCREEN = (PAPER + "DemoCompanion.java", "        closeScreens(requestScreens);\n", "")
NEVER_IN_THE_PACK = (PAPER + "Meal.java", "        putInThePackWhatWasKept();\n", "")
DOUBLES_THE_STEW = (PAPER + "DemoCompanion.java", "        given.refused().forEach(meal::keepUntilThereIsRoom);\n",
                    "        meal.keepUntilThereIsRoom(left);\n")

# Each start: edits (file, exact old text found once, new text) and proofs (name, check, wanted verdict, pattern in its detail).
# "only" is not set: a start has several faults; any other change is listed in the report. Expected there in start b:
# put_away_old_request_callback_does_nothing_after_come (3, 4), and the dead owner's and the eaten meal's checks (6).
STARTS = {
    "a": {"edits": [LOSES_A_REFUSED_DROP, TRUSTS_THE_RETURN],
          "proofs": [("#424 (1) a refused drop is lost", DROP_REFUSED, "FAIL",
                      r"^wrong: .*stews kept by the companion: 0, not 1"),
                     ("#424 (2) a living body left standing", LIVING_BODY, "FAIL",
                      r"^wrong: .*bodies of theirs alive once put away: 1, not 0")]},
    "b": {"edits": [KEEPS_THE_JOB, CLOSES_NO_SCREEN, NEVER_IN_THE_PACK, DOUBLES_THE_STEW],
          "proofs": [("#424 (3) the crafting job kept", MID_CRAFT, "FAIL", r"^wrong: .*a job once put away"),
                     ("#424 (3) the smelting job kept", MID_SMELT, "FAIL", r"^wrong: .*a job once put away"),
                     ("#424 (4) no screen closed", SCREENS, "FAIL", r"^wrong: .*screens closed for its owner: 0, not 2"),
                     ("#424 (5) what was kept never in the pack", DROP_REFUSED, "FAIL",
                      r"^wrong: .*stews in the pack once it is back: 0, not 1"),
                     ("#424 (6) a stew doubled", IN_A_MEAL, "FAIL",
                      r"every item there is, once put away: \{[^}]*mushroom_stew=2[^}]*\}, not \{[^}]*mushroom_stew=1\b")]},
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
