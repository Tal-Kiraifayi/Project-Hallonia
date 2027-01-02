# Not counted: planted faults of the bundle of small fixes (branch fix/small-fixes-0102): the pack of a replaced companion
# (TD-40), errands that wait for a dead owner (HAL-DEF-38) and farmland that is not trampled (HAL-DEF-45).
# One start in run 1, one in run 2. Seven faults, eleven results expected, all SHOWN: 6 (s1), 5 (s2).
# The counted pass must be of this bundle: seven of its eight checks are new and one is renamed.
# No fault here, as unit tests alone show them: the line of book reads and its dropped reads (OneAtATimeTest, LIM-37), no
# tenth waiting job after a death (WorkloadTest, issue 579), and that a dead owner who is offline or in another world is
# away (AskedPlacesTest). No check at all sees the log's line as a wait for a dead owner begins.
# Of the waits only the furnace's, the planting's and the time on a tree's drops have a fault; those at a block to break
# (BlockBreaker), at an item (Pickup) and at a bed (Sleep) have none.
# Usage: as faults-main3.py, whose form, helpers and red proofs of the normal start (#510) this keeps.
import os, re, shutil, subprocess, sys
from pathlib import Path

# A row that is there only when a stand-in player was asked something untaught outside any check (#391).
OUTSIDE_ROW = "stand_in_untaught_calls_outside_a_check"

PAPER = "src/main/java/dev/hallonia/spike/paper/"
CORE = "../../core/src/main/java/dev/hallonia/spike/core/"
COMPANION = PAPER + "DemoCompanion.java"
FARMLAND_RULE = PAPER + "body/FarmlandRule.java"
PACK_STAGE = CORE + "PackStage.java"
PLANTING = PAPER + "errand/Planting.java"
PLUGIN = PAPER + "CompanionPlugin.java"
SMELT = PAPER + "errand/SmeltErrand.java"
TREE_DROPS = PAPER + "errand/TreeDrops.java"
REFUSED = "demo_replacement_that_cannot_take_an_item_keeps_the_old_pack"
LANDED = "demo_replacement_whose_write_lands_and_throws_and_cannot_be_read_back_has_each_item_once"
NEVER_LANDED = "demo_replacement_whose_write_never_lands_and_nothing_can_be_dropped_loses_no_item"

# 'run' is the Paper job that makes the start. No proof is decided by another fault of its start.
STARTS = {
    # The planting and the tree's drops are in two starts: a tree given up on is planted again, so that a planting that
    # asks for a dead owner would end the tree's errand as well.
    's1': {
        'run': 1,
        'edits': [
            (PLUGIN, "        Bukkit.getPluginManager().registerEvents(new FarmlandRule(), this);\n", ""),
            # Seen too by the check of a replacement with items in doubt, which comes the same way: another verdict.
            (COMPANION, "            adoptsThePackOf(old);\n",
             "            PackHandOver.retire(old.pack, this::say, write);\n"),
            (SMELT, "if (!arrival.holdsAYes() && owners.mustWaitToAskAbout(furnace.block())) {", "if (false) {"),
            (PLANTING, "        if (owners.mustWaitToAskAbout(spot)) {\n", "        if (false) {\n"),
        ],
        'proofs': [
            ("A companion tramples a field", "farmland_and_crop_stay_when_a_companion_drops_on_them", 'FAIL',
             r"^companion true; landed true, .*; plot minecraft:dirt"),
            ("A pack half copied is taken all the same, a slot refusing", REFUSED, 'FAIL',
             r"the new companion has another pack.*the new companion has 0 diamonds"),
            ("A pack half copied is taken all the same, a write unseen", LANDED, 'FAIL',
             r"the new companion has another pack.*the new pack holds "),
            ("A pack half copied is taken all the same, a write lost", NEVER_LANDED, 'FAIL',
             r"the new companion has another pack.*the new companion has 0 diamonds"),
            ("A dead owner is asked for at the furnace",
             "furnace_waits_while_its_owner_is_dead_and_is_used_once_they_are_alive", 'FAIL',
             r"questions by the end of wait 1: [1-9]\d*, not 0"),
            # It plants for the dead owner, is done, and never comes to the end of the fourth wait.
            ("A dead owner is asked for at the planting",
             "crop_waits_while_its_owner_is_dead_at_the_harvest_the_pickup_and_the_planting", 'FAIL',
             r"left alone while dead: \[true, true, true(, false)?\]; "),
        ],
    },
    's2': {
        'run': 2,
        'edits': [
            (FARMLAND_RULE, " && Companions.isCompanion(body)) {", ") {"),
            # Seen too by the checks of /companion fresh and of a join whose new pack refuses a slot: other verdicts.
            (PACK_STAGE, "could not be put in the staged pack, so it is not staged: \" + refused);\n"
                         "            return false;\n",
             "could not be put in the staged pack, so it is not staged: \" + refused);\n"
             "            return true;\n"),
            (TREE_DROPS, " || isOwnerDead(worker, drop)) {", ") {"),
        ],
        'proofs': [
            ("The rule keeps every mannequin from trampling",
             "farmland_is_trampled_by_a_mannequin_that_is_no_companion", 'FAIL',
             r"^companion false; landed true, .*; plot minecraft:farmland"),
            ("A slot that refused counts as staged", REFUSED, 'FAIL',
             r"the new companion has another pack.*the new companion has 0 diamonds"),
            ("A write that landed unseen counts as staged", LANDED, 'FAIL', r"the new companion has another pack"),
            ("A write that was lost counts as staged", NEVER_LANDED, 'FAIL',
             r"the new companion has another pack.*the new companion has 0 diamonds"),
            ("The time on a drop runs while its owner is dead",
             "tree_waits_while_its_owner_is_dead_at_the_cut_and_beside_the_logs", 'FAIL',
             r"left alone while dead: \[true, true, false\]; "),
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
