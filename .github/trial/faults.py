# Not counted: the full run of #445 (the kit command) with #443 and #448 taken in. Paper jobs 1 to 4 each run the starts of
# their `run` below, after their counted pass: 7 starts and 10 faults in all, at most two starts (12 minutes each) in a job.
# Run 1 and 2: #445's three starts (no home; the whole inventory as the home; owner step skipped with giving twice).
# Run 3 and 4: #445's two starts of the review (no refusal while eating; a failed undo only suppressed, as `run` does it).
# Run 2 and 3: #443's two join starts. All other starts are kept with run 0: not run here.
# Not shown by any check: dressing after STOPPED (the checks call giveKit, not the command), so there is no start for it.
# Usage: python3 faults.py <spikes/body-paper> <output folder> <counted spike-results.tsv>   (--check: only that every edit
# fits once; the environment variable TRIAL_RUN names the Paper job, and only the starts of that run are made)
import os, re, shutil, subprocess, sys
from pathlib import Path

# A row that is there only when a stand-in player was asked something untaught outside any check (#391).
OUTSIDE_ROW = "stand_in_untaught_calls_outside_a_check"

CORE = "../../core/src/main/java/dev/hallonia/spike/core/"
BODY = CORE + "BodyPresence.java"
RETURN = "demo_return_with_a_refused_health_steers_the_new_body"
AWAY = "put_away_while_a_return_that_threw_is_tried_again"
JOIN_LOG = "demo_join_whose_log_throws_is_logged_and_the_companion_stays"
JOIN = "demo_join_that_throws_is_contained"
LOGOUT = "log_out_with_a_body_that_will_not_go_makes_no_second_body_at_the_login"
SEQUENCE = "fresh_after_a_return_that_threw_while_put_away_brings_one_body_and_the_pack_once"
COME = "come_after_put_away_with_a_body_that_cannot_be_bound_and_one_that_refuses_its_health"

HEALTH_LINE = ("        contained(\"the new body stands, but setting its health\",\n"
               "                () -> made.setHealth(keptHealth.startingHealth(made.greatestHealth())));\n")
BINDING_LEFT_OUT = (BODY, HEALTH_LINE,
                    "        try {\n"
                    "            made.setHealth(keptHealth.startingHealth(made.greatestHealth()));\n"
                    "        } catch (RuntimeException refused) {\n"
                    "            body = made;\n"
                    "            return;\n"
                    "        }\n")
HEALTH_NOT_CONTAINED = (BODY, HEALTH_LINE,
                        "        made.setHealth(keptHealth.startingHealth(made.greatestHealth()));\n")
ROLL_BACK_LEFT_OUT = (BODY, "            rollBack(made, unbound);\n", "")
REMOVAL_FAILS = (CORE + "BodyPresence.java", "        undo.run(this::takeOutTheLeftOver);\n",
                 "        undo.run(() -> {\n"
                 "            throw new IllegalStateException(\"staged: it does not go out\");\n"
                 "        });\n")
LEFT_OVER_STAYS = (BODY, "            takeOutTheLeftOver();\n            return true;\n", "            return true;\n")
RAISED_EACH_TIME = (CORE + "Resurrection.java",
                    "            causes.tell(threw, \"the return threw again, for another cause: \", say);\n"
                    "            return Optional.empty();\n",
                    "            throw threw;\n")
NOT_DRESSED_AGAIN = (BODY, "        if (toDressAgain == body && undressed == body) {\n", "        if (false) {\n")
LETTING_GO_NOT_CONTAINED = (BODY, "        contained(\"as it died, letting go\", () -> changes.lettingGo(body));\n",
                            "        changes.lettingGo(body);\n")


# Each expectation that fails adds "<what>: <found>, not <expected>" to the detail, in the order the check asks them.
ALIVE = r"bodies of theirs alive {}: 1, not 0"
STAYS_THROUGHOUT = ("^wrong: " + ALIVE.format("after the first try") + "; " + ALIVE.format("once put away") + "; "
                    + ALIVE.format("on its own tick 1 after the come"))

LEAVING = "back_when_ai_app_talks_while_still_leaving_brings_nothing"
LOOP = CORE + "loop/Loop.java"
WAIT_ASKS_FOR_A_RETURN = (LOOP,
                          "            // The arrival was counted, and asked for a return, by heardFrom; this only moves the time on.\n"
                          "            lastContactNanos = contactNanos.getAsLong();\n",
                          "            heard();\n")


