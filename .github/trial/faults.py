# Not counted: planted faults of the game's own limits for the owner, which are spawn protection, game mode and a
# look-alike screen (#511, branch feat/spawn-and-mode), and the red proofs of the normal start (#510).
# Usage: python3 faults.py <spikes/body-paper> <output folder> <counted spike-results.tsv>   (--check: only that every edit
# fits once; the environment variable TRIAL_RUN names the Paper job, and only the starts of that run are made)
#        python3 faults.py <spikes/body-paper> <output folder> --normal-start peaceful|operator|ai-port   (its red proofs)
import os, re, shutil, subprocess, sys
from pathlib import Path

# A row that is there only when a stand-in player was asked something untaught outside any check (#391).
OUTSIDE_ROW = "stand_in_untaught_calls_outside_a_check"

CORE = "../../core/src/main/java/dev/hallonia/spike/core/"

SMELT = "src/main/java/dev/hallonia/spike/paper/SmeltErrand.java"
SCREENS = "src/main/java/dev/hallonia/spike/paper/RequestScreens.java"
ARRIVAL = "../../core/src/main/java/dev/hallonia/spike/core/ArrivalAsk.java"

BREAKER = "src/main/java/dev/hallonia/spike/paper/BlockBreaker.java"
PLANTING = "src/main/java/dev/hallonia/spike/paper/Planting.java"
ASKED = "src/main/java/dev/hallonia/spike/paper/AskedPlaces.java"
TREE_HANDS = "src/main/java/dev/hallonia/spike/paper/TreeHands.java"
GATHER = "src/main/java/dev/hallonia/spike/paper/GatherWood.java"
PICKUP = "src/main/java/dev/hallonia/spike/paper/Pickup.java"
ONCE = CORE + "AskedOnce.java"
CROPS = "src/main/java/dev/hallonia/spike/paper/HarvestCrops.java"
LEAVES = "src/main/java/dev/hallonia/spike/paper/ThroughLeaves.java"
FELLING = "src/main/java/dev/hallonia/spike/paper/Felling.java"
NEARBY = "src/main/java/dev/hallonia/spike/paper/NearbyDrops.java"

SLEEP = "src/main/java/dev/hallonia/spike/paper/Sleep.java"
COMPANION = "src/main/java/dev/hallonia/spike/paper/DemoCompanion.java"

PROTECTION = CORE + "SpawnProtection.java"
BUILD_MODE = CORE + "BuildMode.java"
LIMITS = "src/main/java/dev/hallonia/spike/paper/GameLimits.java"
CRAFT = "src/main/java/dev/hallonia/spike/paper/CraftErrand.java"

ON_THE_WAY = CORE + "DoorsOnTheWay.java"
WAY_ROUND = CORE + "WayRound.java"
HAND_DOOR = "src/main/java/dev/hallonia/spike/paper/HandDoor.java"
WORLD_DOORS = "src/main/java/dev/hallonia/spike/paper/WorldDoors.java"
SERVER_DOORS = "src/main/java/dev/hallonia/spike/paper/CompanionDoors.java"
BLOCK_TERRAIN = "src/main/java/dev/hallonia/spike/paper/BlockTerrain.java"
STEERING = "src/main/java/dev/hallonia/spike/paper/FollowSteering.java"

# What the results say of a scene whose limit is not kept: the table is used, or the whole tree is cut.
TABLE_USED = r'in the pack 1 pickaxes, 0 planks, 0 sticks'
TREE_CUT = r'0 of 4 logs standing.*asked of the owner: 4 breaks'

# Planted faults of the game's own limits (#511), numbered on from those in the spike's README. Faults share a start
# only where no check meets two of them; d23 is alone, as it would hide the first fault of d21 and the first of d22.
# 'run' is the Paper job that makes the start.
CUBES = "src/main/java/dev/hallonia/spike/paper/CubeMobTouch.java"

