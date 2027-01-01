# Not counted: the planted faults of #47 (sleep stand-up) and #333 (smelt whose recipe a reload removed), runs 1 and 2.
# Usage: as faults-main9.py, whose form and helpers this keeps.
import os, re, shutil, subprocess, sys
from pathlib import Path

# A row that is there only when a stand-in player was asked something untaught outside any check (#391).
OUTSIDE_ROW = "stand_in_untaught_calls_outside_a_check"

CORE = "../../core/src/main/java/dev/hallonia/spike/core/"
PACK_RULES = CORE + "PackRules.java"
DOOR_LINES = CORE + "PackDoorLines.java"
UPKEEP = CORE + "HungerUpkeep.java"
GAUGE = CORE + "HungerGauge.java"
WATCH = CORE + "HealthWatch.java"
MEAL = CORE + "Meal.java"
DISPENSED = "src/main/java/dev/hallonia/spike/paper/DispensedArmour.java"
DEMO = "src/main/java/dev/hallonia/spike/paper/DemoMode.java"

# 'run' is the Paper job that makes the start. No proof is decided by another fault of its start.
SLEEP = "src/main/java/dev/hallonia/spike/paper/home/Sleep.java"
SMELT = "src/main/java/dev/hallonia/spike/paper/errand/SmeltErrand.java"
FIGHTER = "src/main/java/dev/hallonia/spike/paper/fight/FightingMannequin.java"
SHIELD_RULE = "src/main/java/dev/hallonia/spike/paper/fight/ShieldRule.java"
ERRAND = "src/main/java/dev/hallonia/spike/paper/errand/"
PICKUP = ERRAND + "Pickup.java"
THROUGH_LEAVES = ERRAND + "ThroughLeaves.java"
TREE_DROPS = ERRAND + "TreeDrops.java"

