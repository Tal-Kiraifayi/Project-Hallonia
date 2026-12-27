# Not counted: two Paper starts for #437, slice 1b, after its review (2026-12-26). Each fault takes one rule out; the check named with it
# must fail for that. Start a: (1) Loop.heard: a contact makes no request, so the AI app's talking brings nobody back.
# Start b: (2) Loop.heard: with several put away the first is brought back, though a contact names nobody. (3) Loop.companionCameBack:
# the AI app is not told of the return.
# (1) and (3) both break the check of a return as it went and of the two same-tick checks, so they are in different starts; (2) only
# the check of two put away. A request made while the companion is still leaving cannot be shown by a server check: the session
# refuses a return that is not put away, so that guard (Loop.heard counts only the put away) is proved by the unit test
# LoopReturnTest.aContactWhileLeavingMakesNoRequestEvenForAGameThatAlwaysBringsBack. The same holds for a request not used up.
# Other checks may change too; the report lists them for reading.
# Usage: python3 faults.py <spikes/body-paper> <output folder> <counted spike-results.tsv>   (--check: only that every edit fits)
import re, shutil, subprocess, sys
from pathlib import Path

# A row that is there only when a stand-in player was asked something untaught outside any check (#391).
OUTSIDE_ROW = "stand_in_untaught_calls_outside_a_check"

PAPER = "src/main/java/dev/hallonia/spike/paper/"
CORE = "../../core/src/main/java/dev/hallonia/spike/core/"
DROP_REFUSED = "put_away_in_a_meal_with_the_drop_refused"
OWNER_THROWS = "put_away_in_a_meal_with_an_inventory_that_throws"
PACK_THROWS = "meal_kept_piece_is_in_one_place_though_the_pack_throws_half_way"
LEFT_OPEN = "put_away_request_screen_left_open_takes_nothing"

LOOP = CORE + "loop/Loop.java"
BACK = "back_when_ai_app_talks_comes_back_as_it_went"
LEAVING = "back_when_ai_app_talks_while_still_leaving_brings_nothing"
TWO = "back_when_ai_app_talks_with_two_put_away_brings_none"
COME_FIRST = "back_when_ai_app_talks_same_tick_come_then_contact_is_one_body"
CONTACT_FIRST = "back_when_ai_app_talks_same_tick_contact_then_come_is_one_body"

NO_REQUEST = (LOOP, "        if (putAway.size() == 1) {", "        if (false && putAway.size() == 1) {")
FIRST_OF_SEVERAL = (LOOP, "        if (putAway.size() == 1) {", "        if (!putAway.isEmpty()) {")
NOT_TOLD = (LOOP, "            taken.ifPresent(made -> queue(made, new EventDetail.Returned(), NOBODY));\n", "")

# Each start: edits (file, exact old text found once, new text) and proofs (name, check, wanted verdict, pattern in its detail).
# "only" is not set: a start has several faults; any other change is listed in the report. Expected there: in start b the
# check of a contact first (3), which also needs the AI app told.
STARTS = {
    "a": {"edits": [NO_REQUEST],
          "proofs": [("#437 (1) a contact makes no request: no return as it went", BACK, "FAIL",
                      r"three wait calls after the leave brought no event"),
                     ("#437 (1) no request: not brought back once put away", LEAVING, "FAIL",
                      r"the next contact did not bring it back"),
                     ("#437 (1) no request: the contact's request returns nothing", CONTACT_FIRST, "FAIL",
                      r"the contact's request did not return it")]},
    "b": {"edits": [FIRST_OF_SEVERAL, NOT_TOLD],
          "proofs": [("#437 (2) the first of two put away is brought back", TWO, "FAIL",
                      r"a contact brought one of them back"),
                     ("#437 (3) the AI app is not told after a return as it went", BACK, "FAIL",
                      r"three wait calls after the leave brought no event"),
                     ("#437 (3) the AI app is not told after come and a contact", COME_FIRST, "FAIL",
                      r"the AI app was not told")]},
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
