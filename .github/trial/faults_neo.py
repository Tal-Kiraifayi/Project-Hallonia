# Not counted: planted faults of the bundle of small fixes on the mod (branch fix/small-fixes-0102): farmland that is not
# trampled (HAL-DEF-45). One start in run 1, one in run 2, as the second fault needs the rule the first takes out.
# Two faults, two results expected, both SHOWN, each with "ONLY THIS CHECK FAILED".
# The bundle's other rules are Paper's, or the core's with unit tests.
# The counted pass must be of this bundle: both checks are new.
# Usage: as faults-neo12.py, whose form and helpers this keeps.
import os, re, shutil, subprocess, sys
from pathlib import Path

MOD = "src/main/java/dev/hallonia/spike/"

FARMLAND_RULE = MOD + "FarmlandRule.java"
SPIKE_MOD = MOD + "SpikeMod.java"
STARTS = {
    'farmland-rule-not-registered': {
        'run': 1,
        'edits': [(SPIKE_MOD, "        NeoForge.EVENT_BUS.addListener(FarmlandRule::onTrample);\n", "")],
        'proofs': [("A companion tramples a field", "farmland_and_crop_stay_when_a_companion_drops_on_them", 'FAIL',
                    r"^companion true; landed true, .*; plot Block\{minecraft:dirt\}")],
        'only': True,
    },
    'farmland-rule-for-every-mannequin': {
        'run': 2,
        'edits': [(FARMLAND_RULE, " && Companions.isCompanion(body)) {", ") {")],
        'proofs': [("The rule keeps every mannequin from trampling",
                    "farmland_is_trampled_by_a_mannequin_that_is_no_companion", 'FAIL',
                    r"^companion false; landed true, .*; plot Block\{minecraft:farmland\}")],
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
