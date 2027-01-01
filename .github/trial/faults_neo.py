# Not counted: planted faults of the fight on NeoForge (branch feat/neoforge-body-5, slice 4, first part).
# Usage: python3 faults.py <spikes/body-neoforge> <output folder> <counted spike-results.tsv>   (--check: only that every
# edit fits once; the environment variable TRIAL_RUN names the job, and only the starts of that run are made)
import os, re, shutil, subprocess, sys
from pathlib import Path

CORE = "../../core/src/main/java/dev/hallonia/spike/core/"
COMPANION = CORE + "SessionCompanion.java"
MOD = "src/main/java/dev/hallonia/spike/"
LEVEL_FOE = MOD + "LevelFoe.java"
FIGHTER = MOD + "MannequinFighter.java"
CONTAINED = MOD + "Contained.java"
SPIKE_MOD = MOD + "SpikeMod.java"
SHIELD_ARM = MOD + "ShieldArm.java"
CUBES = MOD + "CubeMobTouch.java"
HUNTING = MOD + "MobHunting.java"
GOAL = MOD + "HuntCompanionGoal.java"
FIGHTS = MOD + "CompanionFights.java"

# Two starts at most for each job. Where a start holds more than one fault, no proof's check is decided by another's fault. Other
# fight checks fail with some of them too (p5: every check with a strike): that is the same fault, not another.
STARTS = {
    'p1': {
        'run': 1,
        'edits': [
            (FIGHTER, "        return body.getAttributeValue(Attributes.ATTACK_DAMAGE);\n",
             "        return body.getAttributeBaseValue(Attributes.ATTACK_DAMAGE);\n"),
            (COMPANION, "        return livingBody().filter(body -> stance.ownerWithinLeash(body.standing().at()))\n",
             "        return livingBody()\n"),
        ],
        'proofs': [
            ("The sword does not count in a strike", 'demo_fight', 'FAIL',
             r"strikes \[struck ZOMBIE for 2\.0, .*\] \(at least 3, each .*\) \(not as expected\)"),
            ("It fights however far its owner is", 'fight_not_past_the_leash', 'FAIL',
             r"noticed at tick 1\d \(never, -1\), strikes \[struck ZOMBIE for .*\(not as expected\)"),
        ],
    },
    'p2': {
        'run': 2,
        'edits': [
            (LEVEL_FOE, "        return target instanceof OwnableEntity pet && isTamed(target) && isOwnedByTheOwner(pet)"
                        " && target.isAlive()\n"
                        "                && target.level() == body.level();\n", "        return false;\n"),
            (LEVEL_FOE, "        return target != null && seat.login().hasId(target.getUUID());\n",
             "        return false;\n"),
        ],
        'proofs': [
            ("Pets are not asked about", 'defend_pets_owners_sitting_wolf_is_defended', 'FAIL', r"^timed out at "),
            ("What is after the owner is let be", 'fight_a_mob_that_is_after_its_owner', 'FAIL', r"^timed out at "),
        ],
    },
    'p3': {
        'run': 3,
        'edits': [
            (LEVEL_FOE, "isTamed(target) && isOwnedByTheOwner(pet) && target.isAlive()\n",
             "isTamed(target) && target.isAlive()\n"),
            (CONTAINED, "                log.trouble(\"SPIKE|demo|something threw at \" + what, threw);\n"
                        "            }\n",
             "                log.trouble(\"SPIKE|demo|something threw at \" + what, threw);\n"
             "            }\n"
             "            throw threw;\n"),
        ],
        'proofs': [
            ("Anyone's pet is taken for the owner's", 'defend_pets_another_players_wolf_is_left_alone', 'FAIL',
             r"noticed at tick 1\d \(never, -1\), strikes \[struck ZOMBIE for .*\(not as expected\)"),
            ("A listener's throw goes on into the tick", 'fight_goes_on_when_a_listener_throws_at_a_hit', 'FAIL',
             r"strikes \[struck ZOMBIE for [^\]]*\] \(at least 6\) \(not as expected\)"),
        ],
    },
    'p4': {
        'run': 4,
        'edits': [
            (LEVEL_FOE, "        return isTamed(mob);\n", "        return false;\n"),
            (LEVEL_FOE, "        return body.getBoundingBox().inflate(blocks).intersects(mob.getBoundingBox());\n",
             "        return true;\n"),
        ],
        'proofs': [
            ("A tamed wolf is not spared for a pet's sake",
             'defend_pets_never_hits_one_of_the_owners_wolves_that_is_after_another', 'FAIL',
             r"noticed at tick 1\d \(never, -1\), strikes \[struck WOLF for .*\(not as expected\)"),
            ("It strikes from any distance", 'demo_fight', 'FAIL',
             r"walked 0\.\d\d blocks to its first strike \(at least \d\.\d\d\) \(not as expected\)"),
        ],
    },
    'p5': {
        'run': 5,
        'edits': [
            (SPIKE_MOD, "        event.add(EntityTypes.MANNEQUIN, Attributes.ATTACK_DAMAGE);\n", ""),
        ],
        'proofs': [
            ("The attack damage is not registered", 'attack_damage_attribute', 'FAIL',
             r"^the mannequin has no attack-damage attribute"),
        ],
    },
    'q1': {
        'run': 1,
        'edits': [
            (SHIELD_ARM, "        if (!body.isUsingItem() && ", "        if (false && "),
            (CUBES, "        return cube.getAttributes().hasAttribute(Attributes.ATTACK_DAMAGE)\n"
                    "                && CubeTouch", "        return CubeTouch"),
        ],
        'proofs': [
            ("The shield is never raised", 'shield_alone_blocks', 'FAIL',
             r"shields up after 11 ticks no \(not as expected\)"),
            ("A cube is not asked whether it has an attack damage", 'sulfur_cube_touch_is_harmless', 'FAIL',
             r"thrown, by the log: \[SPIKE\|demo\|something threw at a cube's touch.*\(nothing\) \(not as expected\)"),
        ],
    },
    'q2': {
        'run': 2,
        'edits': [
            (FIGHTER, "        ShieldArm.lower(body, contained);\n", ""),
            (CUBES, "                && CubeTouch.hurts(cube instanceof MagmaCube, cube.getSize());\n",
             "                && false;\n"),
        ],
        'proofs': [
            ("The shield stays up in a strike", 'demo_fight', 'FAIL',
             r"on a tick it struck yes \(no\) \(not as expected\)"),
            ("No cube's touch counts", 'slime_touch_damage', 'FAIL',
             r"first hurt at tick \d+ \(after 200\), health 20\.0 \(not as expected\)"),
        ],
    },
    'q3': {
        'run': 3,
        'edits': [
            (HUNTING, " && !usesBrainForTargets(mob)) {\n", " && usesBrainForTargets(mob)) {\n"),
            (FIGHTS, "                body -> CubeMobTouch.tick(body.mannequin(), contained));\n",
             "                body -> { });\n"),
        ],
        'proofs': [
            ("A zombie gets no hunting goal", 'fight_spawned_zombie_goes_for_it_and_hits', 'FAIL',
             r"^no hit in 400 ticks, hunting goal on it no, "),
            ("The companion is not given the touch", 'fight_a_magma_cubes_touch_hurts_it', 'FAIL', r"^timed out at "),
        ],
    },
    'q4': {
        'run': 4,
        'edits': [
            (GOAL, "body -> Companions.isCompanion(body) && body.isAlive()", "body -> body.isAlive()"),
            (CONTAINED, "            if (wentWell.getAsBoolean()) {\n",
             "            if (wentWell.getAsBoolean() || true) {\n"),
        ],
        'proofs': [
            # It may kill the other mannequin in time and then hit the body, or not: both are the fault.
            ("Any mannequin is hunted", 'fight_spawned_zombie_goes_for_it_and_hits', 'FAIL',
             r"^no hit in 400 ticks, hunting goal on it yes, |the other mannequin hurt yes \(no\) \(not as expected\)"),
            ("A refused hit is taken for one that went well",
             'fight_a_listener_that_throws_at_a_touch_is_told_once', 'FAIL',
             r"refused between its hits: threw \d+ times, lines of it in the log \d+ \(1\) \(not as expected\)"),
        ],
    },
}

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
    results = root / "run/spike-results.tsv"
    log = root / "run/logs/latest.log"
    for old in (results, log):
        old.unlink(missing_ok=True)
    try:
        for file, text in edited(root, start["edits"]).items():
            (root / file).write_text(text, encoding="utf-8", newline="\n")
        with open(out / f"gradle-{name}.txt", "w", encoding="utf-8") as gradle:
            status = subprocess.run(["./gradlew", "--console=plain", "headlessChecks", "-x", "downloadAssets"],
                                    cwd=root, stdout=gradle, stderr=subprocess.STDOUT, timeout=720).returncode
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
        shown = ((status != 0) == (wanted != "PASS") and told == 1 and before == "PASS" and cells[1] == wanted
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
