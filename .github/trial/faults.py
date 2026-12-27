# Not counted: the rehearsal of #445 (the kit command keeps what is worn). Paper job 1 runs the starts below after its
# counted pass: 3 starts, 4 faults, 12 minutes each at most.
# Usage: python3 faults.py <spikes/body-paper> <output folder> <counted spike-results.tsv>   (--check: only that every edit
# fits once; the environment variable TRIAL_RUN names the Paper job, and only the starts of that run are made)
import os, re, shutil, subprocess, sys
from pathlib import Path

# A row that is there only when a stand-in player was asked something untaught outside any check (#391).
OUTSIDE_ROW = "stand_in_untaught_calls_outside_a_check"

MAIN = "src/main/java/dev/hallonia/spike/paper/"
PACK = MAIN + "CompanionPack.java"
PACK_ROW = "kit_keeps_what_is_worn_and_gives_it_to_a_free_slot_of_the_pack"
OWNER_ROW = "kit_keeps_what_is_worn_and_gives_it_to_the_owner_when_the_pack_is_full"
GROUND_ROW = "kit_keeps_what_is_worn_and_gives_it_to_the_ground_when_the_owner_is_full_too"

# No home for the old item at all: it is overwritten by the kit piece.
NO_HOME = (PACK, "                    Where where = findHome(worn, old.clone(), owner, say);\n",
           "                    Where where = Where.PACK;\n")
# The home is any of the 45 slots, the worn row among them, as addItem on the whole inventory reached them (the review's road).
WHOLE_INVENTORY = (MAIN + "PackStore.java", "return new PackStore(pack.getInventory(), CompanionPack.STORAGE_SLOTS);",
                   "return new PackStore(pack.getInventory(), 45);")
# What found no room in the pack is counted as put there: nothing goes to the owner or the ground.
OWNER_STEP_SKIPPED = (PACK, "        ItemStack left = old.asQuantity(noRoom[0]);\n",
                      "        ItemStack left = old.asQuantity(noRoom[0]);\n        if (left.getAmount() > 0) {\n"
                      "            return Where.PACK;\n        }\n")
# What the pack took is also given to the owner: it is in two places.
GIVEN_TWICE = (PACK, "        if (noRoom[0] == 0) {\n            return Where.PACK;\n        }\n",
               "        if (noRoom[0] == 0) {\n            GiveToOwner.give(owner, old.clone(), say);\n"
               "            return Where.PACK;\n        }\n")

LOST = r"kit worn true; the chestplate in the pack 0, with the owner 0, on the ground 0"
MERGED = r"the line .*16 snowball"
STARTS = {
    "445a": {
        "run": 1,
        "edits": [NO_HOME],
        "proofs": [("no home: the old items are overwritten", row, "FAIL", LOST)
                   for row in (PACK_ROW, OWNER_ROW, GROUND_ROW)],
    },
    "445b": {
        "run": 1,
        "edits": [WHOLE_INVENTORY],
        "proofs": [("the home is the whole inventory: the other hand's partial stack takes it", row, "FAIL", MERGED)
                   for row in (PACK_ROW, OWNER_ROW, GROUND_ROW)],
    },
    "445c": {
        "run": 1,
        "edits": [OWNER_STEP_SKIPPED, GIVEN_TWICE],
        "proofs": [
            ("what the pack took is given to the owner too", PACK_ROW, "FAIL",
             r"kit worn true; the chestplate in the pack 1, with the owner 1, on the ground 0"),
            ("no owner step: what the full pack could not take is lost", OWNER_ROW, "FAIL", LOST),
            ("no owner step: what the full pack could not take is lost (ground case)", GROUND_ROW, "FAIL", LOST),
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

    run = int(os.environ.get("TRIAL_RUN", "0"))
    for name, start in STARTS.items():
        if start["run"] == run and not one_start(root, out, name, start, counted, say):
            break


if __name__ == "__main__":
    main()
