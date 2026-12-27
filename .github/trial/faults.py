# Not counted: the two starts with a fault for the reload checks of #333 (HAL-DEF-17, pull request #460) at
# e66e63f45dc995c694b914d811a3558a558092a1. The reload job runs the three reload checks alone (-Preload, counted pass,
# all three must PASS), then these starts, 12 minutes at most each, each with -Preload: "stale" (the book keeps what it read
# once: all three checks FAIL) and "adds_only" (a reload keeps the old formulas beside the new: the changed and the removed
# recipe FAIL, the added one still passes) and "skips_the_change" (only the listener call that first sees the changed recipe is
# skipped: the changed recipe FAILs, the others pass). The starts of earlier runs are removed.
# Usage: python3 faults.py <spikes/body-paper> <output folder> <counted spike-results.tsv>   (--check: only that every edit
# fits once; the environment variable TRIAL_RUN names the Paper job, and only the starts of that run are made)
import os, re, shutil, subprocess, sys
from pathlib import Path

# A row that is there only when a stand-in player was asked something untaught outside any check (#391).
OUTSIDE_ROW = "stand_in_untaught_calls_outside_a_check"
LEAVE_CHECK = "loop_ai_app_not_closed_or_never_attached_companion_stays"
LEAVE_FILE = "src/headless/java/dev/hallonia/spike/paper/AiLeaveChecks.java"

AWAY_CHECKS = "src/headless/java/dev/hallonia/spike/paper/AwayOrderChecks.java"
# Right after the companion's own tick found the body gone, where the five typed words race the 200th own tick: 3 s is 60 ticks
# owed, past the burst a thread could lose by, and short of the check's 10 s.
STALL_AFTER_THE_BODY_WENT = (AWAY_CHECKS, "            untilItsOwnTickSawTheBodyGo();\n            requestQueued(\"fetch wood\");\n            Typed fiveWords",
                             "            untilItsOwnTickSawTheBodyGo();\n"
                             "            onMain(() -> { try { Thread.sleep(3000); } catch (InterruptedException interrupted) "
                             "{ Thread.currentThread().interrupt(); } });\n"
                             "            requestQueued(\"fetch wood\");\n            Typed fiveWords")

RECIPE_BOOK = "src/main/java/dev/hallonia/spike/paper/RecipeBook.java"
RELOAD = ["./gradlew", "--console=plain", "headlessChecks", "-Preload"]
ADDED = "recipe_reload_refresh"
CHANGED = "recipe_reload_changed_recipe_replaces_the_old"
REMOVED = "recipe_reload_removed_recipe_is_no_longer_planned_or_offered"

