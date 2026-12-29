# Not counted: ten planted faults, issue 115 (#501).
# Usage: python3 faults.py <spikes/body-paper> <output folder> <counted spike-results.tsv>   (--check: only that every edit
# fits once; the environment variable TRIAL_RUN names the Paper job, and only the starts of that run are made)
#        python3 faults.py <spikes/body-paper> <output folder> --normal-start peaceful|operator   (its red proofs)
import os, re, shutil, subprocess, sys
from pathlib import Path

# A row that is there only when a stand-in player was asked something untaught outside any check (#391).
OUTSIDE_ROW = "stand_in_untaught_calls_outside_a_check"

CORE = "../../core/src/main/java/dev/hallonia/spike/core/"
TURNS = CORE + "WayTurns.java"
COMPANION = "src/main/java/dev/hallonia/spike/paper/DemoCompanion.java"
SIX = "follow_six_asking_together_five_start_the_sixth_next_tick"
SHARED = "follow_companions_of_one_server_share_one_search_queue"

# WayTurns.take: ten may start on a tick, so all six do.
TEN_AT_ONCE = (TURNS, "        if (position >= mostAtOnce - startedOnTick) {\n",
               "        if (position >= 2 * mostAtOnce - startedOnTick) {\n")
# DemoCompanion: each companion has turns of its own.
ONE_QUEUE_EACH = (COMPANION, "        this.wayTurns = beds.wayTurns();\n",
                  "        this.wayTurns = WayTurns.unlimited();\n")

STARTS = {
    '115a': {
        'run': 1,
        'only': True,
        'edits': [
            ('src/main/java/dev/hallonia/spike/paper/RequestScreens.java',
             '        }\n        if (!ScreenReaches.covers(player, companion)) {\n',
             '        }\n        if (false) {\n'),
        ],
        'proofs': [
            ('No check of the distance at opening',
             'request_screen_does_not_open_when_the_owner_is_far', 'FAIL', r''),
        ],
    },
    '115b': {
        'run': 2,
        'edits': [
            ('src/main/java/dev/hallonia/spike/paper/RequestScreens.java',
             '                if (ScreenReaches.keepsOpen(screen.player(), screen.companion())) {\n',
             '                if (true) {\n'),
        ],
        'proofs': [
            ('No closing when far',
             'request_screen_closes_when_the_owner_walks_away_and_touches_no_item', 'FAIL', r''),
        ],
    },
    '115c': {
        'run': 3,
        'edits': [
            ('src/main/java/dev/hallonia/spike/paper/RequestScreens.java',
             '        if (shown) {\n            screen.player().closeInventory();\n        }\n',
             ''),
        ],
        'proofs': [
            ('Forgotten without being closed',
             'request_screen_closes_when_the_owner_walks_away_and_touches_no_item', 'FAIL', r''),
        ],
    },
    '115d': {
        'run': 4,
        'edits': [
            ('src/main/java/dev/hallonia/spike/paper/RequestScreens.java',
             '        return screen.player().getOpenInventory().getTopInventory() instanceof MerchantInventory slots\n                && slots.getMerchant() == screen.merchant();\n',
             '        return true;\n'),
        ],
        'proofs': [
            ('Whatever is open counts as ours',
             'request_screen_cancelled_opening_leaves_the_chest_open_when_out_of_reach', 'FAIL', r''),
        ],
    },
    '115e': {
        'run': 5,
        'edits': [
            ('src/main/java/dev/hallonia/spike/paper/RequestScreens.java',
             '                if (failureLogged.add(screen)) {\n                    plugin.getLogger().log(Level.WARNING, "a request screen out of reach could not be closed;"\n                            + " it is tried again each tick", failed);\n                }\n',
             '                throw failed;\n'),
        ],
        'proofs': [
            ('A screen that can not be closed throws every tick',
             'put_away_request_screen_left_open_takes_nothing', 'ERROR', r'IllegalStateException'),
        ],
    },
    '115f': {
        'run': 1,
        'edits': [
            ('src/main/java/dev/hallonia/spike/paper/RequestScreens.java',
             '        if (shown) {\n',
             '        if (shown) {\n            for (org.bukkit.inventory.ItemStack item : screen.player().getOpenInventory().getTopInventory().getContents()) {\n                if (item != null) {\n                    screen.player().getWorld().dropItem(screen.player().getLocation(), item.clone());\n                }\n            }\n'),
        ],
        'proofs': [
            ('The items dropped as well as returned',
             'request_screen_closed_by_the_tick_gives_every_item_back_once_with_room', 'FAIL', r''),
            ('The items dropped as well as returned',
             'request_screen_closed_by_the_tick_with_a_full_inventory_puts_the_rest_on_the_ground_once', 'FAIL', r''),
        ],
    },
    '115g': {
        'run': 2,
        'only': True,
        'edits': [
            ('src/main/java/dev/hallonia/spike/paper/RequestScreens.java',
             '        return companion.tellsItIsDead();\n',
             '        return false;\n'),
        ],
        'proofs': [
            ('A dead companion is not refused',
             'request_screen_does_not_open_beside_a_dead_companion_and_tells_it_is_dead', 'FAIL', r''),
        ],
    },
    '115h': {
        'run': 3,
        'edits': [
            ('src/main/java/dev/hallonia/spike/paper/ScreenReaches.java',
             '        return companion.presence() != Presence.DEAD && covers(owner, companion);\n',
             '        return covers(owner, companion);\n'),
        ],
        'proofs': [
            ('A dead companion keeps the screen open',
             'request_screen_closed_by_the_tick_when_the_companion_dies_gives_every_item_back_once', 'FAIL', r''),
        ],
    },
    '115i': {
        'run': 4,
        'only': True,
        'edits': [
            ('src/main/java/dev/hallonia/spike/paper/RequestScreens.java',
             '                    if (!closeIfStillShown(player.getUniqueId(), screen)) {\n                        return;\n',
             '                    player.closeInventory();\n                    if (false) {\n                        return;\n'),
        ],
        'proofs': [
            ('The finished order closes whatever is open',
             'request_screen_order_task_leaves_a_chest_open_that_replaced_the_screen', 'FAIL', r''),
        ],
    },
    '115j': {
        'run': 5,
        'only': True,
        'edits': [
            ('src/main/java/dev/hallonia/spike/paper/RequestScreens.java',
             '        if (companion.presence() == Presence.AWAY || body == null) {\n',
             '        if (false) {\n'),
        ],
        'proofs': [
            ('The pick does not ask whether the body is there',
             'loop_request_screen_smelt_line_to_a_companion_away_throws_nothing', 'FAIL', r''),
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


def normal_start_red(root, out, fault):
    """Whether the check of the normal start fails on a plugin with this fault, by the line meant for it alone."""
    out.mkdir(parents=True, exist_ok=True)
    edits = fault["edits"]
    originals = {file: (root / file).read_bytes() for file, _, _ in edits}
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
