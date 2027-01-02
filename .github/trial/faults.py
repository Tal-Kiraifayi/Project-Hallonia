# Not counted: planted faults of the job that goes on after a death and of the death's line (Book of Life, step 2b, branch
# feat/job-after-death, which holds feat/book-log too). One start in run 1, two each in runs 2 to 4. Twenty-one results
# expected, all SHOWN: 5 (r1; the fifth, a held-back line out of order, came with faults-rez3.py), 1 (r2), 2 (r3), 7 (r4), 1 (r5), 2 (r6) and 3 (r7, the mends after the reviews of #576; the
# mend of a death just before fresh has its fault in r4). What an order that waits at the death does,
# the order of the backlog and its room, and the counts in the book are the unit tests' (WorkloadTest, BacklogTest, DiaryTest).
# Usage: as faults-main3.py, whose form, helpers and red proofs of the normal start (#510) this keeps.
import os, re, shutil, subprocess, sys
from pathlib import Path

# A row that is there only when a stand-in player was asked something untaught outside any check (#391).
OUTSIDE_ROW = "stand_in_untaught_calls_outside_a_check"

PAPER = "src/main/java/dev/hallonia/spike/paper/"
CORE = "../../core/src/main/java/dev/hallonia/spike/core/"
BOOK_READS = PAPER + "BookReads.java"
COMPANION = PAPER + "DemoCompanion.java"
WORKLOAD = PAPER + "workload/Workload.java"
DEATH_NOTE = PAPER + "DeathNote.java"
MAKER = PAPER + "CompanionMaker.java"
DEMO = PAPER + "DemoMode.java"
ONCE = "job_after_death_goes_on_once_near_its_owner"
TWICE = "job_after_death_goes_on_after_two_deaths_in_a_row"
TREE = "job_after_death_ends_by_itself_if_its_tree_is_gone"
HOLD = "job_after_death_waits_if_its_owner_says_hold_while_it_is_dead"
ON_HOLD = "job_after_death_goes_on_also_if_it_was_on_hold_before"
BOOK = "companion_book_tells_a_death_and_a_return"
DROPPED = "job_after_death_dropped_while_dead_leaves_it_on_hold"
TYPED = "decision_log_follow_and_hold_typed_quickly_are_counted"
DIARY_READER = CORE + "loop/DiaryReader.java"
ORDER_PACE = CORE + "loop/TypedOrderPace.java"
LOOP = CORE + "loop/Loop.java"

