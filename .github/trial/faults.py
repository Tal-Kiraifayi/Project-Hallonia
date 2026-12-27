# Not counted: four Paper starts for #436 at the head of run 41 (slices 1b and 1c, staged, 2026-12-26). Each fault takes one rule out;
# the check named with it must fail for that. One fault for each of the five checks of 1b and each of the thirteen of 1c. No two faults
# of a start break each other's check:
# Start a: (1) Loop.heard: no request (BACK, LEAVING, CONTACT_FIRST). (a) CompanionMaker.stage: always yes, so no pack is staged (KEEPS; it
# breaks every fresh check that reads the pack, none of which has a fault here). (b) CompanionCommand: the wrong line for the one who
# is leaving. (c) CompanionSession.fresh: the end is told before the removal. (d) CompanionCommand: fresh with nobody is not answered.
# Start b: (2) Loop.heard: the first of several. (3) Loop.companionCameBack: the AI app is not told (BACK, COME_FIRST). (e) fresh while put
# away is answered as one who left. (f) Meal.takeOver: what the meal kept is left behind. (g) DemoMode.makeFresh: the old screens are
# not closed. (h) fresh while dead is not made. (i) the old pack's number is not raised and the callback does not ask takesNothing.
# (j) PackStage: a read-back is not needed (the check of the stage's faults, by the write that never lands).
# Start c: (m) PutAwayChecks.Scene wrapper forgets stage (run 41's failure: the fresh checks must see it).
# Start d: (k) DemoCompanion.settlesForFresh: a meal in hand is not settled (MEAL_OWNER). (l) PackStage: a write that threw is a yes (the stage's check and the two meals with a stage that fails).
# Loose: (e) ends by the check's timeout. Other checks may change too; the report lists them for reading.
# Usage: python3 faults.py <spikes/body-paper> <output folder> <counted spike-results.tsv>   (--check: only that every edit fits)
import re, shutil, subprocess, sys
from pathlib import Path

# A row that is there only when a stand-in player was asked something untaught outside any check (#391).
OUTSIDE_ROW = "stand_in_untaught_calls_outside_a_check"

PAPER = "src/main/java/dev/hallonia/spike/paper/"
HEADLESS = "src/headless/java/dev/hallonia/spike/paper/"
CORE = "../../core/src/main/java/dev/hallonia/spike/core/"
LOG_THROWS = "put_away_in_a_meal_with_the_drop_refused_and_a_log_that_throws"
STUBBORN_JOB = "put_away_job_that_will_not_be_put_down_is_dropped_too"
OLD_ORDER = "put_away_old_order_is_refused_after_come"

LOG_NOT_CONTAINED = (PAPER + "GiveToOwner.java",
                     "                new TickParts().run(() ->\n"
                     "                        say.accept(\"could not drop \" + left + \" beside their owner; they keep it: \""
                     " + notTaken));\n",
                     "                say.accept(\"could not drop \" + left + \" beside their owner; they keep it: \""
                     " + notTaken);\n")
LET_GO_OF_LAST = (PAPER + "CurrentErrand.java",
                  "        hold(null);\n"
                  "        ended.pause(worker);\n"
                  "        say.accept(\"errand ended early: \" + ended.name());\n",
                  "        ended.pause(worker);\n"
                  "        say.accept(\"errand ended early: \" + ended.name());\n"
                  "        hold(null);\n")
RAISED_TWICE = (PAPER + "CompanionCommand.java",
                "            loop.broughtBackBy(ownerId, TypedOrder.of(word, Outcome.DONE));\n",
                "            noteTypedOrder(player, Optional.of(TypedOrder.of(word, Outcome.DONE)));\n")

# Each start: edits (file, exact old text found once, new text) and proofs (name, check, wanted verdict, pattern in its detail).
LOOP = CORE + "loop/Loop.java"
COMMAND = PAPER + "CompanionCommand.java"
BACK = "back_when_ai_app_talks_comes_back_as_it_went"
LEAVING = "back_when_ai_app_talks_while_still_leaving_brings_nothing"
TWO = "back_when_ai_app_talks_with_two_put_away_brings_none"
COME_FIRST = "back_when_ai_app_talks_same_tick_come_then_contact_is_one_body"
CONTACT_FIRST = "back_when_ai_app_talks_same_tick_contact_then_come_is_one_body"
CLOSES = "fresh_closes_its_screens_and_nothing_goes_into_the_old_pack"
DEAD = "fresh_while_dead_brings_a_fresh_one_at_once_and_the_old_return_brings_nobody"
KEEPS = "fresh_keeps_the_pack_worn_and_held_and_gives_no_second_kit"
PUT_AWAY = "fresh_while_put_away_brings_a_fresh_one_with_the_kept_pack"
LEAVING_NOW = "fresh_while_leaving_is_refused_and_nothing_moves"
MEAL_OWNER = "fresh_in_a_meal_with_a_full_pack_gives_the_owner_the_stew"
MEAL_KEPT = "fresh_in_a_meal_nobody_takes_the_stew_keeps_it_with_the_companion"
STAGED = "fresh_that_cannot_be_staged_stops_and_loses_nothing"
CALLBACK = "fresh_old_request_callback_does_nothing_after_fresh"
STAGE_FAILS_OWNER = "fresh_in_a_meal_when_the_stage_fails_the_owner_has_the_stew_once"
STAGE_FAILS_KEPT = "fresh_in_a_meal_when_the_stage_fails_the_companion_keeps_the_stew"
WILL_NOT_GO = "fresh_whose_old_body_will_not_go_moves_nothing"
NO_COMPANION = "fresh_with_no_companion_answers_the_help_and_gives_no_kit"

