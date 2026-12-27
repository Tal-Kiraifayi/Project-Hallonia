# Not counted: the rehearsal of #446 (the record's shadow, step 3 of #434). Paper job 1 runs the starts below after its
# counted pass: 3 starts, 12 edits for the 13 checks (the two quit checks share one), 12 minutes each at most.
# What may fail together is kept apart: a start holds only edits that cannot make one check fail for two causes.
# Usage: python3 faults.py <spikes/body-paper> <output folder> <counted spike-results.tsv>   (--check: only that every edit
# fits once; the environment variable TRIAL_RUN names the Paper job, and only the starts of that run are made)
import os, re, shutil, subprocess, sys
from pathlib import Path

# A row that is there only when a stand-in player was asked something untaught outside any check (#391).
OUTSIDE_ROW = "stand_in_untaught_calls_outside_a_check"

MAIN = "src/main/java/dev/hallonia/spike/paper/"
CORE = "../../core/src/main/java/dev/hallonia/spike/core/"
MODE = MAIN + "DemoMode.java"
WRITE_LINE = "            shadowOf(ownerId).write(player, companion);\n"

# Nothing is tidied at a quit: the tidying the click queued runs after it and moves what the shadow has as it was.
NO_TIDY_AT_QUIT = (MAIN + "DemoCompanion.java", "    void settlesForTheRecord() {\n        TickParts parts = new TickParts();\n",
                   "    void settlesForTheRecord() {\n        if (true) {\n            return;\n        }\n"
                   "        TickParts parts = new TickParts();\n")
# Nothing is written while the player is anywhere but in the End.
NOT_OUT_OF_THE_END = (MODE, WRITE_LINE,
                      "            if (player.getWorld().getEnvironment() != org.bukkit.World.Environment.THE_END) {\n"
                      "                return;\n            }\n" + WRITE_LINE)
# Nothing is written while the owner's inventory has no free slot.
NOT_WITH_A_FULL_INVENTORY = (MODE, WRITE_LINE,
                             "            if (player.getInventory().firstEmpty() == -1) {\n                return;\n            }\n"
                             + WRITE_LINE)
# Nothing is written while the owner has 63 cobblestones.
NOT_WITH_63_COBBLESTONE = (MODE, WRITE_LINE,
                           "            if (player.getInventory().contains(org.bukkit.Material.COBBLESTONE, 63)) {\n"
                           "                return;\n            }\n" + WRITE_LINE)
# The base moves before the write: a write that threw is never tried again.
BASE_BEFORE_THE_WRITE = (CORE + "RecordShadow.java", "        long began = clock.getAsLong();\n",
                         "        base = now;\n        long began = clock.getAsLong();\n")
# The piece in the hand is not written beside the pack.
NO_PIECE_IN_HAND = (MAIN + "ShadowRecord.java", "        ItemStack inHand = companion.mealInHand();\n",
                    "        ItemStack inHand = null;\n")
# The pack's last write at a quit is left out.
NO_WRITE_AT_QUIT = (MODE, "        recordNow(ownerId);\n        ShadowRecord shadow = shadows.remove(ownerId);\n",
                    "        ShadowRecord shadow = shadows.remove(ownerId);\n")
# The write after a start to leave is left out.
NO_WRITE_AT_LEAVING = (MODE, "        // Beginning to leave tidies the pack and gives the owner an item, outside the tick.\n        recordNow(ownerId);\n",
                       "        // Beginning to leave tidies the pack and gives the owner an item, outside the tick.\n")
# The slot changes of the owner's inventory write nothing.
NO_WRITE_AT_SLOT_CHANGE = (MAIN + "PackRecordEvents.java",
                           "    public void onSlotChange(PlayerInventorySlotChangeEvent event) {\n"
                           "        writeIfItsPackIsOpen(event.getPlayer());\n",
                           "    public void onSlotChange(PlayerInventorySlotChangeEvent event) {\n")
# The door lets in whatever would make the record larger.
DOOR_ALWAYS_OPEN = (CORE + "RecordBound.java", "        return measured && after <= bound;\n", "        return true;\n")
# A stack of over 5000 bytes is left out of the record, as the cut once left it out.
CUT_OVER_5000 = (CORE + "CompanionRecord.java", "            if (!RecordBound.storable(entry.getValue())) {\n",
                 "            if (!RecordBound.storable(entry.getValue()) || entry.getValue().length > 5000) {\n")
# The pack is taken for changed at every look.
ALWAYS_CHANGED = (CORE + "RecordShadow.java", "        if (base != null && base.equals(now.without(leftOut))) {\n",
                  "        if (false) {\n")

WAITING = "timed out: step {} of {}; wrong so far \\[\\]"
STARTS = {
    "446a": {
        "run": 1,
        "edits": [NO_TIDY_AT_QUIT, NOT_OUT_OF_THE_END, NOT_WITH_A_FULL_INVENTORY, BASE_BEFORE_THE_WRITE,
                  CUT_OVER_5000],
        "proofs": [
            ("no tidying at the quit: the shadow is not the pack in memory", "record_click_then_quit_in_the_same_tick",
             "FAIL", r"the shadow is not the pack in memory: \{"),
            ("nothing written outside the End", "record_outlives_a_change_of_world", "FAIL", WAITING.format(5, 9)),
            ("nothing written with a full inventory: no room", "record_shift_click_with_no_room", "FAIL",
             WAITING.format(1, 11)),
            ("nothing written with a full inventory: room for one", "record_shift_click_with_room_for_one", "FAIL",
             WAITING.format(1, 11)),
            ("the base moves before the write that threw", "record_write_that_throws_is_only_logged", "FAIL",
             WAITING.format(7, 9)),
            ("a stack of over 5000 bytes is cut out of the record", "record_over_the_bound_is_whole", "FAIL",
             WAITING.format(3, 8)),
        ],
    },
    "446b": {
        "run": 1,
        "edits": [NOT_WITH_63_COBBLESTONE, NO_WRITE_AT_SLOT_CHANGE, NO_WRITE_AT_QUIT, NO_WRITE_AT_LEAVING,
                  DOOR_ALWAYS_OPEN, ALWAYS_CHANGED],
        "proofs": [
            ("nothing written with 63 cobblestones: room for one", "record_shift_click_with_room_for_one", "FAIL",
             WAITING.format(1, 11)),
            ("the owner's slot changes write nothing", "record_after_each_click", "FAIL",
             r"number key swap with both slots full, saved in the round: "),
            ("no write at the quit", "record_at_a_quit", "FAIL",
             r"the shadow is not the pack in memory after the quit"),
            ("no write at the quit, seen by the connections", "record_at_a_quit_seen_by_the_connections", "FAIL",
             r"the shadow is not the pack in memory after the quit"),
            ("no write as it starts to leave", "record_while_leaving_and_put_away", "FAIL", r"IRON_SWORD twice"),
            ("a door that takes all", "record_too_heavy_is_not_taken", "FAIL", r"the heavy item went into the pack"),
            ("the pack is taken for changed at every look", "record_write_time", "FAIL",
             r"^\d+ writes in 20 ticks with nothing changed"),
        ],
    },
    "446c": {
        "run": 1,
        "edits": [NO_PIECE_IN_HAND],
        "proofs": [("the piece in the hand is not written beside the pack", "record_follows_work_and_meals", "FAIL",
                    WAITING.format(11, 12))],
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

    run = int(os.environ.get("TRIAL_RUN", "0"))
    for name, start in STARTS.items():
        if start["run"] == run and not one_start(root, out, name, start, counted, say):
            break


if __name__ == "__main__":
    main()
