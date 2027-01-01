# Not counted: planted faults of the doors and gates on NeoForge (branch feat/neoforge-body-3, slice 3).
# Usage: python3 faults.py <spikes/body-neoforge> <output folder> <counted spike-results.tsv>   (--check: only that every
# edit fits once; the environment variable TRIAL_RUN names the job, and only the starts of that run are made)
import os, re, shutil, subprocess, sys
from pathlib import Path

CORE = "../../core/src/main/java/dev/hallonia/spike/core/"
ASKED_DOOR = CORE + "AskedDoor.java"
MOD = "src/main/java/dev/hallonia/spike/"
LEVEL_DOORS = MOD + "LevelDoors.java"
HAND_DOOR = MOD + "HandDoor.java"
COMPANION_DOORS = MOD + "CompanionDoors.java"
MAKER = MOD + "MannequinMaker.java"

# One start for each job. Where a start holds more than one fault, no proof's check meets another's fault. With n1 every
# check that waits for a door to be shut fails too: that is the same fault, not another.
STARTS = {
    'n1': {
        'run': 1,
        'edits': [
            (LEVEL_DOORS, "            block.setOpen(null, level, door.state(), pos, open);\n",
             "            if (open) {\n"
             "                block.setOpen(null, level, door.state(), pos, true);\n"
             "            }\n"),
            (LEVEL_DOORS, "            BlockState moved = door.asIf(open);\n",
             "            if (!open) {\n"
             "                return;\n"
             "            }\n"
             "            BlockState moved = door.asIf(true);\n"),
            (MAKER, "                mannequin.discard();\n", ""),
        ],
        'proofs': [
            ("The door is left open", 'follow_opens_a_door_its_owner_may_use', 'FAIL',
             r"^timed out; arrived at tick \d+; the door opened 1 and shut 0 times,"),
            ("The gate is left open", 'follow_opens_and_closes_a_fence_gate', 'FAIL',
             r"^timed out; arrived at tick \d+; the door opened 1 and shut 0 times,"),
            ("A body whose add threw is left in its level", 'mannequin_out_again_when_adding_it_throws', 'FAIL',
             r"after it: removed no, found by its level yes, held no \(yes, no, no\) \(not as expected\)"),
        ],
    },
    'n2': {
        'run': 2,
        'edits': [
            (HAND_DOOR, "state.is(BlockTags.WOODEN_DOORS)", "state.is(BlockTags.DOORS)"),
            (LEVEL_DOORS, "            log.trouble(\"SPIKE|demo|something threw as \" + named(",
             "            if (true) {\n"
             "                throw threw;\n"
             "            }\n"
             "            log.trouble(\"SPIKE|demo|something threw as \" + named("),
            (LEVEL_DOORS, "if (!level.mayInteract(player, door)) {", "if (level == null) {"),
        ],
        'proofs': [
            ("Any door is opened", 'follow_leaves_copper_and_iron_doors_shut', 'FAIL',
             r"^iron door moved: (yes|no); arrived at tick -?\d+; the door opened 1 and shut 0 times,"),
            ("Any door is read as opened", 'way_terrain_opened_wooden_door_is_a_way', 'FAIL',
             r"iron_door, into it: room across yes \(no expected\) \(not as expected\)"),
            ("A throw as a door moves goes on", 'follow_shuts_a_door_though_a_listener_throws', 'FAIL',
             r"^timed out; arrived at tick \d+; the door opened 1 and shut 0 times,.*its tick threw"),
            ("The game is not asked", 'follow_leaves_a_door_shut_beyond_the_worlds_border', 'FAIL',
             r"^timed out; arrived at tick \d+; the door opened 1 and .*; questions: 1 allowed, 0 refused,"),
        ],
    },
    'n3': {
        'run': 3,
        'edits': [
            (LEVEL_DOORS, "return !click.isCanceled() && !click.getUseBlock().isFalse();", "return true;"),
            (LEVEL_DOORS, "!player.isSpectator() && ", ""),
            (LEVEL_DOORS, "!holdsWhatAClickUses(player)", "true"),
        ],
        'proofs': [
            ("The event's answer is not read", 'follow_leaves_a_cancelled_door_shut', 'FAIL',
             r"^timed out; arrived at tick \d+; the door opened 1 and .*; questions: 0 allowed, 1 refused,"),
            ("A spectator is asked for", 'follow_leaves_a_door_shut_while_its_owner_is_away', 'FAIL',
             r"^timed out; arrived at tick \d+; the door opened 1 and .*; questions: 1 allowed, 0 refused,"),
            ("An owner with a tool in hand is asked for", 'follow_waits_at_a_door_while_its_owner_holds_a_tool', 'FAIL',
             r"^timed out; arrived at tick \d+; the door opened 1 and .*; questions: 1 allowed, 0 refused,"),
        ],
    },
    'n4': {
        'run': 4,
        'edits': [
            (ASKED_DOOR, "        if (after == Now.SHUT) {\n            if (!allowed) {",
             "        if (after == Now.SHUT || !allowed) {\n            if (!allowed) {"),
            (COMPANION_DOORS, ".filter(HandDoor::isShut)", ".filter(door -> !door.isShut())"),
            (LEVEL_DOORS, "            doors.at(place).ifPresent(door -> doors.swing(door, true,"
             " walkingFrom(cameFrom, place.cell())));\n",
             "            doors.at(place).ifPresent(door -> doors.swing(door, true, walkingFrom(cameFrom, place.cell())));\n"
             "            HandDoor.in(level, posOf(place.cell()).south())\n"
             "                    .ifPresent(door -> doors.swing(door, true, Direction.EAST));\n"),
            (LEVEL_DOORS, " && player.isAlive()", ""),
            (LEVEL_DOORS, " && !click.getUseBlock().isFalse()", ""),
        ],
        'proofs': [
            ("After a no it does not look again", 'follow_goes_through_a_door_a_plugin_opened_itself', 'FAIL',
             r"^timed out; arrived at tick \d+; the door opened 1 and shut 0 times,"),
            ("The owner's click is not heard", 'door_its_owner_left_open_is_shut_behind_the_companion', 'FAIL',
             r"^timed out; arrived at tick \d+; the door opened 1 and shut 0 times,"),
            ("It opens both leaves", 'follow_opens_one_leaf_of_a_double_door', 'FAIL',
             r"^the other leaf moved: yes; "),
            ("A dead owner is asked for", 'follow_leaves_a_door_shut_while_its_owner_is_away', 'FAIL',
             r"^timed out; arrived at tick \d+; the door opened 1 and .*; questions: 1 allowed, 0 refused,"),
            ("A denied use is not read", 'follow_leaves_a_door_shut_whose_use_a_mod_denies', 'FAIL',
             r"^timed out; arrived at tick \d+; the door opened 1 and .*; questions: 0 allowed, 1 refused,"),
        ],
    },
    'n5': {
        'run': 5,
        'edits': [
            (LEVEL_DOORS, "body -> body instanceof LivingEntity && ", "body -> body instanceof ServerPlayer && "),
            (COMPANION_DOORS, "        doors.stop();\n", ""),
            (LEVEL_DOORS, "            log.trouble(\"SPIKE|demo|a listener threw as the owner",
             "            if (true) {\n"
             "                throw threw;\n"
             "            }\n"
             "            log.trouble(\"SPIKE|demo|a listener threw as the owner"),
        ],
        'proofs': [
            ("An animal in the doorway is not seen", 'door_does_not_close_on_a_body', 'FAIL',
             r"^the animal stood there from tick \d+ to \d+; shut 1 ticks later; "),
            ("The doors are left as they are at the stop", 'door_closed_when_the_body_goes', 'FAIL',
             r"^left at tick \d+, shut 1[0-4] ticks later; opened again at tick \d+, open after the stop: yes; "),
            ("A throw in the question goes on", 'follow_leaves_a_door_shut_whose_question_throws', 'FAIL',
             r"^cannot stage: 2 bodies made by tick \d+, lines .*its tick threw"),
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
