# Not counted: the starts with planted faults for #482 (step 4 of #434) at 7182198cecbf4805dc640862623ef316bf5ae6cf.
# Each start holds one fault that the check named beside it must see.
# Usage: python3 faults.py <spikes/body-paper> <output folder> <counted spike-results.tsv>   (--check: only that every edit
# fits once; the environment variable TRIAL_RUN names the Paper job, and only the starts of that run are made)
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
    # a: the kit is given in place of an empty pack
    '482a': {
        'run': 1,
        'only': True,
        'edits': [
            ('../../core/src/main/java/dev/hallonia/spike/core/RecordAtJoin.java',
             '        M made = maker.asItWent(Restored.of(empty, decode), empty);\n',
             '        M made = maker.withItsKit();\n'),
        ],
        'proofs': [('the kit is given in place of an empty pack',
                    'join_with_a_pack_it_cannot_read_comes_with_nothing', 'FAIL', r'')],
    },
    # b: the owner is never told
    '482b': {
        'run': 2,
        'only': True,
        'edits': [
            ('src/main/java/dev/hallonia/spike/paper/LiveRecord.java',
             '            tellsOfThePackThatCouldNotBeRead(companion);\n',
             ''),
        ],
        'proofs': [('the owner is never told',
                    'join_with_a_pack_it_cannot_read_tells_the_owner_once', 'FAIL', r'')],
    },
    # c: the log line leaves out the owner
    '482c': {
        'run': 3,
        'only': True,
        'edits': [
            ('../../core/src/main/java/dev/hallonia/spike/core/JoinLines.java',
             '        return "the saved pack of " + owner + " cannot be read, and the companion came with an empty pack and no kit:"\n',
             '        return "the saved pack of an owner cannot be read, and the companion came with an empty pack and no kit:"\n'),
        ],
        'proofs': [('the log line leaves out the owner',
                    'join_with_a_pack_it_cannot_read_logs_one_line', 'FAIL', r'')],
    },
    # d: the keeper is closed after the first record, so nothing given later is saved
    '482d': {
        'run': 4,
        'only': True,
        'edits': [
            ('../../core/src/main/java/dev/hallonia/spike/core/RecordKeeper.java',
             '            });\n            state = State.OPEN;\n            return oldBytes.getFirst().get();\n',
             '            });\n            state = State.CLOSED;\n            return oldBytes.getFirst().get();\n'),
        ],
        'proofs': [('the keeper is closed after the first record, so nothing given later is saved',
                    'join_with_a_pack_it_cannot_read_keeps_what_is_given_after', 'FAIL', r'')],
    },
    # e: Planted fault e: the old bytes are dropped, not set aside
    '482e': {
        'run': 5,
        'only': True,
        'edits': [
            ('src/main/java/dev/hallonia/spike/paper/PlayerRecord.java',
             '            owner.set(asideKey, PersistentDataType.TAG_CONTAINER, old);\n',
             ''),
        ],
        'proofs': [('Planted fault e: the old bytes are dropped, not set aside',
                    'join_with_a_pack_it_cannot_read_sets_the_old_bytes_aside', 'FAIL', r'')],
    },
    # f: Planted fault f: the log line does not say that it replaces an earlier set-aside record (Refs #434, #478)
    '482f': {
        'run': 1,
        'only': True,
        'edits': [
            ('src/main/java/dev/hallonia/spike/paper/PlayerRecord.java',
             '                    + (earlier ? ", replacing an earlier one set aside" : "");\n',
             '                    + "";\n'),
        ],
        'proofs': [('Planted fault f: the log line does not say that it replaces an earlier set-aside record (Refs #434, #478)',
                    'join_with_a_pack_it_cannot_read_logs_one_line', 'FAIL', r'')],
    },
    # g: Planted fault g: a second login on an unreadable pack is told the line of a failed save (Refs #434, #478)
    '482g': {
        'run': 2,
        'only': True,
        'edits': [
            ('src/main/java/dev/hallonia/spike/paper/LiveRecord.java',
             '                join.takeTheOwnerLine().orElseGet(() -> JoinLines.asAtTheLastSave(maker.name()))), inMemory::dress);\n',
             '                Optional.<String>empty().orElseGet(() -> JoinLines.asAtTheLastSave(maker.name()))), inMemory::dress);\n'),
        ],
        'proofs': [('Planted fault g: a second login on an unreadable pack is told the line of a failed save (Refs #434, #478)',
                    'second_login_on_a_pack_it_cannot_read_comes_empty_and_says_why', 'FAIL', r'')],
    },
    # h: Planted fault h: a stack altered in place that is worn is taken for the one kept (Refs #434, #478)
    '482h': {
        'run': 3,
        'only': True,
        'edits': [
            ('src/main/java/dev/hallonia/spike/paper/ItemBytes.java',
             "    /** What changed since the last write, over the game's items: a changed stack only is encoded again. */\n    static ChangedSlots<ItemStack> changes() {\n        return new ChangedSlots<>(ItemStack::clone, ItemStack::equals, ItemBytes::write);\n    }\n",
             "    /** What changed since the last write, over the game's items: a changed stack only is encoded again. */\n    /** Planted fault: a stack that is worn (damaged) now is taken for the one kept, whatever else changed in it. */\n    private static boolean sameButForWear(ItemStack kept, ItemStack now) {\n        return kept.equals(now) || kept.getType() == now.getType() && kept.getAmount() == now.getAmount()\n                && now.getItemMeta() instanceof org.bukkit.inventory.meta.Damageable worn && worn.getDamage() > 0;\n    }\n\n    static ChangedSlots<ItemStack> changes() {\n        return new ChangedSlots<>(ItemStack::clone, ItemBytes::sameButForWear, ItemBytes::write);\n    }\n"),
        ],
        'proofs': [('Planted fault h: a stack altered in place that is worn is taken for the one kept (Refs #434, #478)',
                    'join_a_stack_altered_in_place_is_in_the_record_by_the_next_look', 'FAIL', r'')],
    },
    # i: Fault a: the plugin's stop leaves out its last write
    '482i': {
        'run': 4,
        'only': True,
        'edits': [
            ('src/main/java/dev/hallonia/spike/paper/DemoMode.java',
             '    private void writeForTheLastTime(UUID ownerId, DemoCompanion companion, boolean closeScreens) {\n        EachTried.all(List.of(\n',
             '    private void writeForTheLastTime(UUID ownerId, DemoCompanion companion, boolean closeScreens) {\n        if (closeScreens) {\n            // The fault: the stop closes the screens and goes, with no settling and no last write.\n            companion.closeScreens(requests);\n            return;\n        }\n        EachTried.all(List.of(\n'),
        ],
        'proofs': [("Fault a: the plugin's stop leaves out its last write",
                    'stop_with_a_stack_in_hand_keeps_every_item_once', 'FAIL', r'')],
    },
    # j: Fault b: the tick's write is made after the game's save of its own tick
    '482j': {
        'run': 5,
        'only': True,
        'edits': [
            ('src/main/java/dev/hallonia/spike/paper/DemoMode.java',
             '        for (UUID ownerId : List.copyOf(seats.keySet())) {\n            steps.run(() -> moveEnded(ownerId));\n            steps.run(() -> written(ownerId, OwnerRecord::writeSettled));\n        }\n        steps.passOn();\n',
             '        for (UUID ownerId : List.copyOf(seats.keySet())) {\n            steps.run(() -> moveEnded(ownerId));\n        }\n        steps.passOn();\n'),
            ('src/main/java/dev/hallonia/spike/paper/DemoMode.java',
             '    }\n\n    @EventHandler\n    public void onJoin(PlayerJoinEvent event) {\n',
             "    }\n\n    /** The fault: the tick's write is made at the end of the server's tick, which is after the game's saves of it. */\n    @EventHandler\n    public void onTickEnd(com.destroystokyo.paper.event.server.ServerTickEndEvent event) {\n        EachTried steps = new EachTried();\n        for (UUID ownerId : List.copyOf(seats.keySet())) {\n            steps.run(() -> written(ownerId, OwnerRecord::writeSettled));\n        }\n        steps.passOn();\n    }\n\n    @EventHandler\n    public void onJoin(PlayerJoinEvent event) {\n"),
        ],
        'proofs': [("Fault b: the tick's write is made after the game's save of its own tick",
                    'kill_after_a_save_keeps_pack_and_inventory_as_saved', 'FAIL', r'')],
    },
    # k: Fault c: the record is also kept in a file that a kill does not undo, and read first
    '482k': {
        'run': 1,
        'only': True,
        'edits': [
            ('src/main/java/dev/hallonia/spike/paper/LiveRecord.java',
             '            public Reading read() {\n                return stored.read(player.getPersistentDataContainer());\n',
             '            public Reading read() {\n                java.nio.file.Path side = sideFile(player);\n                if (java.nio.file.Files.exists(side)) {\n                    try {\n                        player.getPersistentDataContainer().readFromBytes(java.nio.file.Files.readAllBytes(side),\n                                false);\n                    } catch (java.io.IOException failed) {\n                        throw new java.io.UncheckedIOException(failed);\n                    }\n                }\n                return stored.read(player.getPersistentDataContainer());\n'),
            ('src/main/java/dev/hallonia/spike/paper/LiveRecord.java',
             '            public RecordKeeper.Built build(CompanionRecord record, OptionalInt ofTry) {\n                return stored.build(player.getPersistentDataContainer(), record, door.bound(), markOf(ofTry));\n            }\n',
             '            public RecordKeeper.Built build(CompanionRecord record, OptionalInt ofTry) {\n                RecordKeeper.Built built = stored.build(player.getPersistentDataContainer(), record, door.bound(),\n                        markOf(ofTry));\n                return new RecordKeeper.Built(built.written(), () -> {\n                    built.set().run();\n                    try {\n                        java.nio.file.Files.write(sideFile(player), player.getPersistentDataContainer()\n                                .serializeToBytes());\n                    } catch (java.io.IOException failed) {\n                        throw new java.io.UncheckedIOException(failed);\n                    }\n                });\n            }\n'),
            ('src/main/java/dev/hallonia/spike/paper/LiveRecord.java',
             '\n    private Optional<SavedMark> markOf(OptionalInt ofTry) {\n',
             '\n    /** A fault: where a kill does not undo the record. */\n    private static java.nio.file.Path sideFile(Player player) {\n        return java.nio.file.Path.of("plugins", "HalloniaBodySpike", "side-" + player.getUniqueId());\n    }\n\n    private Optional<SavedMark> markOf(OptionalInt ofTry) {\n'),
        ],
        'proofs': [('Fault c: the record is also kept in a file that a kill does not undo, and read first',
                    'kill_after_a_change_no_save_saw_keeps_the_save_before', 'FAIL', r'')],
    },
    # o: Fault o for #482: a shift-click is measured over the 36 slots of storage, not the 45 of the window
    '482o': {
        'run': 2,
        'only': True,
        'edits': [
            ('src/main/java/dev/hallonia/spike/paper/PackDoor.java',
             '        int slots = move == CompanionPack.Door.Move.SHIFT_CLICK ? real.getSize() : CompanionPack.STORAGE_SLOTS;\n',
             '        int slots = CompanionPack.STORAGE_SLOTS;\n'),
        ],
        'proofs': [('Fault o for #482: a shift-click is measured over the 36 slots of storage, not the 45 of the window',
                    'door_asks_where_the_item_goes', 'FAIL', r'')],
    },
    # p: Fault p for #482: MONITOR leaves a key to the game by the pack being in doubt, not by the event
    '482p': {
        'run': 3,
        'only': True,
        'edits': [
            ('src/main/java/dev/hallonia/spike/paper/PackRecordEvents.java',
             '            if (!leftToTheGame.remove(event)) {\n',
             '            leftToTheGame.remove(event);\n            if (!((CompanionPack) event.getInventory().getHolder()).moves().inDoubt()) {\n'),
        ],
        'proofs': [('Fault p for #482: MONITOR leaves a key to the game by the pack being in doubt, not by the event',
                    'pack_off_hand_key_that_throws_is_undone_and_recorded_or_leaves_items_in_doubt', 'FAIL', r'')],
    },
    # q: Fault q for #482: the record is closed at the join of a login that waits for a left-over body
    '482q': {
        'run': 4,
        'only': True,
        'edits': [
            ('src/main/java/dev/hallonia/spike/paper/DemoMode.java',
             '                    if (session.loginWaits(ownerId)) {\n',
             '                    if (false) {\n'),
        ],
        'proofs': [('Fault q for #482: the record is closed at the join of a login that waits for a left-over body',
                    'join_after_a_body_that_would_not_go_waits_and_brings_the_pack', 'FAIL', r'')],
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
    for name, start in STARTS.items():
        if start["run"] == run and not one_start(root, out, name, start, counted, say):
            break


if __name__ == "__main__":
    main()
