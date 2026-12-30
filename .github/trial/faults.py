# Not counted: planted faults of the asked furnace (#511, part 1), and the red proofs of the normal start (#510).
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
CROPS = "src/main/java/dev/hallonia/spike/paper/HarvestCrops.java"

# Planted faults of Hallonia #511, part 2: the ones only a server run catches. A start holds several faults only where they
# touch different rules and their proofs are different checks. 'run' is the Paper job that makes the start.
STARTS = {
    'f20': {
        'run': 1,
        'edits': [
            (BREAKER, "        BreakAnswer answer = owners.mayBreak(asked);\n",
             "        BreakAnswer answer = new org.bukkit.event.entity.EntityChangeBlockEvent(worker.body(), asked,\n"
             "                Material.AIR.createBlockData()).callEvent() ? BreakAnswer.YES : BreakAnswer.NO;\n"),
        ],
        'proofs': [
            ('The break is asked in the body\'s name', 'refused_tree_stands_and_the_owner_is_told_once', 'FAIL', r''),
        ],
    },
    'f21': {
        'run': 1,
        'edits': [
            (ASKED, "BlockBreakEvent breaking = new CompanionBreaksBlockEvent(block, owner);",
             "BlockBreakEvent breaking = new BlockBreakEvent(block, owner);"),
        ],
        'proofs': [
            ('The break event is not marked as the companion\'s', 'gather_asks_before_block_change', 'FAIL', r''),
        ],
    },
    'f22': {
        'run': 2,
        'edits': [
            (PLANTING, "            if (seedIsOurs) {\n                giveBack(worker, seed, spot);",
             "            if (false) {\n                giveBack(worker, seed, spot);"),
        ],
        'proofs': [
            ('A refused seed is lost', 'refused_planting_keeps_the_sapling_and_the_soil', 'FAIL', r''),
        ],
    },
    'f27': {
        'run': 2,
        'edits': [
            (PLANTING, "        ItemStack seed = takeOne(worker, slot);\n        boolean seedIsOurs = true;\n",
             "        ItemStack seed = pack.getItem(slot).asQuantity(1);\n        boolean seedIsOurs = false;\n"),
            (PLANTING, "            seedIsOurs = !answer.seedSpent();\n", ""),
            (PLANTING, "            putInTheGround(worker, spot, young);\n            seedIsOurs = false;\n",
             "            int now = pack.first(from);\n            if (now < 0) {\n                return Result.NOTHING_TO_PLANT;\n"
             "            }\n            takeOne(worker, now);\n            putInTheGround(worker, spot, young);\n"
             "            seedIsOurs = false;\n"),
        ],
        'proofs': [
            ('The seed is paid after the answer', 'sapling_swapped_for_a_named_one_during_the_ask_leaves_the_named_one',
             'FAIL', r''),
        ],
    },
    'f24+f25': {
        'run': 3,
        'edits': [
            (BREAKER, "if (!LoadedColumn.isLoaded(asked) || !asked.getBlockData().equals(before)) {",
             "if (!LoadedColumn.isLoaded(asked)) {"),
            (BREAKER, "        if (paused.getAsBoolean() || !worker.body().isValid()) {\n            return Result.CANCELLED;",
             "        if (!worker.body().isValid()) {\n            return Result.CANCELLED;"),
        ],
        'proofs': [
            ('The block is not looked at again after the ask', 'crop_a_listener_replants_during_the_ask_is_left_alone',
             'FAIL', r''),
            ('A pause inside the question to break is not seen',
             'gather_set_aside_by_a_listener_during_the_ask_cuts_nothing_until_resumed', 'FAIL', r''),
        ],
    },
    'f26+f28': {
        'run': 3,
        'edits': [
            (PLANTING, "            if (!canGrowAt(spot, young)) {\n                return Result.CANNOT_GROW_THERE;\n            }\n",
             ""),
            (PLANTING, "            if (paused.getAsBoolean() || !worker.body().isValid()) {\n                return Result.CANCELLED;",
             "            if (!worker.body().isValid()) {\n                return Result.CANCELLED;"),
        ],
        'proofs': [
            ('The spot is not looked at again after the ask',
             'sapling_whose_soil_a_listener_takes_during_the_ask_is_not_planted', 'FAIL', r''),
            ('A pause inside the question to plant is not seen',
             'gather_set_aside_by_a_listener_during_the_ask_plants_nothing_until_resumed', 'ERROR',
             r'"ended" is null'),  # without the look, the next line needs an errand that has ended
        ],
    },
    'f42+f23+f34': {
        'run': 4,
        'edits': [
            (BREAKER, "        if (answer == BreakAnswer.NO) {\n",
             "        if (answer == BreakAnswer.NO && asked.getBlockData().equals(before)) {\n"),
            (ASKED, "return breaking.isDropItems() ? BreakAnswer.YES : BreakAnswer.YES_WITHOUT_DROPS;",
             "return BreakAnswer.YES;"),
            (SMELT, "boolean asked = worker.owner().protectedPlaces().canBeAskedAbout(furnace.block());",
             "boolean asked = true;"),
        ],
        'proofs': [
            ('A look at the block comes before the no', 'log_refused_and_turned_at_each_ask_is_a_refused_tree', 'FAIL', r''),
            ('Drops switched off are not kept', 'tree_cut_without_drops_drops_nothing_and_counts', 'FAIL', r''),
            ('An owner who cannot be asked is told as protected', 'furnace_of_an_owner_who_cannot_be_asked_is_left_alone',
             'FAIL', r''),
        ],
    },
    'f37+f45+f32': {
        'run': 4,
        'edits': [
            (PLANTING, "            seedIsOurs = !answer.seedSpent();\n", ""),
            (PLANTING, "        if (!isIn[0]) {\n", "        if (false) {\n"),
            (ASKED, "return placing.callEvent() && placing.canBuild();", "return placing.callEvent();"),
        ],
        'proofs': [
            ('A spent seed is given back', 'sapling_a_listener_breaks_during_the_ask_is_not_doubled', 'FAIL', r''),
            ('A seed with no way back is lost', 'seed_with_no_room_left_after_a_refusal_falls_where_it_was_to_grow', 'FAIL',
             r''),
            ('"May not build" is ignored', 'planting_where_the_owner_cannot_build_keeps_the_sapling_and_the_soil', 'FAIL',
             r''),
        ],
    },
    'f43+f30+f31': {
        'run': 5,
        'edits': [
            (BREAKER, "return stands ? Result.KEEPS_CHANGING : Result.GONE_AGAIN;",
             "return stands ? Result.GONE : Result.GONE_AGAIN;"),
            (TREE_HANDS, "                onRefused.accept(new Refusal(result, breakingLog, cutFromTree));\n",
             "                onRefused.accept(new Refusal(result, breakingLog, cutFromTree));\n"
             "                worker.owner().tell(dev.hallonia.spike.paper.owner.ProtectedPlaces.mayNot(worker.name(),\n"
             "                        \"cut the \" + tree.describeForOwner()) + \".\");\n"),
            (CROPS, "                refusedWork.refused(HARVEST_CROP);\n                yield leavePlotUnharvested(worker);",
             "                refusedWork.refused(HARVEST_CROP);\n"
             "                worker.owner().tell(ProtectedPlaces.mayNot(worker.name(), \"harvest the \" + describe()) + \".\");\n"
             "                yield leavePlotUnharvested(worker);"),
        ],
        'proofs': [
            ('A block that keeps changing ends the job at once', 'log_allowed_and_turned_at_each_ask_ends_too', 'FAIL', r''),
            ('A tree refusal is told every time', 'third_refused_tree_ends_the_gathering_with_one_line', 'FAIL', r''),
            ('A crop refusal is told every time', 'third_refused_plot_ends_the_harvest_with_one_line', 'FAIL', r''),
        ],
    },
    # f46 (a stack larger than a stack is) and f48 (a log picked up later) fail a unit test each, so they need no start.
    'f47+f49+f50': {
        'run': 5,
        'edits': [
            (TREE_HANDS, "return broken.contains(block) || goneAgain.contains(block);", "return goneAgain.contains(block);"),
            (TREE_HANDS, "case GONE_AGAIN -> goneAgain.add(inHand);", "case GONE_AGAIN -> { }"),
            (GATHER, "        if (hands.cutFromTree() > 0) {\n            drops.noteLogsLeft(worker, tree);",
             "        if (hands.cutFromTree() > 0 && hands.cutWithoutDrops() > 0) {\n            drops.noteLogsLeft(worker, tree);"),
        ],
        'proofs': [
            ('A log put back is cut again', 'logs_put_back_at_each_ask_are_cut_once_each', 'FAIL', r''),
            ('A log that goes at each question is asked for without end',
             'logs_taken_and_put_back_at_each_ask_are_asked_for_twice_each', 'FAIL', r''),
            ('Logs left before the first cut without drops are not noted',
             'logs_left_lying_at_an_earlier_tree_are_not_told_as_dropped_nothing', 'FAIL', r''),
        ],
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


def normal_start_red(root, out, fault):
    """Whether the check of the normal start fails on a plugin with this fault, by the line meant for it alone."""
    out.mkdir(parents=True, exist_ok=True)
    edits = fault["edits"]
    originals = {file: (root / file).read_bytes() for file, _, _ in edits}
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
