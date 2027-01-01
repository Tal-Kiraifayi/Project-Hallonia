# Not counted: planted faults of sprinting, water, ice and a far owner on NeoForge (branch feat/neoforge-body-2, slice 2).
# Usage: python3 faults.py <spikes/body-neoforge> <output folder> <counted spike-results.tsv>   (--check: only that every
# edit fits once; the environment variable TRIAL_RUN names the job, and only the starts of that run are made)
import os, re, shutil, subprocess, sys
from pathlib import Path

CORE = "../../core/src/main/java/dev/hallonia/spike/core/"
GAIT = CORE + "GaitPhysics.java"
STEERING = CORE + "Steering.java"
SESSION_COMPANION = CORE + "SessionCompanion.java"
BODY = "src/main/java/dev/hallonia/spike/MannequinBody.java"
WALKER = "src/main/java/dev/hallonia/spike/InputWalker.java"

# One start for each fault; n1 holds two, as neither proof's check meets the other's fault. n5 also fails
# follow_unloaded_as_its_owner_went_says_it_cannot_keep_up, as with no limit nobody is left behind. 'run' is the job
# that makes the start.
STARTS = {
    'n1': {
        'run': 1,
        'edits': [
            (GAIT, "SPRINTING_WATER_KEEP = 0.9;", "SPRINTING_WATER_KEEP = 0.8;"),
            (SESSION_COMPANION, "steering.whyOutOfReach(owner.position())"
             ".ifPresent(why -> noWay.leftBehind(stood.at(), why));", ""),
        ],
        'proofs': [
            ("A sprint keeps a walk's eight tenths in water", 'sprint_through_water_keeps_a_players_nine_tenths',
             'FAIL', r"^7\.\d\d blocks in 80 ticks"),
            ("Nothing is said as its area goes", 'follow_unloaded_as_its_owner_went_says_it_cannot_keep_up', 'FAIL',
             r"^told on the tick their body went: \[\] .*?\]\) \(not as expected\)"),
        ],
    },
    'n2': {
        'run': 2,
        'edits': [(GAIT, "SPRINTING_AIR_PUSH = 0.026;", "SPRINTING_AIR_PUSH = 0.02;")],
        'proofs': [
            ("A sprint has a walk's push in the air", 'sprint_jump_pushes_a_players_twenty_six_thousandths', 'FAIL',
             r"^\d+ ticks in the air \(at least 5\); the speed was at most 0\.005\d\d from "),
        ],
    },
    'n3': {
        'run': 3,
        'edits': [(BODY, "mannequin.setJumping(jumps);", "mannequin.setJumping(jumps && !mannequin.isInWater());")],
        'proofs': [
            ("It never swims up", 'follow_across_water_two_deep_afloat', 'FAIL',
             r"longest run more than 1\.0 under: (1[1-9]|[2-9]\d|\d{3,}) ticks \(at most 10\)"),
        ],
    },
    'n4': {
        'run': 4,
        'edits': [
            (WALKER, "        mannequin.zza = 0.0F;\n",
             "        if (mannequin.zza == 0.0F) {\n"
             "            mannequin.setDeltaMovement(0.0, mannequin.getDeltaMovement().y, 0.0);\n"
             "        }\n"
             "        mannequin.zza = 0.0F;\n"),
        ],
        'proofs': [
            ("It stops dead wherever it stands", 'follow_slides_on_ice_rests_later_and_nearer', 'FAIL',
             r"^on ice at rest -?\d+ ticks later [^;]*\(not as expected\)"),
        ],
    },
    'n5': {
        'run': 5,
        'edits': [
            (STEERING, "return Math.max(body.simulationDistanceInChunks() - CHUNKS_SHORT_OF_TICKING, 1)"
             " * BLOCKS_PER_CHUNK;", "return 1.0e9;"),
        ],
        'proofs': [
            ("Its reach has no limit", 'follow_cannot_keep_up', 'FAIL',
             r"^out of reach: moved (0\.[3-9]\d|[1-9]\d*\.\d\d) blocks \(under 0\.3\); told \[\] "),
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
