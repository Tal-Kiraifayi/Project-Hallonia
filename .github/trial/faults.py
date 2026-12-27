# Not counted: one Paper start for #424, slice 1a, after its late review (2026-12-26). The faults of runs 31 to 33 are not repeated.
# Each fault takes one rule out; the check named with it must fail for that. Start a:
# (1) GiveToOwner: the log's failure is not contained, so the piece nobody took is lost with it.
# (2) CurrentErrand.endEarly: the job in hand is let go of only after it was put down, so one that throws stays in hand.
# (3) CompanionCommand: the come that brings one back goes the way of any typed order, so it raises the version a second time.
# The three are in one start: each is shown by one check, and none of the three touches another's. The waiting jobs of (2), the stop
# after silence and the second login before the first look are proved by unit tests (WorkloadTest, LoopLeaveTest).
# Other checks may change too; the report lists them for reading.
# Usage: python3 faults.py <spikes/body-paper> <output folder> <counted spike-results.tsv>   (--check: only that every edit fits)
import re, shutil, subprocess, sys
from pathlib import Path

# A row that is there only when a stand-in player was asked something untaught outside any check (#391).
OUTSIDE_ROW = "stand_in_untaught_calls_outside_a_check"

PAPER = "src/main/java/dev/hallonia/spike/paper/"
CORE = "../../core/src/main/java/dev/hallonia/spike/core/"
LOG_THROWS = "put_away_in_a_meal_with_the_drop_refused_and_a_log_that_throws"
STUBBORN_JOB = "put_away_job_that_will_not_be_put_down_is_dropped_too"
OLD_ORDER = "put_away_old_order_is_refused_after_come"

LOG_NOT_CONTAINED = (PAPER + "GiveToOwner.java",
                     "                new TickParts().run(() ->\n"
                     "                        say.accept(\"could not drop \" + left + \" beside their owner; they keep it: \""
                     " + notTaken));\n",
                     "                say.accept(\"could not drop \" + left + \" beside their owner; they keep it: \""
                     " + notTaken);\n")
LET_GO_OF_LAST = (PAPER + "CurrentErrand.java",
                  "        hold(null);\n"
                  "        ended.pause(worker);\n"
                  "        say.accept(\"errand ended early: \" + ended.name());\n",
                  "        ended.pause(worker);\n"
                  "        say.accept(\"errand ended early: \" + ended.name());\n"
                  "        hold(null);\n")
RAISED_TWICE = (PAPER + "CompanionCommand.java",
                "            loop.broughtBackBy(ownerId, TypedOrder.of(word, Outcome.DONE));\n",
                "            noteTypedOrder(player, Optional.of(TypedOrder.of(word, Outcome.DONE)));\n")

# Each start: edits (file, exact old text found once, new text) and proofs (name, check, wanted verdict, pattern in its detail).
# "only" is not set: the start has several faults; any other change is listed in the report. None is expected.
STARTS = {
    "a": {"edits": [LOG_NOT_CONTAINED, LET_GO_OF_LAST, RAISED_TWICE],
          "proofs": [("#424 (1) a piece is lost as the log throws", LOG_THROWS, "FAIL",
                      r"^wrong: .*stews kept by the companion: 0, not 1"),
                     ("#424 (2) a job that will not be put down stays in hand", STUBBORN_JOB, "FAIL",
                      r"^wrong: .*a job once put away"),
                     ("#424 (3) one come raises the version twice", OLD_ORDER, "FAIL",
                      r"the version after one come, the event's being 1: 3, not 2")]},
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
