# Not counted: the full run of #452 (issue 450: every item move has an undo; if the move and its undo both fail, the
# companion stops moving items). Paper jobs 1 to 5 each run the starts of their `run` below, after their counted pass:
# 10 starts, at most two (12 minutes each) in a job. Each start puts in faults against one rule of the change, and its
# proofs name the check that must fail and the pattern its detail must match (read from that check's own verdict).
# Usage: python3 faults.py <spikes/body-paper> <output folder> <counted spike-results.tsv>   (--check: only that every edit
# fits once; the environment variable TRIAL_RUN names the Paper job, and only the starts of that run are made)
import os, re, shutil, subprocess, sys
from pathlib import Path

# A row that is there only when a stand-in player was asked something untaught outside any check (#391).
OUTSIDE_ROW = "stand_in_untaught_calls_outside_a_check"

CORE = "../../core/src/main/java/dev/hallonia/spike/core/"
MAIN = "src/main/java/dev/hallonia/spike/paper/"

# The checks of issue 450 that the starts must break, by id.
UNDO_SAME_OBJECT = "pickup_whose_pack_write_and_undo_throw_one_object_says_the_undo_failed"
PLANTING = "planting_whose_block_throws_leaves_the_sapling_in_the_pack_only"
FURNACE = "smelt_fuel_and_take_back_that_throw_leave_each_item_in_one_place"
HAND_OUT = "hand_out_whose_slot_write_takes_effect_and_throws_gives_nothing_out"
TWO_PARTS = "request_hand_over_of_two_parts_whose_second_write_throws_puts_both_back"
MARKER_IN_DOUBT = "pack_screen_marker_click_with_items_in_doubt_wears_nothing"
GIVE_IN_DOUBT = "giving_to_the_owner_with_items_in_doubt_drops_nothing_and_gives_it_back"
STOP_THE_WORK = "items_in_doubt_end_the_job_in_hand_refuse_the_next_and_tell_the_owner_once"
FRESH = "fresh_ends_items_in_doubt_and_keeps_the_pack"