STARTS = {
    # Waking leaves the body where it lay (#47): the standing box is in the stone block above the bed.
    'wake-in-place': {
        'run': 1,
        'edits': [(SLEEP, "        steps.run(() -> standUpWhereItFits(body));\n", "        steps.run(() -> { });\n")],
        'proofs': [("A body woken under a low ceiling is not moved out of it", 'sleep_stands_up_where_a_body_fits', 'FAIL',
                    r"on the bed under the block: true; after waking it is at .* meets: STONE at \d+ \d+ \d+")],
        'only': True,
    },
    # The stand-up test always says it fits: the same result by another road (a body already in the ceiling is left).
    'wake-thinks-it-fits': {
        'run': 2,
        'edits': [(SLEEP, "|| !isWithin(body, lyingAt, LIES_WITHIN) || standingBoxFits(body.getLocation())) {",
                   "|| !isWithin(body, lyingAt, LIES_WITHIN) || true) {")],
        'proofs': [("A body that is told it fits is left in the ceiling", 'sleep_stands_up_where_a_body_fits', 'FAIL',
                    r"meets: STONE at \d+ \d+ \d+")],
        'only': True,
    },
    # The mend as 56b44f06 had it: it reads the bed the sleep chose, which the morning has forgotten (ownerInBed(false)).
    'wake-reads-the-forgotten-bed': {
        'run': 3,
        'edits': [(SLEEP, "if (!isAsleep() || !isWithin(body, lyingAt, LIES_WITHIN) || standingBoxFits(body.getLocation())) {",
                   "if (!isAsleep() || bed == null || !isWithin(body, lyingAt, LIES_WITHIN) || standingBoxFits(body.getLocation())) {")],
        'proofs': [("A body woken the way of a morning is moved out of the ceiling", 'sleep_stands_up_where_a_body_fits', 'FAIL',
                    r"meets: STONE at \d+ \d+ \d+")],
        'only': True,
    },
    # Each tick it turns to its opponent the body's speed across is taken away, the push of a hit with it.
    'fight-takes-the-push-away': {
        'run': 3,
        'edits': [(FIGHTER, "        body.setBodyYaw(yaw);\n",
                   "        body.setBodyYaw(yaw);\n        body.setVelocity(new org.bukkit.util.Vector(0.0,"
                   " body.getVelocity().getY(), 0.0));\n")],
        'proofs': [("A hit in a fight pushes for one tick only", 'fight_a_hit_in_a_fight_pushes_as_the_rule', 'FAIL',
                    r"^pushed 0\.(39|40)\d blocks away from the zombie that hit it, the rule gives 1\.9[89]\d ")],
        'only': True,
    },
    # The tempting mend of #557: the plugin itself pushes where the game does not, a hit in the 10 ticks after another.
    'pushes-where-the-game-does-not': {
        'run': 3,
        'edits': [(SHIELD_RULE, "        BlocksAttacks shield = raisedShield(body);\n",
                   "        Location hitFrom = event.getDamageSource().getSourceLocation();\n"
                   "        if (body.getNoDamageTicks() > 10 && hitFrom != null) {\n"
                   "            body.setVelocity(body.getLocation().subtract(hitFrom).toVector().setY(0.0).normalize()"
                   ".multiply(0.4)\n                    .setY(body.getVelocity().getY()));\n        }\n"
                   "        BlocksAttacks shield = raisedShield(body);\n")],
        'proofs': [("A hit right after a blocked one pushes", 'fight_a_hit_right_after_a_blocked_one_hurts_and_does_not_push',
                    'FAIL', r"^pushed (0\.[5-9]|1\.\d)\d* blocks away from the zombie that hit it, the rule gives 0\.000 ")],
        'only': True,
    },
    # The look for a leaf stops 0.001 inside the body's side, as before the mend: a leaf met by less is not found.
    'side-look-ends-short': {
        'run': 1,
        'edits': [(THROUGH_LEAVES, "ONLY_TOUCHING = 1.0E-7;", "ONLY_TOUCHING = 0.001;")],
        'proofs': [("A leaf that the body's side meets by a hair stops it until it gives the drop up",
                    'gather_breaks_a_leaf_the_body_side_meets_by_a_hair', 'FAIL',
                    r"^body and drop put in place: true, .*gave up on a drop: more than 80 ticks spent on it, walking round:"
                    r" false; .*pressed against: OAK_LEAVES")],
        'only': True,
    },
    # Oak logs are walked to and never picked up: all four end lying and the stop line says so, which the check passed
    # until now. Other gathering checks fail too; they are listed in the report and prove nothing.
    'oak-logs-stay-lying': {
        'run': 2,
        'edits': [(PICKUP, "        if (!isTakeableNow(worker, item)) {\n            return;\n",
                   "        if (!isTakeableNow(worker, item) || item.getItemStack().getType() == Material.OAK_LOG) {\n"
                   "            return;\n")],
        'proofs': [("A grown tree whose logs stay lying fails its check", 'gather_game_grown_tree', 'FAIL',
                    r"logs still standing: 0; 0 logs in the pack, 4 left lying; .*, of logs: [1-4];")],
    },
    # A log is given up on the second tick of fetching it. Whether it is picked up later in passing is the game's chance:
    # the check must fail on the giving up alone. Other gathering checks fail too, as above.
    'logs-given-up-at-once': {
        'run': 3,
        'edits': [(TREE_DROPS, "        if (dropTicks > COLLECT_BUDGET) {\n",
                   "        if (dropTicks > (Tree.isTrunk(drop.getItemStack().getType()) ? 0 : COLLECT_BUDGET)) {\n")],
        'proofs': [("A log of a grown tree given up on the way fails its check", 'gather_game_grown_tree', 'FAIL',
                    r"logs still standing: 0; .*, of logs: [1-4];")],
    },
}

# Not run by this script: the fault of the reload check, which is judged in the -Preload pass (this script runs the
# counted pass only, and its proof needs the check to be PASS in the counted results). Its edit is checked to fit.
# Shown by hand: ./gradlew headlessChecks -Preload with this edit; the check must FAIL after 200 ticks with a detail
# like "smelt: not ended; dirt in the pack 0, in the furnace 3 (of 3); craft of 1 barrier: not asked".
RELOAD_FAULTS = {
    'smelt-ignores-its-removed-recipe': [
        (SMELT, "        if (SmeltingGone.hasEnded(now, Items.isNothing(inInput) ? null : Items.id(inInput.getType()),",
         "        if (false && SmeltingGone.hasEnded(now, Items.isNothing(inInput) ? null : Items.id(inInput.getType()),")],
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
    for edits in RELOAD_FAULTS.values():
        edited(root, edits)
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
