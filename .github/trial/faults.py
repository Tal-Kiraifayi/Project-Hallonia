# Not counted: one Paper start for #436 with #437's mend (run 46, 2026-12-27): only the lines changed since run 44.
# Start a: Loop.waitForEvent asks for a return again (LEAVING, loosely: the pattern matches any failure; Hypothesis).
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

WAIT_ASKS_FOR_A_RETURN = (LOOP,
                          "            // The arrival was counted, and asked for a return, by heardFrom; this only moves the time on.\n"
                          "            lastContactNanos = contactNanos.getAsLong();\n",
                          "            heard();\n")

# Run 46: only the lines changed since run 44 (#437's 80f6649d: the wait call asks for nothing; #436: a line break, no code).
STARTS = {
    "a": {"edits": [WAIT_ASKS_FOR_A_RETURN],
          "proofs": [("#437 a wait call after an arrival asks for a return again: the one still leaving, once put away, "
                      "is brought back by an earlier contact", LEAVING, "FAIL", r".")]},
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
