# Trial run 9, not counted: Paper starts with faults made on purpose, to see each new check fail for its own reason.
# Usage: python3 faults.py <spikes/body-paper> <output folder> <counted spike-results.tsv>   (--check: only that every edit fits)
import re, shutil, subprocess, sys
from pathlib import Path

MAIN = "src/main/java/dev/hallonia/spike/paper/"
HEAD = "src/headless/java/dev/hallonia/spike/paper/"

# A row that is there only when a stand-in player was asked something untaught outside any check (#391).
OUTSIDE_ROW = "stand_in_untaught_calls_outside_a_check"

# Each start: edits (file, exact old text found once, new text) and proofs (name, check, wanted verdict, pattern in its detail).
# A check with two lines to prove has one of them changed in each start, so that each line is proved by itself.
STARTS = {
    "a": {
        "edits": [
            (MAIN + "DemoCompanion.java", "        if (!presence.tick()) {",
             "        if (work.hasErrand() && waitsUnloaded()) { work.work(); }\n        if (!presence.tick()) {"),
            (MAIN + "Walker.java", "float friction = below.getType().getSlipperiness();", "float friction = 0.6F;"),
            # The expectation is made wrong, not the scene: the body is pushed by the game as in the counted pass.
            (HEAD + "MovementChecks.java", "private static final double HIT_STRENGTH = 0.4;",
             "private static final double HIT_STRENGTH = 0.5;"),
            (MAIN + "ThroughLeaves.java", "\n                {stepX, edge}, {stepX, -edge}, {edge, stepZ}, {-edge, stepZ}}) {", "}) {"),
            (MAIN + "RequestScreens.java", "                player.closeInventory();\n                if (errand", "                if (errand"),
            (MAIN + "CraftErrand.java", '"they cannot get to the crafting table"', '"they cannot reach the crafting table"'),
            (MAIN + "SmeltErrand.java", '"they hold nothing that smelts into it ("', '"they hold nothing to smelt into it ("'),
            (HEAD + "DemoChecks.java", "            stone.setType(Material.STONE);\n            return stone;",
             "            stone.setType(Material.STONE);\n            faultStone = stone;\n"
             '            throw new IllegalStateException("fault: thrown with the stone set, " + stone.getType());'),
            (HEAD + "DemoChecks.java", "        final Block conjureStone(", "        private Block faultStone;\n\n        final Block conjureStone("),
            (HEAD + "DemoChecks.java", "        public final void onThrow(Arena arena) {\n            leaveNothing();\n",
             "        public final void onThrow(Arena arena) {\n            leaveNothing();\n"
             '            throw new IllegalStateException("fault: after the clean-up there is " + faultStone.getType());\n'),
        ],
        "proofs": [
            ("#382", "demo_errand_stops_while_its_body_is_away_and_goes_on_when_it_is_back", "FAIL",
             r"the errand is not in hand.*the furnace is gone"),
            ("#384 slide", "slide_after_walking_matches_the_rule", "FAIL", r"^ice: speed at the stop .*: false; stone: .*: true; ice slid"),
            ("#384 push", "knockback_from_one_hit_matches_the_rule", "FAIL",
             r"^pushed [\d.]+ blocks along -X, the rule at 0\.5 gives [\d.]+ \(within [\d.]+ asked\): false; sideways [^:]*: true;"
             r" moved [^:]*: true; damage [^:]*: true; armour [^:]*: true;"),
            ("#387", "gather_breaks_a_leaf_only_the_body_side_meets", "FAIL",
             r"^body and drop put in place: true.* the leaf its side meets at (-?\d+ \d+ -?\d+) is.* / gave up on a drop: more than 80"
             r" ticks spent on it, walking round: false;[^/]*pressed against: [^/]*OAK_LEAVES at \1(?!\d)"),
            ("#389", "loop_request_screen_order_as_typed", "FAIL", r"screens closed: by the screen's order only"),
            ("#386 table", "craft_and_smelt_no_way_to_the_workplace", "FAIL", r"cannot reach the crafting table.*cannot get to the furnace"),
            ("#386 nothing to smelt", "smelt_nothing_to_smelt_and_fuel_already_in", "FAIL",
             r"hold nothing to smelt into it.*fuel used: none of their own"),
            ("#381 far", "demo_join_search_takes_no_place_beyond_16_blocks_of_the_owner", "ERROR",
             r"thrown with the stone set, STONE.*after the clean-up there is AIR"),
            ("#381 near", "demo_join_search_finds_the_only_place_16_columns_ahead_and_1_across", "ERROR",
             r"thrown with the stone set, STONE.*after the clean-up there is AIR"),
        ],
    },
    "b": {
        "edits": [
            (MAIN + "Fight.java", "        if (!inReach && mayCloseIn) {", "        if (false) {"),
            (MAIN + "SmeltErrand.java", '"they cannot get to the furnace"', '"they cannot reach the furnace"'),
            (MAIN + "SmeltErrand.java", '"none of their own"', '"none"'),
            # The answer stays false, so nothing else changes: only that nobody taught it.
            (HEAD + "StandInPlayer.java", 'case "isSleeping", "isDead":', 'case "isSleeping":'),
        ],
        "proofs": [
            ("#383", "demo_fight_walks_to_a_mob_that_walks_in", "FAIL", r"^noticed \d+ ticks .* asked\): true; the companion -?0\.\d\d blocks nearer by its first strike, at least [\d.]+"
             r" asked: false; the zombie [\d.]+ blocks nearer, at least [\d.]+ asked: true; \d+ ticks .*: false$"),
            ("#386 furnace", "craft_and_smelt_no_way_to_the_workplace", "FAIL", r"cannot get to the crafting table.*cannot reach the furnace"),
            ("#386 fuel", "smelt_nothing_to_smelt_and_fuel_already_in", "FAIL",
             r"hold nothing that smelts into it.*fuel used: none\b(?! of)"),
            ("#391 in a check", "loop_order_while_dead_in_return", "ERROR",
             r"^its stand-in player was not taught Entity\.isDead; the check's own verdict was pass: "),
            ("#391 outside", OUTSIDE_ROW, "ERROR", r"^Entity\.isDead$"),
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
    say(f"exit status {status} (a failure is expected)")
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
        told = judged.count(JUDGED[wanted].format(check))
        shown = (status != 0 and told == 1 and before == ("missing" if check == OUTSIDE_ROW else "PASS") and cells[1] == wanted
                 and re.search(pattern, cells[3], re.S))
        say(f"{what}: {'SHOWN' if shown else 'NOT SHOWN'}; {check}: {before} in the counted pass, {cells[1]} here"
            + ("" if shown else f"; the judge's line {told} time(s); detail: {cells[3][:1200]}"))
    proved = {check for _, check, _, _ in start["proofs"]}
    others = sorted(check for check in counted.keys() | now.keys()
                    if check not in proved and counted.get(check, ["", "missing"])[1] != now.get(check, ["", "missing"])[1])
    say(f"other verdicts that changed with these faults: {len(others)}")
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