# 'run' is the Paper job that makes the start. No proof is decided by another fault of its start.
STARTS = {
    # As before this step: a death forgets the work. Every check in which the job goes on waits for it in vain. And a typed
    # order held back is written before a line of its own companion's only, so after another owner's that came later.
    'r1': {
        'run': 1,
        'edits': [
            (COMPANION, "parts.run(work::died);", "parts.run(work::forgetAll);"),
            (LOOP, "        writeHeldBack();\n        game.log(line);\n",
             "        if (companions.containsKey(line.companion())) {\n            writeHeldBack();\n        }\n"
             "        game.log(line);\n"),
        ],
        'proofs': [
            ("A death forgets the job", ONCE, 'FAIL', r"timed out; .*companion_returned.*; steps 5 of 20"),
            ("Two deaths forget the job", TWICE, 'FAIL', r"timed out; .*companion_returned.*; steps 5 of 20"),
            ("A death forgets the tree", TREE, 'FAIL', r"timed out; "),
            ("A death forgets the job that was told to wait", HOLD, 'FAIL', r"timed out; wrong \[the jobs waiting: 0, not 1\]"),
            ("A held-back order comes after another owner's later line", TYPED, 'FAIL',
             r"the count and the other owner's line: \[error, order_typed\], not \[order_typed, error\]"),
        ],
    },
    # It works as soon as it is back, far from its owner: row 2 then sets the job aside, and nothing takes it up again.
    'r2': {
        'run': 2,
        'edits': [(WORKLOAD, "        onTheWayBack = true;\n", "")],
        'proofs': [
            ("It does not wait until it is near its owner", ONCE, 'FAIL', r"(timed out; |a step was done far from its owner)"),
        ],
    },
    # The death is told again as its owner quits or the server stops.
    'r3': {
        'run': 3,
        'edits': [
            (COMPANION, "        if (dead != toldDead) {\n", "        if (dead != null) {\n"),
        ],
        'proofs': [
            ("A death is told twice", "decision_log_death_told_at_its_tick_is_not_told_at_the_quit", 'FAIL',
             r"the lines: \[companion_died, companion_died\], not \[companion_died\]"),
            ("A death is told again as the server stops", "job_after_death_is_over_once_the_server_stops", 'FAIL',
             r"the lines: \[companion_died, companion_died\], not \[companion_died\]"),
        ],
    },
    # The work is forgotten before a death in the same tick is told; the pause of the book is silent; on hold it does not
    # walk back to its owner; a second death before it goes on names no job; and an order before its first tick dead
    # changes its work before the death is told.
    'r4': {
        'run': 4,
        'edits': [
            (COMPANION, "        parts.run(this::beforeItsEndIsTold);\n", ""),
            (BOOK_READS, "            lastTold.getOrDefault(ownerId, List.of()).forEach(owner);\n", ""),
            (COMPANION, "        if (work.walksBackToItsOwner()) {\n", "        if (false) {\n"),
            (DEATH_NOTE, "companion.workload().inHandOrKeptOverADeath()", "companion.workload().inHand()"),
            (COMPANION, "        tellDeathBeforeItsWorkChanges();\n        return refuses", "        return refuses"),
            (COMPANION, "        tellDeathBeforeItsWorkChanges();\n        if (pack", "        if (pack"),
        ],
        'proofs': [
            ("A death in the tick of fresh names no job", "decision_log_death_just_before_fresh", 'FAIL',
             r"the job: null, not "),
            ("A death in the tick it leaves is not told then", "decision_log_death_just_before_it_leaves", 'FAIL',
             r"the lines: \[\], not \[companion_died\]"),
            ("The book asked for again in the pause tells nothing", BOOK, 'FAIL',
             r"the owner heard: \[Ranger's book, the newest last:(?![^\]]*Ranger's book)[^\]]*\], not "),
            ("On hold before the job, it stays at its bed", ON_HOLD, 'FAIL', r"timed out; .*companion_returned"),
            ("A second death before it goes on names no job", TWICE, 'FAIL', r"the job in a death's line: null, not "),
            ("A hold just after its death takes the job out of the line", "decision_log_death_just_before_a_hold", 'FAIL',
             r"the job: null, not "),
            ("A new job just after its death is the one in the line", "decision_log_death_just_before_a_new_job", 'FAIL',
             r"the job: \{[^}]*other chores"),
        ],
    },
    # A hold typed while it is dead does not hold the work back.
    'r5': {
        'run': 4,
        'edits': [
            (WORKLOAD, "    private List<Effect> obeyNow(Worker worker, Runnable standing) {\n        workingOffBacklog = false;\n",
             "    private List<Effect> obeyNow(Worker worker, Runnable standing) {\n"),
        ],
        'proofs': [
            ("A hold while it is dead does not hold the job", HOLD, 'FAIL', r"the job was done after the resume only: false, not true"),
        ],
    },
    # A dead companion is kept over its owner's leave as over a second login's, and the one made fresh is given its job.
    'r6': {
        'run': 2,
        'edits': [
            (DEMO, "            if (kicked.takeAtQuit(ownerId)) {\n",
             "            if (kicked.takeAtQuit(ownerId)\n"
             "                    || session.companionOf(ownerId).filter(DemoCompanion::isDeadOrReturning).isPresent()) {\n"),
            (MAKER, "            old.settlesForFresh();\n",
             "            old.workload().waiting().forEach(job -> next.start(job.errand()));\n"
             "            old.settlesForFresh();\n"),
        ],
        'proofs': [
            ("The job goes on although its owner left", "job_after_death_is_over_once_its_owner_leaves", 'FAIL',
             r"the steps done: 20, not "),
            ("The job goes on in the companion made fresh", "job_after_death_is_over_with_fresh", 'FAIL',
             r"the steps done: 20, not "),
        ],
    },
    # A hold is overridden with no job left; a read ends at once at its bound; and every follow and hold typed is written.
    'r7': {
        'run': 3,
        'edits': [
            (WORKLOAD, "workingOffBacklog && !backlog.isEmpty());", "workingOffBacklog);"),
            (DIARY_READER, "MOST_BYTES = 64L * 1024 * 1024;", "MOST_BYTES = 1;"),
            (ORDER_PACE, "return written >= MOST_IN_A_MINUTE && !isANewMinute(now);", "return false;"),
        ],
        'proofs': [
            ("With its job dropped it walks to its owner from a hold", DROPPED, 'FAIL',
             r"it is where it came back: false, not true"),
            ("A book whose read was cut off at once can't be read", BOOK, 'FAIL', r"Ranger's book can't be read now"),
            ("Every follow and hold typed has its line", TYPED, 'FAIL', r"the orders' lines: 30, not 11"),
        ],
    },
}

