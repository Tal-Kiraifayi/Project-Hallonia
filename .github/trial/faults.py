# Not counted: four Paper starts for #433 at b188f366 (2026-12-27), the comeback after a death: seven faults and one control.
# Each start holds at most one fault for each of the two checks. RETURN's body 2 refuses its health, its job throws as the second
# death puts it down, and its body 3 throws once as it is dressed; AWAY's bodies 2 and 3 cannot be bound.
# Start a: the binding left out when the health throws (RETURN); the roll-back left out (AWAY).
# Start b: the health's throw not contained (RETURN); the roll-back's removal staged to fail, and what it leaves over is not taken
# out as the companion is put away (AWAY).
# Start c: a throw is raised at each try of a death, not once (AWAY); a body that could not be dressed is not tried again (RETURN).
# Start d: a letting go that throws is not contained, so the second death has no killed line (RETURN); and the control for b's
# second: the same removal staged to fail and nothing else. The body left over is out once the companion is put away, so AWAY fails
# for the tries alone. No server check stages a removal that fails; the core's unit tests do.
# Usage: python3 faults.py <spikes/body-paper> <output folder> <counted spike-results.tsv>   (--check: only that every edit fits)
import re, shutil, subprocess, sys
from pathlib import Path

# A row that is there only when a stand-in player was asked something untaught outside any check (#391).
OUTSIDE_ROW = "stand_in_untaught_calls_outside_a_check"

CORE = "../../core/src/main/java/dev/hallonia/spike/core/"
BODY = CORE + "BodyPresence.java"
RETURN = "demo_return_with_a_refused_health_steers_the_new_body"
AWAY = "put_away_while_a_return_that_threw_is_tried_again"

HEALTH_LINE = ("        contained(\"the new body stands, but setting its health\",\n"
               "                () -> made.setHealth(keptHealth.startingHealth(made.greatestHealth())));\n")
BINDING_LEFT_OUT = (BODY, HEALTH_LINE,
                    "        try {\n"
                    "            made.setHealth(keptHealth.startingHealth(made.greatestHealth()));\n"
                    "        } catch (RuntimeException refused) {\n"
                    "            body = made;\n"
                    "            return;\n"
                    "        }\n")
HEALTH_NOT_CONTAINED = (BODY, HEALTH_LINE,
                        "        made.setHealth(keptHealth.startingHealth(made.greatestHealth()));\n")
ROLL_BACK_LEFT_OUT = (BODY, "            rollBack(made, unbound);\n", "")
REMOVAL_FAILS = (BODY, "        undo.run(this::takeOutTheLeftOver);\n",
                 "        undo.run(() -> {\n"
                 "            throw new IllegalStateException(\"staged: it does not go out\");\n"
                 "        });\n")
LEFT_OVER_STAYS = (BODY, "            takeOutTheLeftOver();\n            return true;\n", "            return true;\n")
RAISED_EACH_TIME = (CORE + "Resurrection.java",
                    "            if (!causes.add(threw.toString())) {\n"
                    "                return Optional.empty();\n"
                    "            }\n", "")
NOT_DRESSED_AGAIN = (BODY, "        if (undressed == body) {\n", "        if (false) {\n")
LETTING_GO_NOT_CONTAINED = (BODY, "        contained(\"as it died, letting go\", () -> changes.lettingGo(body));\n",
                            "        changes.lettingGo(body);\n")

# Each expectation that fails adds "<what>: <found>, not <expected>" to the detail, in the order the check asks them.
ALIVE = r"bodies of theirs alive {}: 1, not 0"
STAYS_THROUGHOUT = ("^wrong: " + ALIVE.format("after the first try") + "; " + ALIVE.format("once put away") + "; "
                    + ALIVE.format("on its own tick 1 after the come"))
STARTS = {
    "a": {
        "edits": [BINDING_LEFT_OUT, ROLL_BACK_LEFT_OUT],
        "only": True,
        "proofs": [
            ("the binding is left out when the health throws", RETURN, "FAIL",
             r"^wrong: it is steered by the dead body's steering after death 1 / "),
            ("the roll-back is left out", AWAY, "FAIL", STAYS_THROUGHOUT),
        ],
    },
    "b": {
        "edits": [HEALTH_NOT_CONTAINED, REMOVAL_FAILS, LEFT_OVER_STAYS],
        "only": True,
        "proofs": [
            ("the health's throw is not contained", RETURN, "FAIL",
             r"^wrong: no body of theirs stands there after death 1; the lines after death 1: \[Ranger was killed\.[^\]]*"
             r", Ranger has run into a problem and may not respond\.\], not \["),
            ("the body the roll-back could not remove is left standing", AWAY, "FAIL", STAYS_THROUGHOUT),
        ],
    },
    "c": {
        "edits": [RAISED_EACH_TIME, NOT_DRESSED_AGAIN],
        "only": True,
        "proofs": [
            ("the owner is told of the trouble at each try", AWAY, "FAIL",
             r"^wrong: the lines from the come on: \[Ranger is dead\. Resurrection at your respawn point in 00:01, Ranger has run"
             r" into a problem and may not respond\., Ranger is resurrected now at your respawn point\.\], not \[[^\]]*\];"
             r" times its owner was told of the trouble: 2, not 1"),
            ("a body that could not be dressed stays bare", RETURN, "FAIL",
             r"^wrong: what it wears on its head after death 2: AIR, not IRON_HELMET / "),
        ],
    },
    "d": {
        "edits": [REMOVAL_FAILS, LETTING_GO_NOT_CONTAINED],
        "only": True,
        "proofs": [
            ("control: what the roll-back could not remove is out once put away", AWAY, "FAIL",
             "^wrong: " + ALIVE.format("after the first try") + "; " + ALIVE.format("on its own tick 20 after the come")),
            ("a letting go that throws skips the killed line", RETURN, "FAIL",
             r"^wrong: the lines after death 2: \[Ranger has run into a problem and may not respond\., Ranger is resurrected now"
             r" at your respawn point\.\], not \[Ranger was killed\."),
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