STARTS = {
    "450a": {
        "run": 1,
        # The undo's failure is let go: the move's own throw goes out, and nothing is in doubt.
        "edits": [(CORE + "GiveBack.java", "                throw new UndoFailed(first, second);\n",
                   "                throw first;\n")],
        "proofs": [("a move whose undo throws too is not told apart from one that was undone", UNDO_SAME_OBJECT, "FAIL",
                    r"^the undo's failure went out, with the one object: false \(writes \d+\); logs on the ground 5 \(wanted 5\)")],
    },
    "450b": {
        "run": 1,
        # Every undone move is taken for one whose undo failed: doubt comes although the undo worked.
        "edits": [(CORE + "ItemMoves.java", "        run(what, () -> GiveBack.run(move, undo));\n",
                   "        run(what, () -> GiveBack.run(move, () -> {\n"
                   "            undo.run();\n"
                   "            throw new IllegalStateException(\"staged: the undo worked\");\n"
                   "        }));\n")],
        "proofs": [("doubt comes with an undo that worked: the first planting ends in the undo's failure, the second is refused",
                    PLANTING, "FAIL",
                    r"^the error went out: false; saplings in the pack 8 \(wanted 8\), the spot AIR \(wanted air\);"
                    r" planted again: 8 \(wanted 7\)")],
    },
    "450c": {
        "run": 2,
        # Nothing of ours moves in doubt: the gate of the moves, and the two guards before it, are taken out.
        "edits": [
            (CORE + "ItemMoves.java",
             "        if (inDoubt) {\n"
             "            throw new IllegalStateException(\"items are in doubt, so this is not moved: \" + what);\n"
             "        }\n", ""),
            (MAIN + "PackScreens.java", "        if (from.before() == null || pack.moves().inDoubt()) {\n",
             "        if (from.before() == null) {\n"),
            (MAIN + "GiveToOwner.java",
             "        if (moves.inDoubt()) {\n            return new Given(Place.KEPT, List.of(item), 0);\n        }\n", ""),
        ],
        "proofs": [
            ("a helmet is worn by a click with items in doubt", MARKER_IN_DOUBT, "FAIL",
             r"^thrown null, cancelled true, the helmet slot holds its marker false, "),
            ("the owner is given logs with items in doubt", GIVE_IN_DOUBT, "FAIL",
             r"^with the owner 3, on the ground 0, given back 0 \(wanted 3\), said to be in the inventory 3, "
             r"the place INVENTORY$"),
        ],
    },
    "450d": {
        "run": 2,
        # The undo of a furnace leaves the fuel slot as the failed move left it.
        "edits": [(MAIN + "SmeltErrand.java",
                   "                ItemPlaces.place(\"the furnace's fuel\", slots::getFuel, slots::setFuel),\n", "")],
        "proofs": [("the furnace's fuel slot is not put back", FURNACE, "FAIL",
                    r"^decided true; fuel: error out true, all as it was false;")],
    },
    "450e": {
        "run": 3,
        # The undo of a planting leaves the block as the failed move left it.
        "edits": [(MAIN + "Planting.java",
                   "        }, worker.pack().asItIs().and(new PutBack(List.of(new PutBack.Place<BlockData>(\"the ground it grows on\",\n"
                   "                spot.getBlockData(), spot::getBlockData, spot::setBlockData, BlockData::equals)))));\n",
                   "        }, worker.pack().asItIs());\n")],
        "proofs": [("the block is not put back: the sapling stands and is in the pack as well", PLANTING, "FAIL",
                    r"^the error went out: true; saplings in the pack 8 \(wanted 8\), the spot OAK_SAPLING \(wanted air\);")],
    },
    "450f": {
        "run": 3,
        # The undo of a hand-out from a worn slot does nothing.
        "edits": [(MAIN + "CompanionPack.java",
                   "                () -> inventory.setItem(wornSlot, emptyMarker(Worn.at(wornSlot))), asItIs());\n",
                   "                () -> inventory.setItem(wornSlot, emptyMarker(Worn.at(wornSlot))), () -> { });\n")],
        "proofs": [("the worn slot is not put back: the 8 are in neither the slot nor given", HAND_OUT, "FAIL",
                    r"^the error went out: true; in the slot 0 \(wanted 8\), given 0 \(wanted 0\); with a slot that works given 0 \(wanted 8\)")],
    },
    "450g": {
        "run": 4,
        # The undo of a hand-over from the trade screen leaves the trade slots as the failed move left them.
        "edits": [(MAIN + "RequestMenu.java",
                   "                ItemPlaces.slots(\"the trade screen\", tradeSlots, RequestList.HAND_OVER_SLOTS));\n",
                   "                new dev.hallonia.spike.core.PutBack(java.util.List.of()));\n")],
        "proofs": [("the trade slots are not put back: the first part is in both places", TWO_PARTS, "FAIL",
                    r"^the error went out: true \(writes \d+\); trade slots as they were: false; pack as it was: true$")],
    },
    "450h": {
        "run": 4,
        # The owner is told of the doubt twice at once.
        "edits": [(MAIN + "DemoCompanion.java",
                   "        new TickParts().run(() -> say(whatIsWhere));\n        refusesToMoveItems();\n",
                   "        new TickParts().run(() -> say(whatIsWhere));\n        refusesToMoveItems();\n"
                   "        refusesToMoveItems();\n")],
        "proofs": [("the owner's line comes twice as the doubt comes", STOP_THE_WORK, "FAIL",
                    r"the owner heard at once \[[^\]]*\], that line in all [4-9] times \(wanted 3\)")],
    },
    "450i": {
        "run": 5,
        # The AI app's order, like the typed one, is weighed with items in doubt: no refusal is made.
        "edits": [(MAIN + "DemoCompanion.java",
                   "        return refusesToMoveItems() ? Optional.of(WorkOutcome.of(Outcome.REFUSED_ITEMS_IN_DOUBT))\n"
                   "                : work.schedule(newErrand);\n",
                   "        return work.schedule(newErrand);\n")],
        "proofs": [("a job is taken on with items in doubt", STOP_THE_WORK, "FAIL",
                    r"a job and a hand-over refused false;")],
    },
    "450j": {
        "run": 5,
        # Fresh takes the old pack itself, and so the doubt, as a replacement does.
        "edits": [(MAIN + "DemoCompanion.java",
                   "        parts.run(() -> PackHandOver.retire(old.pack, this::say));\n",
                   "        if (old.pack.moves().inDoubt()) {\n"
                   "            pack = old.pack;\n"
                   "            meal = new Meal(pack, hunger, this::say, name, owner::tell);\n"
                   "        } else {\n"
                   "            parts.run(() -> PackHandOver.retire(old.pack, this::say));\n"
                   "        }\n")],
        "proofs": [("the doubt goes on in the fresh companion: it takes no job", FRESH, "FAIL",
                    r"the fresh one takes no job")],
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
        workflow_loads()
        print("every edit fits once; the workflow loads with env.BASELINE, env.RELOAD_COMMIT and jobs")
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