STARTS = {
    'd21': {
        'run': 1,
        'edits': [
            (PROTECTION, "Math.abs(z - spawnZ)) <= radius;", "Math.abs(z - spawnZ)) < radius;"),
            (LIMITS, "if (rule == null || !rule.equals(ItemAdventurePredicate.itemAdventurePredicate(rule.predicates()))) {",
             "if (rule == null) {"),
            (SMELT, "if (!worker.owner().protectedPlaces().mayGoOnUsing(furnace.block())) {", "if (false) {"),
            (LIMITS, "covers(seed, DataComponentTypes.CAN_PLACE_ON, spot.getRelative(BlockFace.DOWN))",
             "covers(seed, DataComponentTypes.CAN_PLACE_ON, spot)"),
        ],
        'proofs': [
            ("The edge of the spawn's square is left out: the game's own rule", 'spawn_protection_answers_as_the_games_own_rule',
             'FAIL', r"9 of 49 columns protected, 25 expected; answers that differ from the game's: \[no operator at"
             r" [^\]]*the game says true.*as before: true"),
            ("The edge of the spawn's square is left out: a crafting table", 'crafting_table_in_spawn_protection_is_not_used',
             'FAIL', TABLE_USED),
            ("The edge of the spawn's square is left out: a tree", 'tree_in_spawn_protection_stands_and_the_owner_is_told_once',
             'FAIL', TREE_CUT),
            ("A condition of the axe's rule that the API does not show is passed over",
             'tree_of_an_owner_in_adventure_mode_stands_and_the_owner_is_told_once', 'FAIL', TREE_CUT),
            ("A sapling's rule is asked about the spot, not about the block below it",
             'tree_is_replanted_for_an_adventure_owner_with_a_sapling_that_may_go_on_dirt', 'FAIL',
             r'0 of 4 logs standing, the foot AIR; .*; 1 saplings in the pack.*asked of the owner: 4 breaks, 0 placings'),
            # Loaded and lit, so the owner is a spectator by then; the smelt goes on until the check's time is up.
            ("A furnace's yes outlives the change to spectator",
             'furnace_is_used_for_an_adventure_owner_and_left_once_they_are_a_spectator', 'FAIL',
             r'^timed out; (?!.*may not use the furnace)(?=.*put \d+ oak_log in the furnace)(?=.*fuel: )'),
        ],
    },
    'd22': {
        'run': 2,
        'edits': [
            (CRAFT, "return owners.canBeAskedAbout(table.block()) && !owners.mayUse(table.block());", "return false;"),
            (BUILD_MODE, "case ONLY_WITH_ITS_ITEM -> itemAllowsIt.getAsBoolean();", "case ONLY_WITH_ITS_ITEM -> false;"),
            (SCREENS, "&& player.getOpenInventory().getTopInventory().equals(viewBefore);",
             "&& player.getOpenInventory().getTopInventory().getType() == viewBefore.getType()\n"
             "                && player.getOpenInventory().getTopInventory().getSize() == viewBefore.getSize();"),
        ],
        'proofs': [
            ('The crafting table is not asked about', 'crafting_table_in_spawn_protection_is_not_used', 'FAIL', TABLE_USED),
            ('In adventure mode the item is not asked: always no',
             'tree_an_adventure_owners_axe_may_break_is_cut_and_not_replanted', 'FAIL',
             r'4 of 4 logs standing.*asked of the owner: 0 breaks'),
            ('In adventure mode the item is not asked: always no, with a sapling that may be planted',
             'tree_is_replanted_for_an_adventure_owner_with_a_sapling_that_may_go_on_dirt', 'FAIL',
             r'4 of 4 logs standing.*asked of the owner: 0 breaks'),
            ('The screens are compared by kind and size',
             'furnace_screen_is_not_opened_over_a_look_alike_of_the_screen_before', 'FAIL',
             r'^wrong: a furnace screen was opened over the chest'),
        ],
    },
    'd23': {
        'run': 3,
        'edits': [
            (LIMITS, "return protection.refuses(block.getX(), block.getZ(), !server.getOperators().isEmpty(), player.isOp());",
             "return false;"),
        ],
        'proofs': [
            ("The spawn's protection is never asked: the game's own rule", 'spawn_protection_answers_as_the_games_own_rule',
             'FAIL', r"0 of 49 columns protected, 25 expected; answers that differ from the game's: \[no operator at"),
            ("The spawn's protection is never asked: a crafting table", 'crafting_table_in_spawn_protection_is_not_used',
             'FAIL', TABLE_USED),
            ("The spawn's protection is never asked: a tree", 'tree_in_spawn_protection_stands_and_the_owner_is_told_once',
             'FAIL', TREE_CUT),
        ],
    },
    # Doors and fence gates (#45, branch feat/45-doors-step3): d24 to d26. In d24 nothing is ever closed again, so every
    # check that waits for a door to shut fails with it; only those named for it are proofs.
    'd24': {
        'run': 1,
        'edits': [
            (CORE + "ServerDoors.java", "        opened.tick(companions);\n", ""),
            (ON_THE_WAY, "FORBIDDEN_FOR_TICKS = 6_000;", "FORBIDDEN_FOR_TICKS = 60;"),
            (BLOCK_TERRAIN, "return under.getType() == Material.WATER || holdingTop(under) >= FLOOR_UNDER_A_GATE;",
             "return holdingTop(under) >= FLOOR_UNDER_A_GATE;"),
        ],
        'proofs': [
            ("No door is closed behind anybody", 'follow_opens_a_door_its_owner_may_use', 'FAIL',
             r'^timed out; .*the door opened 1 and shut 0 times.*questions: 1 allowed, 0 refused'),
            ("No door is closed behind anybody: the body was brought away", 'door_closed_when_the_body_goes', 'FAIL',
             r'^timed out; .*the door opened 1 and shut 0 times'),
            ("A refused door is asked about again after three seconds", 'follow_leaves_a_cancelled_door_shut', 'FAIL',
             r'questions: 0 allowed, ([2-9]|\d\d+) refused'),
            ("A gate over water is a wall", 'way_terrain_opened_wooden_door_is_a_way', 'FAIL',
             r'a gate over water, floating in the water: not stood in'),
        ],
    },
    'd25': {
        'run': 2,
        'edits': [
            (ASKED, "item == Material.GOLDEN_SHOVEL ||", "item == Material.GOLDEN_SHOVEL || item == Material.STICK ||"),
            (WORLD_DOORS, "places.canBeAskedAbout(door) && places.mayGoOnUsing(door)", "places.canBeAskedAbout(door)"),
            (STEERING, "        rules.askDoorsAgain();\n", ""),
            (WORLD_DOORS, "gate.setFacing(walking);", "gate.setFacing(gate.getFacing());"),
            (SERVER_DOORS, "if (event.getAction() == Action.RIGHT_CLICK_BLOCK) {",
             "if (event.getAction() == Action.LEFT_CLICK_BLOCK) {"),
            (WORLD_DOORS, "? Space.TAKEN : Space.FREE;", "? Space.FREE : Space.FREE;"),
            (BLOCK_TERRAIN, "\n                .filter(door -> isFloorUnderAGate(door.lower().getRelative(0, -1, 0))));", ");"),
            (WORLD_DOORS, "        block.setBlockData(moved, true);\n",
             "        block.setBlockData(moved, true);\n"
             "        for (BlockFace side : open ? List.of(BlockFace.NORTH, BlockFace.SOUTH) : List.<BlockFace>of()) {\n"
             "            HandDoor.in(block.getRelative(side)).filter(HandDoor::isShut)\n"
             "                    .ifPresent(other -> other.lower().setBlockData(other.asIf(true), true));\n"
             "        }\n"),
        ],
        'proofs': [
            ("A stick in the owner's hand is a tool", 'follow_waits_at_a_door_while_its_owner_holds_a_tool', 'FAIL',
             r'^timed out; .*the door opened 0 and.*questions: 0 allowed, 0 refused'),
            ("A spectator's click is a refusal", 'follow_leaves_a_door_shut_while_its_owner_is_away', 'FAIL',
             r'^timed out; .*the door opened 0 and.*owner told: \[Ranger may not open a door on the way to you: '),
            ("\"come\" forgets no refusal", 'follow_asks_again_at_a_refused_door_after_come', 'FAIL',
             r'^timed out; .*the door opened 0 and.*questions: 0 allowed, 1 refused'),
            ("A gate opens towards the body", 'follow_opens_and_closes_a_fence_gate', 'FAIL',
             r'^opened away from the body: false; .*the door opened 1 and shut 1 times'),
            ("The owner's own click is not heard", 'door_its_owner_left_open_is_shut_behind_the_companion', 'FAIL',
             r'^timed out; .*the door opened 1 and shut 0 times'),
            ("The space a door fills is always free", 'door_does_not_close_on_a_body', 'FAIL',
             r'^the animal stood there from tick \d+ to \d+; shut 1 ticks later'),
            ("A gate with no floor under it is read as opened", 'way_terrain_opened_wooden_door_is_a_way', 'FAIL',
             r'two gates one on the other, into it: room across yes \(no expected\) \(not as expected\)'
             r'.*a gate at the height of the head, into it: room across yes \(no expected\) \(not as expected\)'),
            ("The leaf beside the door is opened too", 'follow_opens_one_leaf_of_a_double_door', 'FAIL',
             r'^the other leaf moved: true'),
        ],
    },
    'd26': {
        'run': 3,
        'edits': [
            (CORE + "AskedDoor.java", "        boolean allowed = mayUse();\n",
             "        boolean allowed = mayUse();\n        if (!allowed) {\n"
             "            return Doors.Opening.FORBIDDEN;\n        }\n"),
            (WAY_ROUND, "(mode == Mode.NO_WAY || mode == Mode.BEHIND) && keptOutByADoor",
             "mode == Mode.NO_WAY && keptOutByADoor"),
            (HAND_DOOR, "Tag.WOODEN_DOORS.isTagged(kind) ||", "Tag.DOORS.isTagged(kind) ||"),
            (WORLD_DOORS, "open ? GameEvent.BLOCK_OPEN : GameEvent.BLOCK_CLOSE", "GameEvent.BLOCK_OPEN"),
            (ASKED, " || Tag.ITEMS_SIGNS.isTagged(item)", ""),
            (ASKED, "return owner.isDead();", "return false;"),
        ],
        'proofs': [
            ("The door is not looked at again after a no", 'follow_goes_through_a_door_a_plugin_opened_itself', 'FAIL',
             r'^timed out; .*the door opened 1 and shut 0 times.*questions: 0 allowed, 1 refused'),
            ("Behind a refused door with the owner far off, only \"cannot keep up\" is said",
             'follow_asks_again_at_a_refused_door_after_come', 'FAIL',
             r'^called at tick \d+, came: true; .*owner told: \[Ranger cannot keep up with you'),
            ("Copper and iron doors are opened too", 'follow_leaves_copper_and_iron_doors_shut', 'FAIL',
             r'^timed out; .*the door opened 1 and.*questions: 1 allowed, 0 refused'),
            ("Copper and iron doors are read as opened too", 'way_terrain_opened_wooden_door_is_a_way', 'FAIL',
             r'COPPER_DOOR, into it: room across yes \(no expected\) \(not as expected\)'),
            ("The game hears of an opening as the gate shuts", 'follow_opens_and_closes_a_fence_gate', 'FAIL',
             r'^opened away from the body: true; the game heard '),
            ("A dead owner is asked for at a door", 'follow_leaves_a_door_shut_while_its_owner_is_dead', 'FAIL',
             r'^timed out; .*the door opened 1 and.*questions: 1 allowed, 0 refused'),
            ("A sign in the owner's off hand is no tool", 'follow_waits_at_a_door_while_its_owner_holds_a_tool', 'FAIL',
             r'^timed out; .*the door opened 1 and.*questions: 1 allowed, 0 refused'),
        ],
    },
    'd40': {
        'run': 4,
        'edits': [
            (CUBES, "        return !cube.isDead() && cube.getAttribute(Attribute.ATTACK_DAMAGE) != null\n"
                    "                && CubeTouch", "        return !cube.isDead() && CubeTouch"),
        ],
        'proofs': [
            ("A cube is not asked whether it has an attack damage", 'sulfur_cube_touch_is_harmless', 'FAIL',
             r"^the touch threw at tick \d+: "),
        ],
        'only': True,
    },
}
# The red proofs of normal_start_check.py, which has no row in the results. Each fault is caught by one line of that
# check, named here, and 'said' is all it may say: that problem and no other, and what it saw of the other fact.
NORMAL_START_CHECK = "normal_start_check.py"
DEMO_MODE = "src/main/java/dev/hallonia/spike/paper/DemoMode.java"
NORMAL_START_FAULTS = {
    # The server is prepared as the demo does it.
    'peaceful': {
        'what': 'The normal start makes every world peaceful',
        'line': 'difficulty',
        'edits': [
            (DEMO_MODE,
             '        if (mode == StartMode.DEMO) {\n            prepareTheServerForTesters();\n',
             '        if (true) {\n            prepareTheServerForTesters();\n'),
        ],
        'said': r'^normal start check: FAIL: the difficulty was (\w+) without the plugin and Peaceful with it\.'
                r' Seen: difficulty \1 without the plugin and Peaceful with it; operators 0 and 0$',
    },
    # A made-up id that nobody has, made an operator by the start itself: a join is not seen by that check.
    'operator': {
        'what': 'The normal start makes an offline player an operator',
        'line': 'operators',
        'edits': [
            (DEMO_MODE,
             '    void start() {\n        if (mode == StartMode.DEMO) {\n',
             '    void start() {\n        Bukkit.getOfflinePlayer(java.util.UUID.fromString('
             '"00000000-0000-4000-8000-000000000001")).setOp(true);\n        if (mode == StartMode.DEMO) {\n'),
        ],
        'said': r'^normal start check: FAIL: the operator list changed with no flag\.'
                r' Seen: difficulty (\w+) without the plugin and \1 with it; operators 0 and 1$',
    },
    # The plugin's own start-up opens the port as the demo's does: the check in the server's run doesn't go that way.
    'ai-port': {
        'what': 'The normal start opens the AI port as the demo does',
        'line': 'AI port',
        'edits': [
            ("src/main/java/dev/hallonia/spike/paper/CompanionPlugin.java",
             '        startAiLoop(mode);\n', '        startAiLoop(StartMode.DEMO);\n'),
        ],
        'said': r'^normal start check: FAIL: something listens on the AI port in a normal start with no setting'
                r'(?!.*(the difficulty was|operator list changed))',
    },
}
# The judge's own line for a check, whole (spikes/check_results.py).
JUDGED = {"FAIL": "  {}: failed", "ERROR": "  {}: the check itself threw; see its detail in the results"}


