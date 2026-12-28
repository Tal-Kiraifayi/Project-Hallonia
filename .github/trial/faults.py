# Not counted: twelve planted faults for the live twins of the record checks (#490) at 440f21c17cebd24844745b7d4a5c6b35ada5bc76.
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
    # a: Planted fault a, never pushed: LiveRecord.write says HELD and writes nothing
    'livea': {
        'run': 1,
        'only': True,
        'edits': [
            ('src/main/java/dev/hallonia/spike/paper/LiveRecord.java',
             '        return outcomeOf(keeper.compareAndWrite(pack.forAWrite(companion, player).asPack(false)));\n',
             '        return companion != null ? WriteOutcome.HELD\n                : outcomeOf(keeper.compareAndWrite(pack.forAWrite(companion, player).asPack(false)));\n'),
        ],
        'proofs': [('Planted fault a, never pushed: LiveRecord.write says HELD and writes nothing',
                    'live_record_shift_click_with_room_for_one', 'FAIL', r''),
                   ('Planted fault a, never pushed: LiveRecord.write says HELD and writes nothing',
                    'live_record_after_each_click', 'FAIL', r''),
                   ('Planted fault a, never pushed: LiveRecord.write says HELD and writes nothing',
                    'live_record_while_leaving_and_put_away', 'FAIL', r''),
                   ('Planted fault a, never pushed: LiveRecord.write says HELD and writes nothing',
                    'live_record_pack_internal_move_is_in_the_record_when_the_packet_is_done', 'FAIL', r''),
                   ('Planted fault a, never pushed: LiveRecord.write says HELD and writes nothing',
                    'live_record_pack_internal_move_trace_has_a_write_before_the_move', 'FAIL', r''),
                   ('Planted fault a, never pushed: LiveRecord.write says HELD and writes nothing',
                    'live_record_worn_piece_at_the_exact_bound_goes_on_and_one_byte_more_does_not', 'FAIL', r''),
                   ('Planted fault a, never pushed: LiveRecord.write says HELD and writes nothing',
                    'live_hand_over_is_in_the_record_when_the_click_is_done', 'FAIL', r''),
                   ('Planted fault a, never pushed: LiveRecord.write says HELD and writes nothing',
                    'live_kit_is_in_the_record_when_the_command_is_done', 'FAIL', r''),
                   ('Planted fault a, never pushed: LiveRecord.write says HELD and writes nothing',
                    'live_hunger_give_is_in_the_record_when_the_command_is_done', 'FAIL', r''),
                   ('Planted fault a, never pushed: LiveRecord.write says HELD and writes nothing',
                    'live_fresh_with_a_queued_screen_task', 'FAIL', r''),
                   ('Planted fault a, never pushed: LiveRecord.write says HELD and writes nothing',
                    'live_door_asks_where_the_item_goes', 'FAIL', r''),
                   ('Planted fault a, never pushed: LiveRecord.write says HELD and writes nothing',
                    'live_number_key_stack_made_in_an_empty_hotbar_is_in_the_file_when_the_packet_is_done', 'FAIL', r''),
                   ('Planted fault a, never pushed: LiveRecord.write says HELD and writes nothing',
                    'live_number_key_hotbar_stack_changed_by_a_handler_is_in_the_file_when_the_packet_is_done', 'FAIL', r''),
                   ('Planted fault a, never pushed: LiveRecord.write says HELD and writes nothing',
                    'live_pack_key_exchange_is_exact_on_both_sides_of_the_file', 'FAIL', r''),
                   ('Planted fault a, never pushed: LiveRecord.write says HELD and writes nothing',
                    'live_pack_key_exchange_is_made_once_or_not_at_all_when_a_cancel_is_given_or_lifted', 'FAIL', r''),
                   ('Planted fault a, never pushed: LiveRecord.write says HELD and writes nothing',
                    'live_number_key_button_outside_the_hotbar_cancels_and_moves_nothing', 'FAIL', r'')],
    },
    # b: Planted fault b, never pushed: a click and a drag on a shut or another player's pack go on at HIGHEST
    'liveb': {
        'run': 2,
        'only': True,
        'edits': [
            ('src/main/java/dev/hallonia/spike/paper/PackScreens.java',
             '            // the game would then move the item with no door asked and no record written.\n            event.setCancelled(true);\n            return;\n',
             '            // the game would then move the item with no door asked and no record written.\n            return;\n'),
            ('src/main/java/dev/hallonia/spike/paper/PackScreens.java',
             "            // A handler since NORMAL may have lifted the cancel of a shut or retired pack or of someone else's.\n            event.setCancelled(true);\n            return;\n",
             "            // A handler since NORMAL may have lifted the cancel of a shut or retired pack or of someone else's.\n            return;\n"),
        ],
        'proofs': [("Planted fault b, never pushed: a click and a drag on a shut or another player's pack go on at HIGHEST",
                    'live_shut_pack_stays_shut_when_a_cancel_is_lifted', 'FAIL', r''),
                   ("Planted fault b, never pushed: a click and a drag on a shut or another player's pack go on at HIGHEST",
                    'live_handed_over_pack_stays_shut_when_a_cancel_is_lifted', 'FAIL', r''),
                   ("Planted fault b, never pushed: a click and a drag on a shut or another player's pack go on at HIGHEST",
                    'live_not_the_owners_pack_moves_nothing', 'FAIL', r'')],
    },
    # c: Planted fault c, never pushed: LiveRecord.writeLast says HELD and writes nothing
    'livec': {
        'run': 3,
        'only': True,
        'edits': [
            ('src/main/java/dev/hallonia/spike/paper/LiveRecord.java',
             '        return outcomeOf(LeftOutAtTheQuit.quit(keeper, last, () -> handOverWhatIsInNoRecord(last, companion)));\n',
             '        return companion != null ? WriteOutcome.HELD\n                : outcomeOf(LeftOutAtTheQuit.quit(keeper, last, () -> handOverWhatIsInNoRecord(last, companion)));\n'),
        ],
        'proofs': [('Planted fault c, never pushed: LiveRecord.writeLast says HELD and writes nothing',
                    'live_record_click_then_quit_in_the_same_tick', 'FAIL', r''),
                   ('Planted fault c, never pushed: LiveRecord.writeLast says HELD and writes nothing',
                    'live_record_at_a_quit', 'FAIL', r''),
                   ('Planted fault c, never pushed: LiveRecord.writeLast says HELD and writes nothing',
                    'live_record_at_a_quit_seen_by_the_connections', 'FAIL', r'')],
    },
    # d: Planted fault d, never pushed: LiveRecord.writeSettled skips a player in the first world
    'lived': {
        'run': 4,
        'only': True,
        'edits': [
            ('src/main/java/dev/hallonia/spike/paper/LiveRecord.java',
             '        if (!isOf(player)) {\n',
             '        if (!isOf(player) || player.getWorld().getEnvironment() == org.bukkit.World.Environment.NORMAL) {\n'),
        ],
        'proofs': [('Planted fault d, never pushed: LiveRecord.writeSettled skips a player in the first world',
                    'live_record_outlives_a_change_of_world', 'FAIL', r'')],
    },
    # e: Planted fault e, never pushed: the meal in hand is not beside the pack
    'livee': {
        'run': 5,
        'only': True,
        'edits': [
            ('src/main/java/dev/hallonia/spike/paper/PackDraft.java',
             '        if (inHand != null) {\n',
             '        if (inHand != null && beside.size() > 1_000) {\n'),
        ],
        'proofs': [('Planted fault e, never pushed: the meal in hand is not beside the pack',
                    'live_record_follows_work_and_meals', 'FAIL', r'')],
    },
    # f: Planted fault f, never pushed: LiveRecord.refusal takes everything in while the record is open
    'livef': {
        'run': 1,
        'only': True,
        'edits': [
            ('src/main/java/dev/hallonia/spike/paper/LiveRecord.java',
             '            why = isOpen() ? door.refusal(companion, incoming, displaced, move)\n',
             '            why = isOpen() ? null\n'),
        ],
        'proofs': [('Planted fault f, never pushed: LiveRecord.refusal takes everything in while the record is open',
                    'live_record_too_heavy_is_not_taken', 'FAIL', r''),
                   ('Planted fault f, never pushed: LiveRecord.refusal takes everything in while the record is open',
                    'live_record_over_the_bound_is_whole', 'FAIL', r''),
                   ('Planted fault f, never pushed: LiveRecord.refusal takes everything in while the record is open',
                    'live_record_offhand_key_made_heavy_by_a_later_handler_moves_nothing', 'FAIL', r''),
                   ('Planted fault f, never pushed: LiveRecord.refusal takes everything in while the record is open',
                    'live_record_worn_piece_at_the_exact_bound_goes_on_and_one_byte_more_does_not', 'FAIL', r''),
                   ('Planted fault f, never pushed: LiveRecord.refusal takes everything in while the record is open',
                    'live_hunger_give_is_in_the_record_when_the_command_is_done', 'FAIL', r''),
                   ('Planted fault f, never pushed: LiveRecord.refusal takes everything in while the record is open',
                    'live_door_asks_where_the_item_goes', 'FAIL', r''),
                   ('Planted fault f, never pushed: LiveRecord.refusal takes everything in while the record is open',
                    'live_pack_key_exchange_is_exact_on_both_sides_of_the_file', 'FAIL', r'')],
    },
    # g: Planted fault g, never pushed: another saturation at every look, so each tick writes
    'liveg': {
        'run': 2,
        'only': True,
        'edits': [
            ('src/main/java/dev/hallonia/spike/paper/LiveRecord.java',
             '    private final OmissionNotice omissions = new OmissionNotice();\n\n',
             '    private final OmissionNotice omissions = new OmissionNotice();\n    private int looks;\n\n'),
            ('src/main/java/dev/hallonia/spike/paper/LiveRecord.java',
             '            tries.takeTheAnswer();\n            WriteOutcome outcome = outcomeOf(keeper.compareAndWrite(settledPackOf(companion)));\n            tellsOfWhatIsInNoRecord(outcome, companion);\n',
             '            tries.takeTheAnswer();\n            RecordKeeper.Pack<ItemStack> now = settledPackOf(companion);\n            CompanionRecord as = now.asRecord();\n            looks++;\n            CompanionRecord other = new CompanionRecord(as.slots(), as.beside(), as.unread(), as.food(),\n                    looks % 2 == 0 ? 0.25 : 0.5, as.health());\n            WriteOutcome outcome = outcomeOf(keeper.compareAndWrite(\n                    new RecordKeeper.Pack<>(other, now.withoutBytes(), now.pieceAt(), true)));\n            tellsOfWhatIsInNoRecord(outcome, companion);\n'),
        ],
        'proofs': [('Planted fault g, never pushed: another saturation at every look, so each tick writes',
                    'live_record_write_time', 'FAIL', r''),
                   ('Planted fault g, never pushed: another saturation at every look, so each tick writes',
                    'live_record_over_the_bound_is_whole', 'FAIL', r''),
                   ('Planted fault g, never pushed: another saturation at every look, so each tick writes',
                    'live_record_shift_click_with_no_room', 'FAIL', r'')],
    },
    # h: Planted fault h, never pushed: the off-hand key's exchange is made though it was cancelled
    'liveh': {
        'run': 3,
        'only': True,
        'edits': [
            ('src/main/java/dev/hallonia/spike/paper/PackRecordEvents.java',
             '     */\n    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)\n    public void onOffHandKey(InventoryClickEvent event) {\n',
             '     */\n    @EventHandler(priority = EventPriority.HIGHEST)\n    public void onOffHandKey(InventoryClickEvent event) {\n'),
        ],
        'proofs': [("Planted fault h, never pushed: the off-hand key's exchange is made though it was cancelled",
                    'live_record_offhand_key_vetoed_later_moves_nothing', 'FAIL', r''),
                   ("Planted fault h, never pushed: the off-hand key's exchange is made though it was cancelled",
                    'live_pack_key_exchange_is_made_once_or_not_at_all_when_a_cancel_is_given_or_lifted', 'FAIL', r'')],
    },
    # i: Planted fault i, never pushed: PackScreens.onPackClickLast hears a cancelled click
    'livei': {
        'run': 4,
        'only': True,
        'edits': [
            ('src/main/java/dev/hallonia/spike/paper/PackScreens.java',
             '     */\n    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)\n    public void onPackClickLast(InventoryClickEvent event) {\n',
             '     */\n    @EventHandler(priority = EventPriority.HIGHEST)\n    public void onPackClickLast(InventoryClickEvent event) {\n'),
        ],
        'proofs': [('Planted fault i, never pushed: PackScreens.onPackClickLast hears a cancelled click',
                    'live_record_cancelled_click_wears_nothing', 'FAIL', r''),
                   ('Planted fault i, never pushed: PackScreens.onPackClickLast hears a cancelled click',
                    'live_record_pack_internal_move_is_in_the_record_when_the_packet_is_done', 'FAIL', r'')],
    },
    # j: Planted fault j, never pushed: a key whose cancel was lifted after ours is left to the game
    'livej': {
        'run': 5,
        'only': True,
        'edits': [
            ('src/main/java/dev/hallonia/spike/paper/PackRecordEvents.java',
             '            if (!leftToTheGame.remove(event)) {\n                event.setCancelled(true);\n            }\n',
             '            leftToTheGame.remove(event);\n'),
        ],
        'proofs': [('Planted fault j, never pushed: a key whose cancel was lifted after ours is left to the game',
                    'live_pack_key_exchange_is_made_once_or_not_at_all_when_a_cancel_is_given_or_lifted', 'FAIL', r'')],
    },
    # k: Planted fault k, never pushed: LiveRecord.write leaves slot 0 out while the owner's inventory is full
    'livek': {
        'run': 1,
        'only': True,
        'edits': [
            ('src/main/java/dev/hallonia/spike/paper/LiveRecord.java',
             '        return outcomeOf(keeper.compareAndWrite(pack.forAWrite(companion, player).asPack(false)));\n',
             '        RecordKeeper.Pack<ItemStack> now = pack.forAWrite(companion, player).asPack(false);\n        if (player.getInventory().firstEmpty() < 0) {\n            CompanionRecord as = now.asRecord();\n            java.util.Map<Integer, byte[]> slots = new java.util.TreeMap<>(as.slots());\n            slots.remove(0);\n            now = new RecordKeeper.Pack<>(new CompanionRecord(slots, as.beside(), as.unread(), as.food(),\n                    as.saturation(), as.health()), now.withoutBytes(), now.pieceAt(), false);\n        }\n        return outcomeOf(keeper.compareAndWrite(now));\n'),
        ],
        'proofs': [("Planted fault k, never pushed: LiveRecord.write leaves slot 0 out while the owner's inventory is full",
                    'live_record_shift_click_with_no_room', 'FAIL', r''),
                   ("Planted fault k, never pushed: LiveRecord.write leaves slot 0 out while the owner's inventory is full",
                    'live_record_shift_click_with_room_for_one', 'FAIL', r'')],
    },
    # l: Planted fault l, never pushed: a companion comes back at a join without the record's health
    'livel': {
        'run': 2,
        'only': True,
        'edits': [
            ('src/main/java/dev/hallonia/spike/paper/CompanionMaker.java',
             '        next.isAsItWent(items, record, write, look);\n',
             '        next.isAsItWent(items, new CompanionRecord(record.slots(), record.beside(), record.unread(), record.food(),\n                record.saturation(), java.util.OptionalDouble.empty()), write, look);\n'),
        ],
        'proofs': [("Planted fault l, never pushed: a companion comes back at a join without the record's health",
                    'live_demo_join_after_a_hurt_body_went_has_the_health_it_went_with', 'FAIL', r'')],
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