MAIN = "src/main/java/dev/hallonia/spike/paper/"
KIT = MAIN + "CompanionPack.java"
PACK_ROW = "kit_keeps_what_is_worn_and_gives_it_to_a_free_slot_of_the_pack"
OWNER_ROW = "kit_keeps_what_is_worn_and_gives_it_to_the_owner_when_the_pack_is_full"
GROUND_ROW = "kit_keeps_what_is_worn_and_gives_it_to_the_ground_when_the_owner_is_full_too"
# No home for the old item at all: it is overwritten by the kit piece.
NO_HOME = (KIT, "                    List<Moved> homes = findHome(worn, old.clone(), owner, say);\n",
           "                    List<Moved> homes = List.of(new Moved(old.clone(), Where.PACK, worn.label));\n")
# The home is any of the 45 slots, the worn row among them, as addItem on the whole inventory reached them.
WHOLE_INVENTORY = (MAIN + "PackStore.java", "return new PackStore(pack.getInventory(), CompanionPack.STORAGE_SLOTS);",
                   "return new PackStore(pack.getInventory(), 45);")
# What found no room in the pack is counted as put there: nothing goes to the owner or the ground.
OWNER_STEP_SKIPPED = (KIT, "        ItemStack left = old.asQuantity(noRoom[0]);\n",
                      "        ItemStack left = old.asQuantity(noRoom[0]);\n        if (left.getAmount() > 0) {\n"
                      "            moved.add(new Moved(left, Where.PACK, worn.label));\n            return moved;\n        }\n")
# What the pack took is also given to the owner: it is in two places.
GIVEN_TWICE = (KIT, "        if (noRoom[0] == 0) {\n            return moved;\n        }\n",
               "        if (noRoom[0] == 0) {\n            GiveToOwner.give(owner, old.clone(), say);\n"
               "            return moved;\n        }\n")
# What the check prints (CompanionPack and KitChecks at the head): the old pieces by place, each on its own.
NOWHERE = (r"the old pieces in the pack \{\}, with the owner \{\}, new on the ground beside the owner \{\}, "
           r"new at the body \{\}")
SNOWBALLS_LOST = r"after \{(?![^}]*snowball)[^}]*\}; expected \{[^}]*snowball=16\}"
IN_TWO_PLACES = (r"the old pieces in the pack \{[^}]*diamond_chestplate=1[^}]*\}, with the owner \{[^}]*"
                 r"diamond_chestplate=1")
EATING_ROW = "kit_while_the_companion_eats_is_refused_before_anything_moves_and_works_after"
UNDO_PACK_ROW = "kit_stops_when_a_pack_write_and_its_undo_both_throw"
UNDO_OWNER_ROW = "kit_stops_when_the_owners_inventory_and_its_undo_throw_the_same_object"
# The kit goes on while the meal is in the companion's hand.
NO_REFUSAL_WHILE_EATING = (MAIN + "CompanionCommand.java", "                    if (companion.isEating()) {\n",
                           "                    if (false) {\n")
# A failed undo is only added as suppressed, as GiveBack.run does: one exception object for both throws IAE out of it,
# and no UndoFailed is thrown, so the pack and the owner side take the undo for done and go on after a partial write.
UNDO_ONLY_SUPPRESSED = (CORE + "GiveBack.java", "                throw new UndoFailed(first, second);\n",
                        "                first.addSuppressed(second);\n")
# What the checks print (KitChecks and PutAwayChecks at the head).
EATING_REFUSAL_LOST = (r"the lines after kit in the meal: \[.*\], not \[\S+ is eating; try again when they have"
                       r" finished\.\]")