STARTS = {
    # The book keeps its old instance: the listener hears the reload and does nothing (as before #392). The changed and the
    # removed check stop before the change: the old recipes were never in the book.
    "stale": {"platform": "reload", "run": 1, "edits": [(RECIPE_BOOK, "ofServer.read(Bukkit.recipeIterator());", "// stale: the book keeps what it read once")],
              "command": RELOAD, "only": True, "proofs": [
        ("an added recipe, the book never refreshed", ADDED, "FAIL",
         r"^live=true cached=false; formulas for bedrock: 0 before, 0 from the book after, 0 from the book held since before$"),
        ("a changed recipe, the old one never in the book", CHANGED, "FAIL",
         r"^before the change, the book gives 0 formula\(s\)\[\]; offered: 0; plan for 1 barrier from 3 dirt: refused"),
        ("a removed recipe, the old one never in the book", REMOVED, "FAIL",
         r"^before the change, the book gives 0 formula\(s\) for command_block and 0 for structure_void; "
         r"offered for command_block: 0; plan for 1 command_block from 1 dirt: refused$")]},
    # A reload only adds: what the book read before stays, and what is new comes beside it.
    "adds_only": {"platform": "reload", "run": 1, "edits": [(RECIPE_BOOK, "crafts = crafted;\n        smelts = smelted;",
        "if (crafts != null) {\n            crafts.forEach((made, old) -> crafted.merge(made, old, (fresh, was) -> {\n"
        "                List<Formula> both = new ArrayList<>(fresh);\n                both.addAll(was);\n"
        "                return both;\n            }));\n        }\n        crafts = crafted;\n        smelts = smelted;")],
              "command": RELOAD, "only": True, "proofs": [
        ("a changed recipe, the old one kept beside the new", CHANGED, "FAIL",
         r"^reload done; the book gives 2 formula\(s\)\[ \[yield 3 from .*\], \[yield 1 from \{\[dirt\]=1\}\]\]; "
         r"offered once and not for dirt: false;"),
        ("a removed recipe, still there", REMOVED, "FAIL",
         r"^reload done; the book gives 1 formula\(s\) for command_block and 2 for structure_void; offered for command_block: 1; "
         r"plan for 1 command_block from 1 dirt: 1 step\(s\);")]},
    # Only the listener call that first sees the changed recipe is skipped; the removed check's reload then heals the book.
    "skips_the_change": {"platform": "reload", "run": 1, "edits": [
        (RECIPE_BOOK, "        @EventHandler\n        public void onReloaded(ServerResourcesReloadedEvent event) {\n            if (ofServer != null) {",
         "        private static boolean skipped;\n\n        @EventHandler\n        public void onReloaded(ServerResourcesReloadedEvent event) {\n"
         "            boolean seen = false;\n            for (Iterator<Recipe> it = Bukkit.recipeIterator(); it.hasNext();) {\n"
         "                if (it.next() instanceof ShapelessRecipe s && s.getKey().toString().equals(\"hallonia_reload_changed:barrier\")"
         " && s.getResult().getAmount() == 3) {\n                    seen = true;\n                }\n            }\n"
         "            if (seen && !skipped) {\n                skipped = true;\n                return;\n            }\n"
         "            if (ofServer != null) {")],
              "command": RELOAD, "only": True, "proofs": [
        ("a changed recipe, the listener skipped the call that first saw it", CHANGED, "FAIL",
         r"^reload done; the book gives 1 formula\(s\)\[ \[yield 1 from \{\[dirt\]=1\}\]\]; offered once and not for dirt: false; "
         r"plan for 3 barrier from 3 dirt, 1 cobblestone and 1 sand: 1 step\(s\), first 3 craft\(s\)")]},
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
            command = start.get("command") or ["./gradlew", "--console=plain", "headlessChecks"]
            status = subprocess.run(command, cwd=root, stdout=gradle,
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


def workflow_loads():
    """The trial workflow must parse, with BASELINE and RELOAD_COMMIT under env and its jobs (run 60 lost its env line).

    For use before a push, from .github/trial. A job moves this script out of the tested tree first, where no workflow
    stands beside it (run 61), and has no need of it: the workflow is running already."""
    here = Path(__file__).resolve().parent
    if (here.name, here.parent.name) != ("trial", ".github"):
        return "the workflow is not checked from here"
    import yaml
    path = here.parent / "workflows" / "server-checks-trial.yml"
    doc = yaml.safe_load(path.read_text(encoding="utf-8"))
    env = doc.get("env") or {}
    for name in ("BASELINE", "RELOAD_COMMIT"):
        if not re.fullmatch(r"[0-9a-f]{40}", str(env.get(name, ""))):
            sys.exit(f"{path.name}: env.{name} is missing or not a full sha")
    if not doc.get("jobs"):
        sys.exit(f"{path.name}: no jobs")
    return "the workflow loads with env.BASELINE, env.RELOAD_COMMIT and jobs"


def main():
    root = Path(sys.argv[1]).resolve()
    for start in STARTS.values():
        edited(root, start["edits"])
    if "--check" in sys.argv:
        print(f"every edit fits once; {workflow_loads()}")
        return
    out = Path(sys.argv[2]).resolve()
    out.mkdir(parents=True, exist_ok=True)
    counted = rows(Path(sys.argv[3]))

    def say(line):
        print(line, flush=True)
        with open(out / "report.txt", "a", encoding="utf-8") as report:
            report.write(line + "\n")

    run = int(os.environ.get("TRIAL_RUN", "0"))
    platform = os.environ.get("TRIAL_PLATFORM", "paper")
    for name, start in STARTS.items():
        if start["run"] == run and start.get("platform", "paper") == platform and not one_start(root, out, name, start, counted, say):
            break


if __name__ == "__main__":
    main()
