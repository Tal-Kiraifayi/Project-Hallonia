# Not counted: the planted fault of the push of a hit in a fight (CMB-05, #557, branch fix/push-when-hit), in one start, run 1;
# and the known errors' lines on the mod (Book of Life, step 1, branch feat/known-errors), in one start, run 2.
# Four results expected, all SHOWN: 1 and 3.
# Usage: as faults-neo12.py, whose form and helpers this keeps.
import os, re, shutil, subprocess, sys
from pathlib import Path

MOD = "src/main/java/dev/hallonia/spike/"

ARENA = MOD + "Arena.java"
CHECKS = MOD + "Checks.java"

FIGHTER = MOD + "MannequinFighter.java"
PACKS = MOD + "CompanionPacks.java"
SESSION = "../../core/src/main/java/dev/hallonia/spike/core/CompanionSession.java"
STARTS = {
    # Each tick it turns to its opponent the body's speed across is taken away, the push of a hit with it.
    'fight-takes-the-push-away': {
        'run': 1,
        'edits': [(FIGHTER, "        body.setYBodyRot(yaw);\n",
                   "        body.setYBodyRot(yaw);\n"
                   "        body.setDeltaMovement(0.0, body.getDeltaMovement().y, 0.0);\n")],
        'proofs': [("A hit in a fight pushes for one tick only", 'fight_a_hit_in_a_fight_pushes_as_the_rule', 'FAIL',
                    r"^pushed 0\.(39|40)\d blocks away from the zombie that hit it, the rule gives 1\.989 ")],
        'only': True,
    },
    # Three lines of the log without their code, each met by a check of its own.
    'known-errors-without-their-lines': {
        'run': 2,
        'edits': [
            (SESSION, 'didNotCome(id, owner, KnownError.UNKNOWN, KnownError.unknownLine("joining", trouble));',
             'didNotCome(id, owner, KnownError.UNKNOWN, words.line("nobody came"));'),
            (SESSION, "didNotCome(id, owner, KnownError.EARLIER_BODY, KnownError.EARLIER_BODY.line());",
             'didNotCome(id, owner, KnownError.EARLIER_BODY, words.line("the login waits"));'),
            (PACKS, "                unread.error().ifPresent(why -> log.line(why.line()));\n", ""),
        ],
        'proofs': [
            ("The log has no code for a join that threw", 'session_throwing_owner_on_join', 'FAIL',
             r"lines of that join: .*\|nobody came.*\(not as expected\)"),
            ("The log has no code for a login that waits for an earlier body", 'session_trouble_taking_a_companion_out',
             'FAIL', r"with the code earlier-body: 0 \(1\) \(not as expected\)"),
            ("The log has no code for a pack that can't be read", 'pack_owner_of_an_unreadable_one_is_told_once_back',
             'FAIL', r"lines of two ticks that throw: 2 .*\(not as expected\)"),
        ],
        'only': True,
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