# The red proofs of normal_start_check.py, which has no row in the results. Each fault is caught by one line of that
# check, named here, and 'said' is all it may say: that problem and no other, and what it saw of the other fact.
NORMAL_START_CHECK = "normal_start_check.py"
DEMO_MODE = "src/main/java/dev/hallonia/spike/paper/DemoMode.java"
NORMAL_START_FAULTS = {
    # The server is prepared as the demo does it.
    'peaceful': {
        'what': 'The normal start makes every world peaceful',
        'line': 'difficulty',
        'edits': [
            (DEMO_MODE,
             '        if (mode == StartMode.DEMO) {\n            prepareTheServerForTesters();\n',
             '        if (true) {\n            prepareTheServerForTesters();\n'),
        ],
        'said': r'^normal start check: FAIL: the difficulty was (\w+) without the plugin and Peaceful with it\.'
                r' Seen: difficulty \1 without the plugin and Peaceful with it; operators 0 and 0$',
    },
    # A made-up id that nobody has, made an operator by the start itself: a join is not seen by that check.
    'operator': {
        'what': 'The normal start makes an offline player an operator',
        'line': 'operators',
        'edits': [
            (DEMO_MODE,
             '    void start() {\n        if (mode == StartMode.DEMO) {\n',
             '    void start() {\n        Bukkit.getOfflinePlayer(java.util.UUID.fromString('
             '"00000000-0000-4000-8000-000000000001")).setOp(true);\n        if (mode == StartMode.DEMO) {\n'),
        ],
        'said': r'^normal start check: FAIL: the operator list changed with no flag\.'
                r' Seen: difficulty (\w+) without the plugin and \1 with it; operators 0 and 1$',
    },
    # The plugin's own start-up opens the port as the demo's does: the check in the server's run doesn't go that way.
    'ai-port': {
        'what': 'The normal start opens the AI port as the demo does',
        'line': 'AI port',
        'edits': [
            ("src/main/java/dev/hallonia/spike/paper/CompanionPlugin.java",
             '        startAiLoop(mode);\n', '        startAiLoop(StartMode.DEMO);\n'),
        ],
        'said': r'^normal start check: FAIL: something listens on the AI port in a normal start with no setting'
                r'(?!.*(the difficulty was|operator list changed))',
    },
}
# The judge's own line for a check, whole (spikes/check_results.py).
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


def normal_start_red(root, out, fault):
    """Whether the check of the normal start fails on a plugin with this fault, by the line meant for it alone."""
    out.mkdir(parents=True, exist_ok=True)
    edits = fault["edits"]
    originals = untouched(root, edits)
    told = out / "gradle.txt"
    status = None
    try:
        for file, text in edited(root, edits).items():
            (root / file).write_text(text, encoding="utf-8", newline="\n")
        with open(told, "w", encoding="utf-8") as gradle:
            status = subprocess.run(["./gradlew", "--console=plain", "normalStartCheck"], cwd=root, stdout=gradle,
                                    stderr=subprocess.STDOUT, timeout=720).returncode
    except subprocess.TimeoutExpired:
        pass
    finally:
        for file, content in originals.items():
            (root / file).write_bytes(content)
    text = told.read_text(encoding="utf-8", errors="replace")
    lines = re.findall(r"^normal start check: .*$", text, re.M)
    shown = status not in (None, 0) and len(lines) == 1 and re.search(fault["said"], lines[0])
    report = (f"{fault['what']}: {'SHOWN, caught by the' if shown else 'NOT SHOWN by the'} {fault['line']} line; exit status"
              f" {'none, ended after 12 minutes' if status is None else status}; the check said: {lines or 'nothing'}")
    (out / "result.txt").write_text(report + "\n", encoding="utf-8")
    print(report, flush=True)
    if not lines:
        print(text[-4000:])
    return bool(shown)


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
    # A commit without that check has nothing for its fault to be put in.
    if (root / NORMAL_START_CHECK).is_file():
        for fault in NORMAL_START_FAULTS.values():
            edited(root, fault["edits"])
    if "--check" in sys.argv:
        print(f"every edit fits once; {workflow_loads()}")
        return
    out = Path(sys.argv[2]).resolve()
    if "--normal-start" in sys.argv:
        sys.exit(0 if normal_start_red(root, out, NORMAL_START_FAULTS[sys.argv[4]]) else 1)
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
