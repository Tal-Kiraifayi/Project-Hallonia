# Not counted: the starts with planted faults for #487 (old player files) and #488 (a key while in doubt) at b1199caca5d889d379235b26a1cee7ac2edb92db,
# the join of #486, #487 and #488. Each start holds one fault that the checks named beside it must see.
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
    # a: Fault a, never to be merged: a new companion's owner is given the kit's bread too
    'joina': {
        'run': 1,
        'only': True,
        'edits': [
            ('src/main/java/dev/hallonia/spike/paper/LiveRecord.java',
             '            public DemoCompanion withItsKit() {\n                return maker.make(seat);\n',
             '            public DemoCompanion withItsKit() {\n                login.getInventory().addItem(new ItemStack(org.bukkit.Material.BREAD, 8));\n                return maker.make(seat);\n'),
        ],
        'proofs': [("Fault a, never to be merged: a new companion's owner is given the kit's bread too",
                    'old_file_with_no_companion_gets_one_kit', 'FAIL', r''),
                   ("Fault a, never to be merged: a new companion's owner is given the kit's bread too",
                    'old_file_left_by_the_shadow_gets_one_kit', 'FAIL', r''),
                   ("Fault a, never to be merged: a new companion's owner is given the kit's bread too",
                    'old_file_of_the_first_shadow_build_gets_one_kit', 'FAIL', r''),
                   ("Fault a, never to be merged: a new companion's owner is given the kit's bread too",
                    'second_login_after_a_failed_save_dresses_and_goes_on', 'FAIL', r''),
                   ("Fault a, never to be merged: a new companion's owner is given the kit's bread too",
                    'second_login_after_a_failed_save_counts_one', 'FAIL', r''),
                   ("Fault a, never to be merged: a new companion's owner is given the kit's bread too",
                    'second_login_that_throws_at_each_step', 'FAIL', r''),
                   ("Fault a, never to be merged: a new companion's owner is given the kit's bread too",
                    'second_login_after_a_quit_that_threw_hands_over_once', 'FAIL', r''),
                   ("Fault a, never to be merged: a new companion's owner is given the kit's bread too",
                    'second_login_during_a_meal_with_a_full_pack_counts_one', 'FAIL', r''),
                   ("Fault a, never to be merged: a new companion's owner is given the kit's bread too",
                    'quit_while_frozen_hands_nothing_over', 'FAIL', r''),
                   ("Fault a, never to be merged: a new companion's owner is given the kit's bread too",
                    'frozen_companion_ends_its_meal_beside_the_pack', 'FAIL', r''),
                   ("Fault a, never to be merged: a new companion's owner is given the kit's bread too",
                    'frozen_companion_dies_returns_and_is_put_away', 'FAIL', r''),
                   ("Fault a, never to be merged: a new companion's owner is given the kit's bread too",
                    'freeze_as_the_screens_close_keeps_the_companion', 'FAIL', r'')],
    },
    # b: Fault b, never to be merged: the shadow is read if there is no record
    'joinb': {
        'run': 2,
        'only': True,
        'edits': [
            ('src/main/java/dev/hallonia/spike/paper/LiveRecord.java',
             '                return stored.read(player.getPersistentDataContainer());\n',
             '                Reading found = stored.read(player.getPersistentDataContainer());\n                return found.kind() == Reading.Kind.MISSING\n                        ? new PlayerRecord(PlayerRecord.TRIAL).read(player.getPersistentDataContainer()) : found;\n'),
        ],
        'proofs': [('Fault b, never to be merged: the shadow is read if there is no record',
                    'old_file_left_by_the_shadow_gets_one_kit', 'FAIL', r''),
                   ('Fault b, never to be merged: the shadow is read if there is no record',
                    'old_file_of_the_first_shadow_build_gets_one_kit', 'FAIL', r''),
                   ('Fault b, never to be merged: the shadow is read if there is no record',
                    'join_kit_is_given_once', 'FAIL', r'')],
    },
    # c: Fault c, never to be merged: a shadow that cannot be read is not deleted
    'joinc': {
        'run': 3,
        'only': True,
        'edits': [
            ('src/main/java/dev/hallonia/spike/paper/LiveRecord.java',
             '                () -> shadow.remove(login.getPersistentDataContainer()), log, "owner " + login.getUniqueId());\n',
             '                () -> {\n                    if (shadow.read(login.getPersistentDataContainer()).kind() != Reading.Kind.UNREADABLE) {\n                        shadow.remove(login.getPersistentDataContainer());\n                    }\n                }, log, "owner " + login.getUniqueId());\n'),
        ],
        'proofs': [('Fault c, never to be merged: a shadow that cannot be read is not deleted',
                    'old_file_of_the_first_shadow_build_gets_one_kit', 'FAIL', r'')],
    },
    # d: Fault d, never to be merged: an item of an older data version is taken for unread
    'joind': {
        'run': 4,
        'only': True,
        'edits': [
            ('src/main/java/dev/hallonia/spike/paper/ItemBytes.java',
             '            // Bytes that decode to air with no error are no item this server can give back: they stay unread.\n            return item.isEmpty() ? Optional.empty() : Optional.of(item);\n        } catch (RuntimeException unreadable) {\n',
             '            // Bytes that decode to air with no error are no item this server can give back: they stay unread.\n            return item.isEmpty() || dataVersionOf(bytes) != dataVersionOf(item.serializeAsBytes())\n                    ? Optional.empty() : Optional.of(item);\n        } catch (RuntimeException unreadable) {\n'),
            ('src/main/java/dev/hallonia/spike/paper/ItemBytes.java',
             "\n    /** What changed since the last write, over the game's items: a changed stack only is encoded again. */\n",
             '\n    private static int dataVersionOf(byte[] bytes) {\n        try (var unpacked = new java.util.zip.GZIPInputStream(new java.io.ByteArrayInputStream(bytes))) {\n            byte[] tags = unpacked.readAllBytes();\n            int name = new String(tags, java.nio.charset.StandardCharsets.ISO_8859_1).indexOf("DataVersion");\n            return java.nio.ByteBuffer.wrap(tags, name + "DataVersion".length(), Integer.BYTES).getInt();\n        } catch (java.io.IOException unread) {\n            throw new java.io.UncheckedIOException(unread);\n        }\n    }\n\n    /** What changed since the last write, over the game\'s items: a changed stack only is encoded again. */\n'),
        ],
        'proofs': [('Fault d, never to be merged: an item of an older data version is taken for unread',
                    'old_file_of_an_older_game_version_is_upgraded', 'FAIL', r'')],
    },
    # e: Fault e, never to be merged: the next format is read as ours
    'joine': {
        'run': 5,
        'only': True,
        'edits': [
            ('../../core/src/main/java/dev/hallonia/spike/core/CompanionRecord.java',
             '        if (format > FORMAT) {\n',
             '        if (format > FORMAT + 1) {\n'),
        ],
        'proofs': [('Fault e, never to be merged: the next format is read as ours',
                    'old_file_of_a_newer_layout_comes_empty', 'FAIL', r''),
                   ('Fault e, never to be merged: the next format is read as ours',
                    'old_file_set_aside_twice_keeps_the_latest', 'FAIL', r'')],
    },
    # f: Fault f, never to be merged: each write begins with an empty container
    'joinf': {
        'run': 1,
        'only': True,
        'edits': [
            ('src/main/java/dev/hallonia/spike/paper/PlayerRecord.java',
             '        CompanionRecord.Written written = there ? record.replace(store, bound, ofTry)\n                : record.write(store, bound, ofTry);\n        return new RecordKeeper.Built(written, () -> owner.set(key, PersistentDataType.TAG_CONTAINER, inside));\n',
             '        PersistentDataContainer empty = owner.getAdapterContext().newPersistentDataContainer();\n        CompanionRecord.Written written = record.write(new Store(empty), bound, ofTry);\n        return new RecordKeeper.Built(written, () -> owner.set(key, PersistentDataType.TAG_CONTAINER, empty));\n'),
        ],
        'proofs': [('Fault f, never to be merged: each write begins with an empty container',
                    'old_file_with_parts_of_a_newer_version_keeps_them', 'FAIL', r''),
                   ('Fault f, never to be merged: each write begins with an empty container',
                    'record_items_go_round', 'FAIL', r''),
                   ('Fault f, never to be merged: each write begins with an empty container',
                    'record_container_that_is_there_and_unreadable_is_refused', 'FAIL', r''),
                   ('Fault f, never to be merged: each write begins with an empty container',
                    'record_kept_values_are_measured_and_never_push_items_out', 'FAIL', r'')],
    },
    # g: Fault g, never to be merged: the first bytes set aside stay and the later ones are lost
    'joing': {
        'run': 2,
        'only': True,
        'edits': [
            ('src/main/java/dev/hallonia/spike/paper/PlayerRecord.java',
             '            owner.set(asideKey, PersistentDataType.TAG_CONTAINER, old);\n',
             '            if (!earlier) {\n                owner.set(asideKey, PersistentDataType.TAG_CONTAINER, old);\n            }\n'),
        ],
        'proofs': [('Fault g, never to be merged: the first bytes set aside stay and the later ones are lost',
                    'old_file_set_aside_twice_keeps_the_latest', 'FAIL', r''),
                   ('Fault g, never to be merged: the first bytes set aside stay and the later ones are lost',
                    'join_with_a_pack_it_cannot_read_sets_the_old_bytes_aside', 'FAIL', r'')],
    },
    # h: Fault h, never to be merged: a write of the shadow takes the live record out
    'joinh': {
        'run': 3,
        'only': True,
        'edits': [
            ('src/main/java/dev/hallonia/spike/paper/ShadowRecord.java',
             '            public CompanionRecord.Written write(CompanionRecord whole) {\n                return record.write(player.getPersistentDataContainer(), whole, door.bound());\n',
             '            public CompanionRecord.Written write(CompanionRecord whole) {\n                player.getPersistentDataContainer().remove(PlayerRecord.KEY);\n                return record.write(player.getPersistentDataContainer(), whole, door.bound());\n'),
        ],
        'proofs': [('Fault h, never to be merged: a write of the shadow takes the live record out',
                    'record_off_and_on_again_brings_the_pack_once', 'FAIL', r'')],
    },
    # i: Fault3 a, never pushed: the off-hand key in doubt is not refused
    'joini': {
        'run': 4,
        'only': True,
        'edits': [
            ('src/main/java/dev/hallonia/spike/paper/PackRecordEvents.java',
             '        if (event.getClick() == ClickType.SWAP_OFFHAND && !companions.letsMoveOn(WriteOutcome.SKIPPED)) {\n            event.setCancelled(true);\n            PackScreens.tellWhy(player, companions.of(player.getUniqueId()).itemsInDoubtLine());\n            return;\n        }\n',
             ''),
        ],
        'proofs': [('Fault3 a, never pushed: the off-hand key in doubt is not refused',
                    'record_move_with_items_in_doubt_is_in_the_file_when_the_packet_is_done', 'FAIL', r'')],
    },
    # j: Fault3 b, never pushed: a changed slot of the owner is not written in doubt
    'joinj': {
        'run': 5,
        'only': True,
        'edits': [
            ('src/main/java/dev/hallonia/spike/paper/PackRecordEvents.java',
             '        if (player.getOpenInventory().getTopInventory().getHolder() instanceof CompanionPack) {\n',
             '        if (player.getOpenInventory().getTopInventory().getHolder() instanceof CompanionPack pack\n                && !pack.moves().inDoubt()) {\n'),
        ],
        'proofs': [('Fault3 b, never pushed: a changed slot of the owner is not written in doubt',
                    'record_move_with_items_in_doubt_is_in_the_file_when_the_packet_is_done', 'FAIL', r'')],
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