def where(root, name):
    """The file's place now: as named, or in the package below that folder where the sorting (#129) moved it."""
    if (root / name).is_file():
        return name
    folder, file = name.rsplit("/", 1)
    moved = [p.relative_to(root / folder).as_posix() for p in (root / folder).rglob(file)]
    if len(moved) != 1:
        raise SystemExit(f"{name}: not there, and found {len(moved)} times below its folder")
    return f"{folder}/{moved[0]}"


def untouched(root, edits):
    """The files the edits will change, as they are now, to put them back afterwards."""
    return {name: (root / name).read_bytes() for name in {where(root, named) for named, _, _ in edits}}


def edited(root, edits):
    """The files as the edits leave them; an edit whose old text is not there exactly once stops everything."""
    new = {}
    for named, old, text in edits:
        name = where(root, named)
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
    originals = untouched(root, start["edits"])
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


def normal_start_red(root, out, fault):
    """Whether the check of the normal start fails on a plugin with this fault, by the line meant for it alone."""
    out.mkdir(parents=True, exist_ok=True)
    edits = fault["edits"]
    originals = untouched(root, edits)
    told = out / "gradle.txt"
    status = None
    try:
        for file, text in edited(root, edits).items():
            (root / file).write_text(text, encoding="utf-8", newline="\n")
        with open(told, "w", encoding="utf-8") as gradle:
            status = subprocess.run(["./gradlew", "--console=plain", "normalStartCheck"], cwd=root, stdout=gradle,
                                    stderr=subprocess.STDOUT, timeout=720).returncode
    except subprocess.TimeoutExpired:
        pass
    finally:
        for file, content in originals.items():
            (root / file).write_bytes(content)
    text = told.read_text(encoding="utf-8", errors="replace")
    lines = re.findall(r"^normal start check: .*$", text, re.M)
    shown = status not in (None, 0) and len(lines) == 1 and re.search(fault["said"], lines[0])
    report = (f"{fault['what']}: {'SHOWN, caught by the' if shown else 'NOT SHOWN by the'} {fault['line']} line; exit status"
              f" {'none, ended after 12 minutes' if status is None else status}; the check said: {lines or 'nothing'}")
    (out / "result.txt").write_text(report + "\n", encoding="utf-8")
    print(report, flush=True)
    if not lines:
        print(text[-4000:])
    return bool(shown)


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
    # A commit without that check has nothing for its fault to be put in.
    if (root / NORMAL_START_CHECK).is_file():
        for fault in NORMAL_START_FAULTS.values():
            edited(root, fault["edits"])
    if "--check" in sys.argv:
        print(f"every edit fits once; {workflow_loads()}")
        return
    out = Path(sys.argv[2]).resolve()
    if "--normal-start" in sys.argv:
        sys.exit(0 if normal_start_red(root, out, NORMAL_START_FAULTS[sys.argv[4]]) else 1)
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
