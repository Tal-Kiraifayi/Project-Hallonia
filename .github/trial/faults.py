# Not counted: planted faults of the pack's and hunger's rules in the core, seen on Paper, and of armour from a dispenser
# on Paper (branch feat/neoforge-body-7): all of faults-main7.py and faults-main8.py, in one start for each of the runs 1
# to 4; run 5 has none.
# Usage: as faults-main3.py, whose form, helpers and red proofs of the normal start (#510) this keeps.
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
STARTS = {
    'a1': {
        'run': 1,
        'edits': [
            (PACK_RULES, "return companionName + \"'s pack\";", "return companionName + \"'s bag\";"),
            (PACK_RULES, "return this == MAIN_HAND || this == OFF_HAND || wornThereByAPlayer;", "return true;"),
            (DEMO, "new PackRecordEvents(this, records.log()),\n                new DispensedArmour(this));",
             "new PackRecordEvents(this, records.log()));"),
        ],
        'proofs': [
            ("The screen has another title", 'demo_right_click_screens', 'FAIL', r"is titled \S+'s bag, not \S+'s pack"),
            ("An armour slot takes anything", 'pack_worn_row', 'FAIL', r"boots refused in chestplate slot: false"),
            ("Nothing listens for the dispenser", 'dispenser_armour_goes_into_the_pack', 'FAIL',
             r"in the call of the last: the pack holds \{\}, and should hold"),
            ("Nothing listens for the dispenser", 'dispenser_armour_is_kept_over_its_death', 'FAIL',
             r"dead: the pack holds \{\}, and should hold"),
        ],
    },
    # No slot is free for what is worn: no dispenser check is judged here.
    'a2': {
        'run': 2,
        'edits': [
            (PACK_RULES, "isMadeFor.test(worn) && isFree.test(worn))", "isMadeFor.test(worn) && !isFree.test(worn))"),
            (DOOR_LINES, " is too heavy to keep safely", " is heavy to keep safely"),
        ],
        'proofs': [
            ("Nothing goes on where its slot is free", 'pack_worn_row', 'FAIL', r"wearing helmet AIR"),
            ("The owner is told another line", 'request_screen_hand_over_refused_is_whole_in_the_live_record', 'FAIL',
             r"the owner was told that it is too heavy 0 times, not once"),
        ],
    },
    # Neither the owner nor the door is asked, both at once: the live record's door refuses for an owner who is not
    # here too, so either alone is not seen.
    'a3': {
        'run': 3,
        'edits': [
            (UPKEEP, "            body.heal(change.healed());\n", ""),
            (GAUGE, '? ", too hungry to sprint" : ""', '? ", hungry" : ""'),
            (MEAL, "steps.run(() -> hunger.eat(foods.nutrition(piece), foods.saturation(piece)));", ""),
            (DISPENSED, "!pack.hasFreeSlotFor(piece) || ", ""),
            (DISPENSED, "!companions.isHere(ownerId) || ", ""),
            (DISPENSED, " || pack.refusalFor(piece, null) != null) {", ") {"),
            (DISPENSED, "                companions.recordNow(ownerId);\n", ""),
            (DISPENSED, "pack.movesNothing() || ", ""),
        ],
        'proofs': [
            ("It never heals", 'hunger_heals_when_fed', 'FAIL', r"0\.000 health back in 30 ticks"),
            ("The gauge says it otherwise", 'hunger_gauge', 'FAIL', r"at 6 food: 6 x COOKED_CHICKEN, [^;]*, hungry, marker"),
            ("A meal feeds nobody", 'hunger_stew_bowl', 'FAIL', r"food 16 and saturation 7\.2: false"),
            ("A filled slot is not asked about", 'dispenser_armour_with_no_free_slot_lies_on_the_ground', 'FAIL',
             r"with the slot filled: on the ground is \{\}, and should be"),
            ("Neither the owner nor the door is asked", 'dispenser_armour_is_in_the_file_of_a_leave_right_after', 'FAIL',
             r"while it waits: on the ground is \{\}, and should be"),
            ("Neither the owner nor the door is asked", 'dispenser_armour_with_no_free_slot_lies_on_the_ground', 'FAIL',
             r"of what is too heavy: on the ground is \{\}, and should be"),
            ("The record is not written at once", 'dispenser_armour_goes_into_the_pack', 'FAIL',
             r"in the call of the last: the record (holds|is) "),
            ("A companion that leaves is given it", 'dispenser_armour_with_no_free_slot_lies_on_the_ground', 'FAIL',
             r"as it leaves: on the ground is \{\}, and should be"),
        ],
    },
    'a4': {
        'run': 4,
        'edits': [
            (MEAL, "foods.remainderOf(piece).ifPresent(remainder -> keep(remainder, noRoom))", "foods.remainderOf(piece)"),
            (WATCH, "            chargeHit.run();\n", ""),
            (UPKEEP, "        hunger.respawn();\n", ""),
            (DISPENSED, "                event.setCancelled(false);\n", ""),
        ],
        'proofs': [
            ("The bowl is lost", 'hunger_stew_bowl', 'FAIL', r"bowls in the pack 0"),
            ("A hit costs nothing", 'hunger_hit_cost', 'FAIL', r"cactus \([^)]*\): lost [0-9.]+ health, exhaustion 0\.000"),
            ("It comes back as hungry as it died", 'hunger_after_return', 'FAIL', r"back: true, food 3, "),
            ("The piece is in the pack and on the ground", 'dispenser_armour_goes_into_the_pack', 'FAIL',
             r"in the call of the last: on the ground is \{[^}]*DIAMOND_BOOTS=1"),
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