NO_REQUEST = (LOOP, "        if (putAway.size() == 1) {", "        if (false && putAway.size() == 1) {")
FIRST_OF_SEVERAL = (LOOP, "        if (putAway.size() == 1) {", "        if (!putAway.isEmpty()) {")
NOT_TOLD = (LOOP, "                        queue(made, new EventDetail.Returned(), NOBODY);\n", "")
STAGE_SKIPPED = (PAPER + "CompanionMaker.java",
                 "        return next.stagesThePackOf(old, write, look) ? Optional.of(() -> next.keepsThePackOf(old)) : Optional.empty();\n",
                 "        return Optional.of(() -> next.keepsThePackOf(old));\n")
WRAPPER_FORGETS_STAGE = (HEADLESS + "PutAwayChecks.java",
                         "                    return real.stage(next, old);\n",
                         "                    return Optional.of(Staged.nothingToKeep());\n")
READ_BACK_NOT_NEEDED = (CORE + "PackStage.java", "            if (ports.same().test(item, ports.lookInNew().apply(slot))) {", "            if (true) {")
WRITE_THAT_THREW_IS_A_YES = (CORE + "PackStage.java",
                             "so it is not staged: \" + refused);\n            return false;\n",
                             "so it is not staged: \" + refused);\n            return true;\n")
CALLBACK_NUMBER = (PAPER + "CompanionPack.java",
                   "        // What a screen put off to a later tick noted is over: it must not close or show anything of the next stay.\n        number++;\n", "")
CALLBACK_GUARD = (PAPER + "RequestScreens.java", "if (companion.pack().number() != orderedUnder || companion.pack().takesNothing()) {",
                  "if (companion.pack().number() != orderedUnder) {")
LEAVING_WRONG_LINE = (COMMAND, "OwnerLine.STILL_LEAVING.text(companion.name())", "OwnerLine.HAS_LEFT.text(companion.name())")
REMOVAL_SWALLOWED = ("../../core/src/main/java/dev/hallonia/spike/core/CompanionSession.java",
                     "            old.member().remove();\n            tellEnded(id, SessionListener.Ended.FRESH);\n",
                     "            try {\n                old.member().remove();\n            } catch (RuntimeException ignored) {\n"
                     "                // fault\n            }\n            tellEnded(id, SessionListener.Ended.FRESH);\n")
NO_ANSWER_WITHOUT_ONE = (COMMAND, "        if (companion == null || args.length == 0) {\n            player.sendMessage(Component.text(HELP));\n",
                         "        if (companion == null || args.length == 0) {\n")
MEAL_LEFT_BEHIND = (PAPER + "Meal.java", "        keptForThePack.addAll(old.keptForThePack);\n        old.keptForThePack.clear();\n", "")
PUT_AWAY_REFUSED = (COMMAND, "        } else if (!companions.isPutAway(ownerId) || word.equals(\"fresh\")) {",
                    "        } else if (!companions.isPutAway(ownerId)) {")
MEAL_NOT_SETTLED = (PAPER + "DemoCompanion.java",
                    "        TickParts parts = new TickParts();\n        settleWhatItsBodyDoes(parts);\n        try {\n"
                    "            parts.finish();\n        } catch (RuntimeException wouldNotStop) {\n"
                    "            say(\"as it was made fresh",
                    "        TickParts parts = new TickParts();\n        try {\n"
                    "            parts.finish();\n        } catch (RuntimeException wouldNotStop) {\n"
                    "            say(\"as it was made fresh")

SCREENS_NOT_CLOSED = (PAPER + "DemoMode.java", "                old.closeScreens(requests);\n                DemoCompanion next = maker.makeFresh(seat, old);",
                      "                DemoCompanion next = maker.makeFresh(seat, old);")
