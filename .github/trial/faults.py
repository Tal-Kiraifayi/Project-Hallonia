# Not counted: two Paper starts for #424, slice 1a (2026-12-26): a companion that leaves by itself is put away and comes back.
# Each fault takes one rule out; the check named with it must fail for that reason.
# Start a, what it carries: (1) DemoCompanion.startsToLeave: the pack is forgotten as it is put away. (2) PackScreens: a click's
# tidying from before the leaving still runs after the return. (3) BodyPresence.putAway: the health is not kept.
# (4) Loop.askWhetherToLeave: it leaves a second early, at 199.
# Start b, what it leaves behind: (5) BodyPresence.takenOut: a body that is not in the world, as its chunk is unloaded, is not
# taken out. (6) DemoCompanion.putAway: what is left of a meal is dropped at its feet, not given to its owner. (7) RequestScreens: a
# furnace callback from before the leaving still runs. (8) PackScreens: the pack opens while it leaves. (9) DemoCompanion.putAway:
# the sleep is not ended, so the bed's mark, and on guard the post, are not given back.
# (1) is not with (6), (7) and (8): an emptied pack changes what their checks see. (5) is in the last start, as it leaves bodies.
# Other checks may change too; the report lists them for reading.
# Usage: python3 faults.py <spikes/body-paper> <output folder> <counted spike-results.tsv>   (--check: only that every edit fits)
import re, shutil, subprocess, sys
from pathlib import Path

# A row that is there only when a stand-in player was asked something untaught outside any check (#391).
OUTSIDE_ROW = "stand_in_untaught_calls_outside_a_check"

PAPER = "src/main/java/dev/hallonia/spike/paper/"
CORE = "../../core/src/main/java/dev/hallonia/spike/core/"
KEEPS_THE_PACK = "put_away_keeps_the_pack_and_takes_the_body_out"
OLD_TIDYING = "put_away_old_tidying_does_not_run_after_come"
AS_IT_WENT = "put_away_companion_comes_back_as_it_went"
AFTER_THE_COUNT = "loop_ai_app_closed_companion_leaves_after_the_count"
WHILE_UNLOADED = "put_away_while_unloaded_leaves_no_body_in_the_chunk"
IN_A_MEAL = "put_away_in_a_meal_with_a_full_pack"
OLD_CALLBACK = "put_away_old_request_callback_does_nothing_after_come"
NO_SCREEN = "put_away_leaving_body_opens_no_screen"
ASLEEP = "put_away_asleep_gives_the_bed_back"
ON_GUARD = "put_away_on_guard_gives_the_post_back"

FORGETS_THE_PACK = (PAPER + "DemoCompanion.java", "        pack.startsToLeave();\n",
                    "        pack.startsToLeave();\n        pack.getInventory().clear();\n")
TIDIES_LATE = (PAPER + "PackScreens.java", "if (pack.number() != queuedUnder) {", "if (false && pack.number() != queuedUnder) {")
FORGETS_THE_HEALTH = (CORE + "BodyPresence.java", "            keptHealth.keep(health);\n", "")
LEAVES_AT_199 = (CORE + "loop/Loop.java", "lastContactNanos < leaveAfter.toNanos()",
                 "lastContactNanos < leaveAfter.minusSeconds(1).toNanos()")
LEAVES_AN_UNLOADED_BODY = (CORE + "BodyPresence.java", "            going.takeOutOfTheWorld();\n",
                           "            if (stood) {\n                going.takeOutOfTheWorld();\n            }\n")
MEAL_AT_ITS_FEET = (PAPER + "DemoCompanion.java", "meal.interrupt(body, this::giveWhatIsLeftOfTheMeal)", "meal.interrupt(body)")
CALLS_BACK_LATE = (PAPER + "RequestScreens.java", "if (companion.pack().number() != orderedUnder) {",
                   "if (false && companion.pack().number() != orderedUnder) {")
OPENS_WHILE_LEAVING = (PAPER + "PackScreens.java", "if (companion.pack().takesNothing()) {",
                       "if (false && companion.pack().takesNothing()) {")
SLEEPS_ON = (PAPER + "DemoCompanion.java", "            parts.run(() -> sleep.wake(body));\n            if (body.isValid()) {",
             "            if (body.isValid()) {")

# Each start: edits (file, exact old text found once, new text) and proofs (name, check, wanted verdict, pattern in its detail).
# "only" is not set: a start has several faults; any other change is listed in the report. Expected there in start a:
# put_away_just_unloaded_with_food_in_hand (1, 3), put_away_body_that_will_not_go_stays_one_body (3), the two meal checks (1),
# put_away_leaving_body_opens_no_screen and the old request callback's (1: no logs left to ask with), and
# loop_ai_app_contact_during_the_count_moves_it_on (4). In start b: put_away_just_unloaded_with_food_in_hand (5) and
# put_away_as_a_meal_ends_with_full_packs (6).
STARTS = {
    "a": {"edits": [FORGETS_THE_PACK, TIDIES_LATE, FORGETS_THE_HEALTH, LEAVES_AT_199],
          "proofs": [("#424 (1) the pack forgotten", KEEPS_THE_PACK, "FAIL", r"^wrong: .*the named item's slot: null, not "),
                     ("#424 (2) an old tidying runs after the return", OLD_TIDYING, "FAIL",
                      r"^wrong: .*the helmet slot after the old tidying's tick: AIR, not DIRT"),
                     ("#424 (3) the health not kept", AS_IT_WENT, "FAIL", r"^wrong: .*its health: [\d.]+, not 7\.0"),
                     ("#424 (4) leaves at 199 seconds", AFTER_THE_COUNT, "FAIL",
                      r"^wrong: .*the companion was gone at 199 seconds")]},
    "b": {"edits": [LEAVES_AN_UNLOADED_BODY, MEAL_AT_ITS_FEET, CALLS_BACK_LATE, OPENS_WHILE_LEAVING, SLEEPS_ON],
          "proofs": [("#424 (5) the old body left in its unloaded chunk", WHILE_UNLOADED, "FAIL",
                      r"^wrong: .*the old body was not taken out"),
                     ("#424 (6) the rest of a meal not given to its owner", IN_A_MEAL, "FAIL",
                      r"^wrong: .*stews with the owner: 0, not 1"),
                     ("#424 (7) an old furnace callback runs after the return", OLD_CALLBACK, "FAIL",
                      r"^wrong: .*screens closed by the callback: 1, not 0"),
                     ("#424 (8) the pack opens while it leaves", NO_SCREEN, "FAIL",
                      r"^wrong: .*pack screens opened while it leaves: \d+, not \d+"),
                     ("#424 (9) the bed's mark kept", ASLEEP, "FAIL",
                      r"there at tick \d+; held 1, put away true, held after 1;"),
                     ("#424 (9) the guard's post kept", ON_GUARD, "FAIL",
                      r"there at tick \d+; held (\d+), put away true, held after \1;")]},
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
