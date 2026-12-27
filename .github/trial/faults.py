# Not counted: three Paper starts for #440 at 38d56a5b (2026-12-27), the record's form: five faults for its four server checks.
# Start a: three faults in three classes, each read by one check only. Start b: the size of what a newer version keeps is 0.
# Start c: that size also trims the items.
# Usage: python3 faults.py <spikes/body-paper> <output folder> <counted spike-results.tsv>   (--check: only that every edit fits)
import re, shutil, subprocess, sys
from pathlib import Path

# A row that is there only when a stand-in player was asked something untaught outside any check (#391).
OUTSIDE_ROW = "stand_in_untaught_calls_outside_a_check"

MAIN = "src/main/java/dev/hallonia/spike/paper/"
CORE = "../../core/src/main/java/dev/hallonia/spike/core/"
KEPT = "record_kept_values_are_measured_and_never_push_items_out"
STARTS = {
    "a": {
        "edits": [
            # The kept copy of a stack is the stack itself: a stack changed in place looks unchanged and is not written again.
            (MAIN + "ItemBytes.java", "ItemStack::clone, ItemStack::equals", "item -> item, ItemStack::equals"),
            # The bytes that could not be read are left out of what a decode gives back: they are lost at the next write.
            (MAIN + "PlayerRecord.java", "return new Items(slots, beside, unread);",
             "return new Items(slots, beside, List.of());"),
            # A container that is there is taken for a new one when it holds none of our keys.
            (MAIN + "PlayerRecord.java", "CompanionRecord.Written written = there ? record.replace(store) : record.write(store);",
             "CompanionRecord.Written written = record.write(store);"),
        ],
        "only": True,
        "proofs": [
            ("a stack changed in place is not written again", "record_items_go_round", "FAIL",
             r"differing slots: \[5: OAK_LOG became OAK_LOG x37\];"),
            ("the unread bytes are lost", "record_newer_item_is_kept_as_bytes", "FAIL",
             r"pack whole true, unread 0 \(two from slots, one from beside; bytes of air (?:throw|decode to nothing)\)"
             r" kept as the same bytes false"),
            ("a container that is there and unreadable is written over", "record_container_that_is_there_and_unreadable_is_refused",
             "FAIL", r"empty container there: refused false, left empty false; one with only a key of a newer version there:"
             r" refused false, left as it was false"),
        ],
    },
    "b": {
        "edits": [
            # What a newer version keeps is measured as nothing: the excess is not said.
            (MAIN + "PlayerRecord.java",
             "return Math.max(0L, (long) box.serializeToBytes().length - ours.serializeToBytes().length);", "return 0L;"),
        ],
        "only": True,
        "proofs": [
            ("the excess of the kept content is not said", KEPT, "FAIL",
             r"two 600000-byte arrays: 0 left out, 0 still over, pack whole, key kept"),
        ],
    },
    "c": {
        "edits": [
            # What a newer version keeps counts when items are trimmed: it pushes the player's own items out.
            (CORE + "CompanionRecord.java", "RecordBound.slotsToGiveBack(this, RecordBound.BYTES, RecordBound.FIXED,",
             "RecordBound.slotsToGiveBack(this, RecordBound.BYTES, RecordBound.FIXED + store.bytesOutside(KNOWN_KEYS),"),
        ],
        "only": True,
        "proofs": [
            ("the kept content pushes the items out", KEPT, "FAIL",
             r"two 600000-byte arrays: 2 left out, \d+ still over, pack not whole, key kept"),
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