DEAD_NOT_MADE = (COMMAND, "        if (word.equals(\"fresh\")) {\n            makeFresh(player, companion);",
                 "        if (word.equals(\"fresh\") && !companion.isDeadOrReturning()) {\n            makeFresh(player, companion);")
ENDED_BEFORE_REMOVE = (CORE + "CompanionSession.java",
                       "            old.member().remove();\n            tellEnded(id, SessionListener.Ended.FRESH);\n",
                       "            tellEnded(id, SessionListener.Ended.FRESH);\n            old.member().remove();\n")

STARTS = {
    "a": {"edits": [NO_REQUEST, STAGE_SKIPPED, LEAVING_WRONG_LINE, ENDED_BEFORE_REMOVE, NO_ANSWER_WITHOUT_ONE],
          "proofs": [("#437 (1) a contact makes no request: no return as it went", BACK, "FAIL",
                      r"three wait calls after the leave brought no event"),
                     ("#437 (1) no request: not brought back once put away", LEAVING, "FAIL",
                      r"the next contact did not bring it back"),
                     ("#437 (1) no request: the contact's request returns nothing", CONTACT_FIRST, "FAIL",
                      r"the contact's request did not return it"),
                     ("#436 (a) no pack staged", KEEPS, "FAIL", r"^wrong: .*the carried slots after the first fresh: "),
                     ("#436 (b) the one who is leaving is answered with the wrong line", LEAVING_NOW, "FAIL",
                      r"^wrong: .*the lines: "),
                     ("#436 (c) the loop is told the end before a removal that throws", WILL_NOT_GO, "FAIL",
                      r"^wrong: .*the loop's side was told: \[made, ended\], not \[made\]"),
                     ("#436 (d) fresh with nobody is not answered", NO_COMPANION, "FAIL",
                      r"^wrong: .*the lines: \[\], not \[")]},
    "b": {"edits": [FIRST_OF_SEVERAL, NOT_TOLD, PUT_AWAY_REFUSED, MEAL_LEFT_BEHIND, SCREENS_NOT_CLOSED, DEAD_NOT_MADE,
                    CALLBACK_NUMBER, CALLBACK_GUARD, READ_BACK_NOT_NEEDED],
          "proofs": [("#437 (2) the first of two put away is brought back", TWO, "FAIL",
                      r"a contact brought one of them back"),
                     ("#437 (3) the AI app is not told after a return as it went", BACK, "FAIL",
                      r"three wait calls after the leave brought no event"),
                     ("#437 (3) the AI app is not told after come and a contact", COME_FIRST, "FAIL",
                      r"the AI app was not told"),
                     ("#436 (e) fresh while put away is answered as one who left (loose: the check times out)", PUT_AWAY,
                      "FAIL", r"^timed out; "),
                     ("#436 (f) what the meal kept is left behind", MEAL_KEPT, "FAIL",
                      r"^wrong: .*stews kept by the new companion: 0, not 1"),
                     ("#436 (g) the old screens are not closed", CLOSES, "FAIL",
                      r"^wrong: .*screens closed for its owner: 0, not 2"),
                     ("#436 (h) fresh while dead makes nobody", DEAD, "FAIL", r"^wrong: .*fresh kept the dead companion"),
                     ("#436 (i) the old callback closes the new screen", CALLBACK, "FAIL",
                      r"^wrong: .*screens closed by the callback: 1, not 0"),
                     ("#436 (j) a read-back is not needed: a write that never landed is a yes", STAGED, "FAIL",
                      r"^wrong: .*fresh replaced the companion: NEVER_LANDS at ")]},
    "c": {"edits": [WRAPPER_FORGETS_STAGE],
          "proofs": [("#436 (m) the check's own maker answers nothingToKeep: nothing is staged, the old pack is gone with the old companion, "
                      "the pack is not kept", KEEPS, "FAIL", r"^wrong: .*the carried slots after the first fresh: ")]},
    "d": {"edits": [WRITE_THAT_THREW_IS_A_YES, MEAL_NOT_SETTLED],
          "proofs": [("#436 (l) a write that threw is a yes: the stage's check", STAGED, "FAIL",
                      r"^wrong: .*fresh replaced the companion: REFUSED at "),
                     ("#436 (k) a meal in hand is not settled before the body goes", MEAL_OWNER, "FAIL",
                      r"^wrong: .*stews with the owner: 0, not 1"),
                     ("#436 (l) a stage that should fail does not: the owner's stew", STAGE_FAILS_OWNER, "FAIL",
                      r"^wrong: .*fresh replaced a companion whose pack could not be staged"),
                     ("#436 (l) a stage that should fail does not: the kept stew", STAGE_FAILS_KEPT, "FAIL",
                      r"^wrong: .*fresh replaced a companion whose pack could not be staged")]},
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
