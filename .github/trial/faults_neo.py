# Not counted: planted faults of the return after a death on NeoForge (branch feat/neoforge-body-4, slice 6).
# Usage: python3 faults.py <spikes/body-neoforge> <output folder> <counted spike-results.tsv>   (--check: only that every
# edit fits once; the environment variable TRIAL_RUN names the job, and only the starts of that run are made)
import os, re, shutil, subprocess, sys
from pathlib import Path

CORE = "../../core/src/main/java/dev/hallonia/spike/core/"
PRESENCE = CORE + "BodyPresence.java"
COMPANION = CORE + "SessionCompanion.java"
RESPAWN = CORE + "Respawn.java"
RULE = CORE + "ReturnRule.java"
MOD = "src/main/java/dev/hallonia/spike/"
LEVEL_RETURN = MOD + "LevelReturn.java"
PLAYER_OWNER = MOD + "PlayerOwner.java"

# One start for each job. Where a start holds more than one fault, no proof's check is decided by another's fault. Other
# return checks fail with some of them too (p1: every check with a bed): that is the same fault, not another.
STARTS = {
    'p1': {
        'run': 1,
        'edits': [
            (LEVEL_RETURN, "        return seat.login().respawnPoint();\n", "        return Optional.empty();\n"),
            (PRESENCE, "        if (body != null) {\n"
                       "            body.takeOutOfTheWorld();\n"
                       "        }\n"
                       "        double keptBefore", "        double keptBefore"),
        ],
        'proofs': [
            ("The world's spawn is asked instead of the bed", 'demo_return_at_respawn_point', 'FAIL',
             r"back at tick \d+, 2\d\.\d\d blocks from the bed's head \(1\.5 at most\) \(not as expected\)"),
            ("The killed body is not taken out before the next is made", 'session_return_at_the_worlds_spawn', 'FAIL',
             r"blocks from the world's spawn \(under 0\.01\); owner told: .*its id held yes \(no, no\)"
             r" \(not as expected\)"),
        ],
    },
    'p2': {
        'run': 2,
        'edits': [
            (LEVEL_RETURN, "                .map(level -> !level.getEntities((Entity) null, near,"
                           " LevelReturn::isLivingMonster).isEmpty())\n", "                .map(level -> false)\n"),
            (PLAYER_OWNER, "        return ServerPlayer.findRespawnAndUseSpawnBlock(level, config, false).map(stands -> {\n",
             "        return Optional.of(ServerPlayer.RespawnPosAngle.of(Vec3.atBottomCenterOf(set.pos()), set.pos(),\n"
             "                0.0F)).map(stands -> {\n"),
        ],
        'proofs': [
            ("Monsters are not asked about", 'demo_safe_return', 'FAIL',
             r"^killed at tick 5, held since tick -1, the monster gone and its owner dead at tick -1, back at tick"
             r" 10\d "),
            ("The block of the respawn point is not asked", 'respawn_point_read_as_the_game_has_it', 'FAIL',
             r"; the bed gone: your respawn point \(none\) \(not as expected\)"),
        ],
    },
    'p3': {
        'run': 3,
        'edits': [
            (RULE, "        return !owner.world().equals(home.world())\n"
                   "                || HorizontalDistance.between(owner.x(), owner.z(), home.x(), home.z()) >"
                   " AWAY_BEYOND_BLOCKS;\n", "        return false;\n"),
            (RESPAWN, "        resurrection.tick(this::monsterNearHome, newBody).ifPresent(this::told);\n",
             "        owner.tell(killedLine(name, place.last().called()));\n"
             "        resurrection.tick(this::monsterNearHome, newBody).ifPresent(this::told);\n"),
        ],
        'proofs': [
            ("It always comes back at home", 'demo_return_beside_an_owner_far_from_home', 'FAIL',
             r"(^timed out; killed at tick 5, back at tick -1, |back at tick \d+, \d{3}\.\d blocks from its owner)"
             r".*Ranger was killed\. They come back at your bed in"),
            ("Its owner is told in each tick", 'demo_return_tells_its_owner_once', 'FAIL',
             r"^owner told: \[(Ranger was killed\. They come back at your bed in 5 seconds, once no monster is within"
             r" 10 blocks there\., ){20}"),
        ],
    },
    'p4': {
        'run': 4,
        'edits': [
            (LEVEL_RETURN, "        return world.equals(NETHER) || world.equals(END);\n",
             "        return world.isEmpty();\n"),
            (LEVEL_RETURN, "        LevelData.RespawnData spawn = server.getRespawnData();\n",
             "        LevelData.RespawnData spawn = LevelData.RespawnData.DEFAULT;\n"),
        ],
        'proofs': [
            ("The End is not told apart", 'session_owner_goes_to_the_end_in_its_return', 'FAIL',
             r"the respawn point read 2 times \(1: .*\) \(not as expected\)"),
            ("The server's own spawn is not read", 'session_return_at_the_worlds_spawn', 'FAIL',
             r"^killed at tick 5, back at tick \d+, 2\d\.\d\d blocks from the world's spawn"),
        ],
    },
    'p5': {
        'run': 5,
        'edits': [
            (COMPANION, "        presence.remove(body -> {\n",
             "        if (presence.body().filter(BodyLife::isDead).isPresent()) {\n"
             "            return;\n"
             "        }\n"
             "        presence.remove(body -> {\n"),
        ],
        'proofs': [
            ("A leave lets the dead body be", 'session_owner_leaves_in_its_return_and_joins_again', 'FAIL',
             r"^its owner left at tick \d+: bodies in the world 1 \(0\), its id held yes \(no\) \(not as expected\)"),
            ("A stop lets the dead body be", 'session_stops_in_its_return', 'FAIL',
             r"^stopped at tick \d+: bodies in the world 1 \(0\) \(not as expected\)"),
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
