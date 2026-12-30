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
PICKUP = "src/main/java/dev/hallonia/spike/paper/Pickup.java"
ONCE = CORE + "AskedOnce.java"
CROPS = "src/main/java/dev/hallonia/spike/paper/HarvestCrops.java"
LEAVES = "src/main/java/dev/hallonia/spike/paper/ThroughLeaves.java"

# Planted faults of Hallonia #511, part 3 (picking up items): the ones only a server run catches; those of part 2 ran in 146
# and 147. A start holds two only where they touch different rules and neither can hide the other. 'run' is the Paper job
# that makes the start.
STARTS = {
    'p1+p13': {
        'run': 1,
        'edits': [
            (PICKUP, "        Answer answer = worker.owner().protectedPlaces().mayTake(item);\n",
             "        Answer answer = Answer.YES;\n"),
            (LEAVES, "            if (leaf != null && !hands.leavesAlone(leaf)) {\n", "            if (leaf != null) {\n"),
        ],
        'proofs': [
            ('The owner is not asked before an item is taken', 'refused_pickup_leaves_the_item_and_asks_once_per_item',
             'FAIL', r''),
            ('A leaf that was put back is cut again', 'leaf_in_the_way_put_back_after_the_cut_is_asked_for_once',
             'FAIL', r''),
        ],
    },
    'p14+p15': {
        'run': 4,
        'edits': [
            (GATHER, "(!stoodAtALeaf || reachesALog(worker))", "(stoodAtALeaf || !hands.isBusy())"),
            (GATHER, "        if (hasNoTreeBegun() && hasStoppedForItsOwner(worker)) {\n",
             "        if (tree == null && hasStoppedForItsOwner(worker)) {\n"),
        ],
        'proofs': [
            ('A tree is cut after the last refusal', 'third_refused_item_on_the_way_to_a_tree_ends_the_gathering',
             'FAIL', r''),
            ('A leaf cut on the way counts as the arrival', 'leaf_in_the_way_far_from_the_tree_is_cut_and_the_walk_goes_on',
             'FAIL', r''),
        ],
    },
    'p9+p10': {
        'run': 1,
        'edits': [
            (GATHER, "        if (hasNoTreeBegun() && hasStoppedForItsOwner(worker)) {\n",
             "        if (tree != null && hasNoTreeBegun() && hasStoppedForItsOwner(worker)) {\n"),
            (PICKUP, " && lying.equals(item.getItemStack())\n                && isTakeableNow(worker, item);",
             " && lying.equals(item.getItemStack());"),
        ],
        'proofs': [
            ('A tree is looked for after the last refusal', 'three_refused_items_before_the_first_tree_end_the_gathering',
             'FAIL', r''),
            ('An item given a delay during the ask is taken', 'pickup_item_a_listener_delays_during_the_ask_lies_there',
             'FAIL', r''),
            ('An item reserved during the ask is taken', 'pickup_item_a_listener_reserves_during_the_ask_lies_there',
             'FAIL', r''),
        ],
    },
    'p2+p6': {
        'run': 2,
        'edits': [
            (ONCE, "        if (answer == Answer.NO) {\n", "        if (false) {\n"),
            (PICKUP, "        return isAlive(worker.body())\n                && item.isValid()\n",
             "        return item.isValid()\n"),
        ],
        'proofs': [
            ('A refusal is not remembered', 'refused_pickup_leaves_the_item_and_asks_once_per_item', 'FAIL', r''),
            ('The body is not looked at again after the ask', 'pickup_a_listener_kills_the_body_during_the_ask_loses_no_item',
             'FAIL', r''),
        ],
    },
    'p3': {
        'run': 3,
        'edits': [
            (ASKED, "new EntityPickupItemEvent(owner, item, 0).callEvent()",
             "new EntityPickupItemEvent(item.getWorld().getNearbyEntitiesByType(org.bukkit.entity.Mannequin.class,"
             " item.getLocation(), 8).iterator().next(), item, 0).callEvent()"),
        ],
        'proofs': [
            ('The pickup is asked in the body\'s name', 'pickup_goes_on_where_a_plugin_refuses_only_the_companions_body',
             'FAIL', r''),
        ],
    },
    'p11+p12': {
        'run': 3,
        'edits': [
            (PICKUP, "                && isInReach(worker.body(), item)\n", ""),
            (ONCE, "    private final Set<UUID> refused = new HashSet<>();\n",
             "    private final Set<UUID> refused = new HashSet<>();\n"
             "    private final Set<UUID> allowed = new HashSet<>();\n"),
            (ONCE, "        Answer answer = question.get();\n",
             "        if (allowed.contains(item)) {\n            return Answer.YES;\n        }\n"
             "        Answer answer = question.get();\n"
             "        if (answer == Answer.YES) {\n            allowed.add(item);\n        }\n"),
        ],
        'proofs': [
            ('An item moved out of reach is taken', 'pickup_other_item_a_listener_moves_away_during_the_ask_lies_there',
             'FAIL', r''),
            ('A yes is remembered',
             'pickup_item_a_listener_moves_to_a_refused_place_during_the_ask_lies_there', 'FAIL', r''),
        ],
    },
    'p4+p7': {
        'run': 4,
        'edits': [
            # Two edits for one fault: an item that is gone is neither valid nor alive.
            (PICKUP, "                && item.isValid()\n", ""),
            (PICKUP, "        return !item.isDead() && item.getOwner() == null", "        return item.getOwner() == null"),
            (PICKUP, "        if (refusedWork.isTooMuch()) {\n            return Answer.NO_ANSWER;\n        }\n", ""),
        ],
        'proofs': [
            ('An item that is gone after the ask is taken', 'pickup_item_a_listener_removes_during_the_ask_is_not_doubled',
             'FAIL', r''),
            ('Items are asked about after the third refusal', 'third_refused_item_ends_the_harvest_with_one_line',
             'FAIL', r''),
        ],
    },
    'p5+p8': {
        'run': 5,
        'edits': [
            (PICKUP, "was.equals(item.getLocation()) && lying.equals(item.getItemStack())\n",
             "was.equals(item.getLocation())\n"),
            (CROPS, "        } else if (refusedWork.isTooMuch()) {\n", "        } else if (false) {\n"),
        ],
        'proofs': [
            ('A stack changed during the ask is taken as it was',
             'pickup_item_a_listener_changes_during_the_ask_is_taken_once_as_it_is', 'FAIL', r''),
            ('Three refused items do not end the job', 'third_refused_item_ends_the_harvest_with_one_line', 'FAIL', r''),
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
