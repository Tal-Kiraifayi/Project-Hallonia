# Not counted: two Paper starts for #433 at 5196fb1a (2026-12-27), both seen by the check of a return that threw.
# Start a: the one fault of run 45 whose lines changed since b188f366: a throw is raised at each try of a death, not once.
# Start b: a control, not a fault of the product: the roll-back's removal is staged to fail, and nothing else. That leaves one
# body alive after the first try, so the check must fail there; the body is out once the companion is put away, so it must fail
# nowhere else. Run 45's pattern asked for a later failure as well, but the check ends at its first own tick after the come once
# anything was wrong. Run 45's start b, where what is left over is not taken out, is the fault this one is the control of.
# Usage: python3 faults.py <spikes/body-paper> <output folder> <counted spike-results.tsv>   (--check: only that every edit fits)
import re, shutil, subprocess, sys
from pathlib import Path

# A row that is there only when a stand-in player was asked something untaught outside any check (#391).
OUTSIDE_ROW = "stand_in_untaught_calls_outside_a_check"

CORE = "../../core/src/main/java/dev/hallonia/spike/core/"
AWAY = "put_away_while_a_return_that_threw_is_tried_again"

RAISED_EACH_TIME = (CORE + "Resurrection.java",
                    "            if (causes.size() == MOST_CAUSES || !causes.add(causeOf(threw))) {\n"
                    "                return Optional.empty();\n"
                    "            }\n", "")
REMOVAL_FAILS = (CORE + "BodyPresence.java", "        undo.run(this::takeOutTheLeftOver);\n",
                 "        undo.run(() -> {\n"
                 "            throw new IllegalStateException(\"staged: it does not go out\");\n"
                 "        });\n")

# Each expectation that fails adds "<what>: <found>, not <expected>" to the detail, in the order the check asks them.
STARTS = {
    "a": {
        "edits": [RAISED_EACH_TIME],
        "only": True,
        "proofs": [
            ("the owner is told of the trouble at each try", AWAY, "FAIL",
             r"^wrong: the lines from the come on: \[Ranger is dead\. Resurrection at your respawn point in 00:01, Ranger has run"
             r" into a problem and may not respond\., Ranger is resurrected now at your respawn point\.\], not \[[^\]]*\];"
             r" times its owner was told of the trouble: 2, not 1"),
        ],
    },
    "b": {
        "edits": [REMOVAL_FAILS],
        "only": True,
        "proofs": [
            # The " / " ends what was wrong: nothing alive once put away, nor on its first own tick after the come.
            ("control: what the roll-back could not remove is out once put away", AWAY, "FAIL",
             r"^wrong: bodies of theirs alive after the first try: 1, not 0 / ; 2 bodies made, 0 alive;"
             r" the loop told \[made, isPutAway, cameBack\];"),
        ],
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

    for name, start in STARTS.items():
        if not one_start(root, out, name, start, counted, say):
            break


if __name__ == "__main__":
    main()