NOT_THE_STOP_LINE = r"the line (?!\S+ does not have all of the kit on: the command stopped at Main hand)"
SNOWBALLS_DROPPED = r"dropped \{[^}]*snowball=8"
KEPT = "record_kept_values_are_measured_and_never_push_items_out"
STARTS = {
    "433a": {
        "run": 0,
        "edits": [BINDING_LEFT_OUT, ROLL_BACK_LEFT_OUT],
        "only": True,
        "proofs": [
            ("the binding is left out when the health throws", RETURN, "FAIL",
             r"^wrong: it is steered by the dead body's steering after death 1 / "),
            ("the roll-back is left out", AWAY, "FAIL", STAYS_THROUGHOUT),
        ],
    },
    "433b": {
        "run": 0,
        "edits": [HEALTH_NOT_CONTAINED, REMOVAL_FAILS, LEFT_OVER_STAYS],
        "only": True,
        "proofs": [
            ("the health's throw is not contained", RETURN, "FAIL",
             r"^wrong: no body of theirs stands there after death 1; the lines after death 1: \[Ranger was killed\.[^\]]*"
             r", Ranger has run into a problem and may not respond\.\], not \["),
            ("the body the roll-back could not remove is left standing", AWAY, "FAIL", STAYS_THROUGHOUT),
        ],
    },
    "433c": {
        "run": 0,
        "edits": [RAISED_EACH_TIME, NOT_DRESSED_AGAIN],
        "only": True,
        "proofs": [
            ("the owner is told of the trouble at each try", AWAY, "FAIL",
             r"^wrong: the lines from the come on: \[Ranger is dead\. Resurrection at your respawn point in 00:01, Ranger has run"
             r" into a problem and may not respond\., Ranger is resurrected now at your respawn point\.\], not \[[^\]]*\];"
             r" times its owner was told of the trouble: 2, not 1"),
            ("a body that could not be dressed stays bare", RETURN, "FAIL",
             r"^wrong: what it wears on its head after death 2: AIR, not IRON_HELMET / "),
        ],
    },
    "433d": {
        "run": 0,
        "edits": [REMOVAL_FAILS, LETTING_GO_NOT_CONTAINED],
        "only": True,
        "proofs": [
            # The " / " ends what was wrong: nothing alive once put away, nor on its first own tick after the come.
            ("control: what the roll-back could not remove is out once put away", AWAY, "FAIL",
             r"^wrong: bodies of theirs alive after the first try: 1, not 0 / ; 2 bodies made, 0 alive;"
             r" the loop told \[made, isPutAway, cameBack\];"),
            ("a letting go that throws skips the killed line", RETURN, "FAIL",
             r"^wrong: the lines after death 2: \[Ranger has run into a problem and may not respond\., Ranger is resurrected now"
             r" at your respawn point\.\], not \[Ranger was killed\."),
        ],
    },
    "445a": {
        "run": 1,
        "edits": [NO_HOME],
        "proofs": [("no home: the old items are overwritten", row, "FAIL", NOWHERE)
                   for row in (PACK_ROW, OWNER_ROW, GROUND_ROW)],
    },
    "445b": {
        "run": 1,
        "edits": [WHOLE_INVENTORY],
        "proofs": [("the home is the whole inventory: the hand's own partial stack takes the other hand's snowballs"
                    " and the kit piece then overwrites them", row, "FAIL", SNOWBALLS_LOST)
                   for row in (PACK_ROW, OWNER_ROW, GROUND_ROW)],
    },
    "445c": {
        "run": 2,
        "edits": [OWNER_STEP_SKIPPED, GIVEN_TWICE],
        "proofs": [
            ("what the pack took is given to the owner too", PACK_ROW, "FAIL", IN_TWO_PLACES),
            ("no owner step: what the full pack could not take is lost", OWNER_ROW, "FAIL", NOWHERE),
            ("no owner step: what the full pack could not take is lost (ground case)", GROUND_ROW, "FAIL", NOWHERE),
        ],
    },
    "445d": {
        "run": 3,
        "edits": [NO_REFUSAL_WHILE_EATING],
        "proofs": [("no refusal while eating: the kit goes on in the meal and the command's answer is not the refusal",
                    EATING_ROW, "FAIL", EATING_REFUSAL_LOST)],
    },
    "445e": {
        "run": 4,
        "edits": [UNDO_ONLY_SUPPRESSED],
        "proofs": [
            ("a failed undo that is only suppressed: one object for both throws and the pack goes on after the"
             " partial write", UNDO_PACK_ROW, "FAIL", NOT_THE_STOP_LINE),
            ("the same on the owner's side: the snowballs are dropped after a partial write", UNDO_OWNER_ROW, "FAIL",
             SNOWBALLS_DROPPED),
        ],
    },
    "442a": {
        "run": 0,
        "edits": [ROLL_BACK_LEFT_OUT],
        "proofs": [("no roll-back on the road of come: the body it could not be bound to stays", COME,
                    "FAIL", r"the body it could not be bound to is still there")],
    },
    "442b": {
        "run": 0,
        "edits": [HEALTH_NOT_CONTAINED],
        "proofs": [("the health's throw is not contained on the road of come: the body stands unbound, another is made",
                    COME, "FAIL", r"bodies made, the first that threw included: 4, not 3")],
    },
    "442c": {
        "run": 2,
        "edits": [(BODY, "        contained(\"the new body stands, but logging it\", () -> say.accept(\"body spawned\"));\n",
                   "        say.accept(\"body spawned\");\n")],
        "proofs": [("the log's throw is not contained: a join whose log throws ends", JOIN_LOG, "FAIL",
                    r"the companion is not the player's")],
    },
    "442d": {
        "run": 3,
        "edits": [(CORE + "CompanionSession.java",
                   "            report(doing + \" threw; the companion is taken out\", trouble);\n"
                   "            takeOut(id, SessionListener.Ended.LEFT);\n",
                   "            report(doing + \" threw; the companion is taken out\", trouble);\n")],
        "proofs": [("a join that cannot be completed leaves its companion", JOIN, "FAIL", r"a companion is left")],
    },
    "436a": {
        "run": 0,
        "edits": [WAIT_ASKS_FOR_A_RETURN],
        "proofs": [("#437 a wait call after an arrival asks for a return again: the one still leaving, once put away, "
                    "is brought back by an earlier contact", LEAVING, "FAIL", r".")],
    },
    "440a": {
        "run": 0,
        "edits": [
            # The kept copy of a stack is the stack itself: a stack changed in place looks unchanged and is not written again.
            (MAIN + "ItemBytes.java", "ItemStack::clone, ItemStack::equals", "item -> item, ItemStack::equals"),
            # The bytes that could not be read are left out of what a decode gives back: they are lost at the next write.
            (MAIN + "PlayerRecord.java", "return new Items(slots, beside, unread);",
             "return new Items(slots, beside, List.of());"),
            # A container that is there is taken for a new one when it holds none of our keys.
            (MAIN + "PlayerRecord.java", "CompanionRecord.Written written = there ? record.replace(store) : record.write(store);",
             "CompanionRecord.Written written = record.write(store);"),
        ],
        "only": True,
        "proofs": [
            ("a stack changed in place is not written again", "record_items_go_round", "FAIL",
             r"differing slots: \[5: OAK_LOG became OAK_LOG x37\];"),
            ("the unread bytes are lost", "record_newer_item_is_kept_as_bytes", "FAIL",
             r"pack whole true, unread 0 \(two from slots, one from beside; bytes of air (?:throw|decode to nothing)\)"
             r" kept as the same bytes false"),
            ("a container that is there and unreadable is written over", "record_container_that_is_there_and_unreadable_is_refused",
             "FAIL", r"empty container there: refused false, left empty false; one with only a key of a newer version there:"
             r" refused false, left as it was false"),
        ],
    },
    "440b": {
        "run": 0,
        "edits": [
            # What a newer version keeps is measured as nothing: the excess is not said.
            (MAIN + "PlayerRecord.java",
             "return Math.max(0L, (long) box.serializeToBytes().length - ours.serializeToBytes().length);", "return 0L;"),
        ],
        "only": True,
        "proofs": [
            ("the excess of the kept content is not said", KEPT, "FAIL",
             r"two 600000-byte arrays: 0 left out, 0 still over, pack whole, key kept"),
        ],
    },
    "440c": {
        "run": 0,
        "edits": [
            # What a newer version keeps counts when items are trimmed: it pushes the player's own items out.
            (CORE + "CompanionRecord.java", "RecordBound.slotsToGiveBack(this, RecordBound.BYTES, RecordBound.FIXED,",
             "RecordBound.slotsToGiveBack(this, RecordBound.BYTES, RecordBound.FIXED + store.bytesOutside(KNOWN_KEYS),"),
        ],
        "only": True,
        "proofs": [
            ("the kept content pushes the items out", KEPT, "FAIL",
             r"two 600000-byte arrays: 2 left out, \d+ still over, measured, pack not whole, key kept"),
        ],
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
