# Not counted: planted faults of the pack (p), of hunger (r), of the two commands and of armour from a dispenser on
# NeoForge (branch feat/neoforge-body-7): all of faults-neo7.py and faults-neo8.py and two more, in eight starts, which
# are shared out over the runs 1 to 5, at most two for each.
# Usage: python3 faults.py <spikes/body-neoforge> <output folder> <counted spike-results.tsv>   (--check: only that every
# edit fits once; the environment variable TRIAL_RUN names the job, and only the starts of that run are made)
import os, re, shutil, subprocess, sys
from pathlib import Path

MOD = "src/main/java/dev/hallonia/spike/"

MENU = MOD + "PackMenu.java"
PACKS = MOD + "CompanionPacks.java"
PACK = MOD + "CompanionPack.java"
DOOR = MOD + "PackDoor.java"
LARDER = MOD + "PackLarder.java"
HUNGRY = MOD + "HungryMannequin.java"
FOODS = MOD + "FoodItems.java"
STORED = MOD + "StoredCondition.java"
COMMANDS = MOD + "CompanionCommands.java"
COMPANION = "../../core/src/main/java/dev/hallonia/spike/core/SessionCompanion.java"

# Each start holds several faults, and no proof is decided by another's fault. Other checks fail with some of them too
# (a1: each check that reads what the pack dresses): the same fault, not another.
STARTS = {
    # The kit is on every body: no dispenser check is judged here.
    'a1': {
        'run': 1,
        'edits': [
            (MENU, "            return inAClick ? ItemStack.EMPTY : shown;\n", "            return shown;\n"),
            (PACKS, "event.getHand() != InteractionHand.MAIN_HAND || theirs == null", "theirs == null"),
            (PACKS, "ItemStack item = items.getItem(worn.index());", "ItemStack item = IronKit.pieceFor(worn);"),
            (COMMANDS, "        companion.order(order);\n", ""),
        ],
        'proofs': [
            ("A marker is an item in a click", 'pack_worn_slots_take_what_is_worn_there', 'FAIL',
             r"the player after them: \{[^}]*gray_stained_glass_pane[^}]*\} \(\{\}\) \(not as expected\)"),
            ("The other hand's click opens it too", 'pack_opens_for_its_owner_alone', 'FAIL',
             r"a screen at the owner's off hand: yes \(no\) \(not as expected\)"),
            ("A new body wears the kit and not the pack", 'pack_kept_over_its_death', 'FAIL',
             r"on the new body's head: 1 iron_helmet \(1 diamond_helmet\) \(not as expected\)"),
            ("The word changes nothing", 'companion_command_is_its_owners_alone', 'FAIL',
             r"after its owner's it moved [1-9][0-9]*\.[0-9]+ blocks [^;]*; on follow [^;]* \(not as expected\)"),
            ("The word changes nothing", 'companion_hold_lasts_over_its_death_not_over_a_leave', 'FAIL',
             r"it moved [1-9][0-9]*\.[0-9]+ blocks in 60 ticks \(under [0-9.]+\) \(not as expected\)"),
        ],
    },
    # What is taken out of the pack stays on the body: no dispenser check is judged here.
    'a2': {
        'run': 2,
        'edits': [
            (PACK, ".serialize(new InItsOwnersFile()).copyOnDeath().copyHandler(",
             ".serialize(new InItsOwnersFile()).copyHandler("),
            (MENU, "!carried.isEmpty() && worn.accepts(CompanionPack.isMadeFor(worn, carried));", "!carried.isEmpty();"),
            (PACKS, "if (asACopy ? !ItemStack.matches(item, onTheBody) : item != onTheBody) {",
             "if (!item.isEmpty() && (asACopy ? !ItemStack.matches(item, onTheBody) : item != onTheBody)) {"),
        ],
        'proofs': [
            ("The pack stays with the dead player", 'pack_kept_over_its_owners_death', 'FAIL',
             r"after a death: \{0=8 bread, .*?\(not as expected\)"),
            ("A worn slot takes anything", 'pack_worn_slots_take_what_is_worn_there', 'FAIL',
             r"boots on the helmet slot stay on the cursor: nothing \(1 iron_boots\) \(not as expected\)"),
            ("What is taken out stays on the body", 'pack_of_a_new_companion', 'FAIL', r"cannot stage: timed out"),
        ],
    },
    # Nothing is asked before a piece goes into the pack; each proof is of the one question that is left out.
    'a3': {
        'run': 3,
        'edits': [
            (PACKS, "            isOpen = false;\n", "            isOpen = true;\n"),
            (PACKS, " || !theirs.isOn(event.getTarget())) {", ") {"),
            (PACK, "if (stack.isEmpty() || worn.accepts(isMadeFor(worn, stack))) {", "if (stack.isEmpty() || true) {"),
            (PACKS, "return !ownerIsAway && items()", "return items()"),
            (PACKS, "return items().getItem(worn.index()).isEmpty()\n                    && new PackDoor(",
             "return new PackDoor("),
            (PACKS, "return new PackDoor(items(), body.registryAccess(), companionName)"
             ".refusal(List.of(piece), List.of())\n                            .isEmpty();", "return true;"),
            (PACKS, "            takesInWhatWasPutOn(mannequin);\n", ""),
        ],
        'proofs': [
            ("The screen outlives its companion's stay", 'pack_kept_over_a_restart', 'FAIL',
             r"the screen is still good once they left: yes \(no\) \(not as expected\)"),
            ("A click on another's companion opens one's own pack", 'pack_opens_for_its_owner_alone', 'FAIL',
             r"a screen for the other: yes \(no\) \(not as expected\)"),
            ("A wrong piece swapped onto an armour slot stays there", 'pack_puts_a_wrong_piece_right', 'FAIL',
             r"the pack: \{36=1 iron_boots, 37=1 dirt\} \([^)]*\) \(not as expected\)"),
            ("A filled slot is not asked about", 'dispenser_armour_with_no_free_slot_lies_on_the_ground', 'FAIL',
             r"lying with the slot filled: \[\] \(\[1 diamond_helmet\]\) \(not as expected\)"),
            ("An owner who is away is not asked about", 'dispenser_armour_is_in_the_file_of_a_leave_right_after', 'FAIL',
             r"lying while it waits: \[\] \(\[1 diamond_boots\]\) \(not as expected\)"),
            ("The door is not asked", 'dispenser_armour_with_no_free_slot_lies_on_the_ground', 'FAIL',
             r"lying of what is too heavy: \[\] \(\[1 diamond_boots\]\) \(not as expected\)"),
            ("The dressing does not look first", 'dispenser_armour_goes_into_the_pack', 'FAIL',
             r"the pack a tick after a new body got a helmet: \{\} \([^)]*\) \(not as expected\)"),
        ],
    },
    'a4': {
        'run': 4,
        'edits': [
            (PACK, "        entries.addAll(notPlaced);\n", ""),
            (DOOR, "RecordBound.BYTES), companionName", "Long.MAX_VALUE), companionName"),
            (HUNGRY, "        mannequin().startUsingItem(InteractionHand.MAIN_HAND);\n", ""),
            (COMPANION, "() -> feeding.maySprint(), turns);", "() -> true, turns);"),
            (PACKS, "            pack.nourishment.isAsItWent(pack.fedFrom.condition().now());\n", ""),
            (PACKS, "                    drop(piece, body);\n", ""),
            (PACKS, "            leftBare.clear(); // what is put on from here on is the pack's own\n", ""),
        ],
        'proofs': [
            ("An item the game cannot read is dropped at the next save", 'pack_kept_over_a_restart', 'FAIL',
             r"the unreadable item written again: no \(yes\) \(not as expected\)"),
            ("The pack has no bound", 'pack_takes_nothing_too_heavy', 'FAIL',
             r"the cursor after the second: nothing \(1 paper\) \(not as expected\)"),
            ("The meal is never started", 'hunger_eats_bread', 'FAIL', r"cannot stage: timed out"),
            ("It sprints at any hunger", 'hunger_no_sprint_when_low', 'FAIL',
             r"the fastest tick: 0\.[0-9]+ blocks \(under 0\.25\) \(not as expected\)"),
            ("What was stored is not given back", 'hunger_kept_over_a_restart', 'FAIL',
             r"back from the file: food 20, saturation 5\.0, health 20\.0 \([^)]*\) \(not as expected\)"),
            ("What the pack cannot take is gone", 'dispenser_armour_with_no_free_slot_lies_on_the_ground', 'FAIL',
             r"lying with the slot filled: \[\] \(\[1 diamond_helmet\]\) \(not as expected\)"),
            ("What the pack cannot take is gone", 'dispenser_armour_is_in_the_file_of_a_leave_right_after', 'FAIL',
             r"lying while it waits: \[\] \(\[1 diamond_boots\]\) \(not as expected\)"),
            ("What the pack put on itself is taken for another's", 'dispenser_armour_with_no_free_slot_lies_on_the_ground',
             'FAIL', r"on its head: nothing \(1 iron_helmet\) \(not as expected\)"),
        ],
    },
    'a5': {
        'run': 5,
        'edits': [
            (PACK, "return record.read(CODEC).orElseGet(CompanionPack::afterADroppedRecord);",
             "return record.read(READABLE).orElseGet(CompanionPack::ofANewCompanion);"),
            (PACKS, "boolean asACopy = item.isEmpty() || wears(item);", "boolean asACopy = true;"),
            (PACK, "        getItems().set(slot, stack);\n",
             "        getItems().set(slot, stack);\n        stack.limitSize(getMaxStackSize(stack));\n"),
            (PACKS, "if (event.getVanillaEvent().value() == GameEvent.EQUIP.value()",
             "if (false && event.getVanillaEvent().value() == GameEvent.EQUIP.value()"),
            (COMMANDS, "if (whyNot.isPresent()) {", "if (false) {"),
            (COMMANDS, "        if (theirs.isEmpty()) {\n            return tellHowToUseIt(sender);\n",
             "        if (theirs.isEmpty()) {\n            return NOT_TAKEN;\n"),
        ],
        'proofs': [
            ("A record that cannot be read gives a new kit", 'pack_that_cannot_be_read_is_set_aside', 'FAIL',
             r"no items, the pack: \{0=8 bread, [^}]*\} \(\{\}\) \(not as expected\)"),
            ("The body holds copies, so a used totem stays in the pack", 'pack_totem_is_used_up', 'FAIL',
             r"the pack after the first hit: \{40=1 totem_of_undying, 41=1 totem_of_undying\} "
             r"\(\{41=1 totem_of_undying\}\) \(not as expected\)"),
            ("A stack over its most is cut as it is read", 'pack_loses_nothing_of_a_stack_over_its_most', 'FAIL',
             r"the pack read: \{[^}]*5=64 dirt[^}]*\} \([^)]*5=80 dirt[^)]*\) \(not as expected\)"),
            ("What is put on a body is not heard of", 'dispenser_armour_goes_into_the_pack', 'FAIL',
             r"the pack in the call of the last: \{36=1 diamond_helmet\} \([^)]*\) \(not as expected\)"),
            ("What is put on a body is not heard of", 'dispenser_armour_is_kept_over_its_death', 'FAIL',
             r"the pack: \{\} \(\{36=1 diamond_helmet\}\) \(not as expected\)"),
            ("An order is never refused", 'companion_hold_lasts_over_its_death_not_over_a_leave', 'FAIL',
             r"told with no ground for it to come to: \[\] \([^)]*\) \(not as expected\)"),
            ("A player with no companion is told nothing", 'companion_command_is_its_owners_alone', 'FAIL',
             r"the stranger told: \[\] \([^)]*\) \(not as expected\)"),
        ],
    },
    'b1': {
        'run': 1,
        'edits': [
            (PACKS, "            pack.owner.tell(unread.forItsOwner(companionName));\n            items.isToldOf();\n",
             "            items.isToldOf();\n            pack.owner.tell(unread.forItsOwner(companionName));\n"),
            (LARDER, "return !items.removeItem(slot, 1).isEmpty();", "return true;"),
            (HUNGRY, "        mannequin().heal(health);\n", ""),
            (HUNGRY, "return hit == null ? 0.0F : hit.getFoodExhaustion();", "return 0.0F;"),
            (MENU, "return inAClick ? super.getItem() : host.gauge();", "return host.gauge();"),
            (PACKS, "nourishment.stopEatingAndGive((piece, refused) -> owner.login().take(piece, refused));",
             "nourishment.stopEatingAndKeep();"),
        ],
        'proofs': [
            ("A telling that threw is not tried again", 'pack_owner_of_an_unreadable_one_is_told_once_back', 'FAIL',
             r"told then: \[\] \([^)]*\) \(not as expected\)"),
            ("The food is not used up", 'hunger_eats_bread', 'FAIL',
             r"in the pack: 8 bread \(7 bread\) \(not as expected\)"),
            ("No healing", 'hunger_heals_when_fed', 'FAIL', r"after 30 ticks: food 20, [^(]*health 10\.0 \([^)]*\) \(not as"),
            ("A leave gives the owner nothing", 'hunger_meal_at_a_leave_with_a_full_pack', 'FAIL',
             r"a leave, bread in the inventory, on the ground, beside the pack: 0, 0, 1 \(1, 0, 0\) \(not as expected\)"),
            ("A hit costs nothing", 'hunger_hit_cost', 'FAIL',
             r"exhaustion after the cactus: 0\.000 \(0\.100\) \(not as expected\)"),
            ("The gauge is an item in a click", 'hunger_gauge', 'FAIL',
             r"taken by the player: [1-9][0-9]* \(0\) \(not as expected\)"),
        ],
    },
    'b2': {
        'run': 2,
        'edits': [
            (PACK, "forGetter(pack -> pack.setAside))", "forGetter(pack -> Optional.empty()))"),
            (MENU, "carried.split(pack.getMaxStackSize(carried))", "carried.copyAndClear()"),
            (PACKS, "if (pack.ownerIsAway) {", "if (false) {"),
            (STORED, "DataResult.error(() -> leftOut + \" of the pieces beside the pack cannot be written\", list));",
             "DataResult.error(() -> leftOut + \" of the pieces beside the pack cannot be written\"));"),
            (STORED, "return stored > 0.0 ? Math.min(stored, Float.MAX_VALUE) : 0.0;", "return stored;"),
            (STORED, "Fields.fedWith(beside.orElse(List.of()))", "Fields.fedWith(List.of())"),
            (MENU, "        if (host.isOpen()) {\n            host.isClicked();\n        }\n", ""),
        ],
        'proofs': [
            ("An owner who is away is asked", 'pack_owner_of_an_unreadable_one_is_told_once_back', 'FAIL',
             r"lines while it waits: \[[^\]]*could not be told[^\]]*\] \(\[\]\) \(not as expected\)"),
            ("The record set aside is gone at the next save", 'pack_that_cannot_be_read_is_set_aside', 'FAIL',
             r"no items, saved again: null \([^)]*\) \(not as expected\)"),
            ("The whole cursor goes into a hand", 'pack_loses_nothing_of_a_stack_over_its_most', 'FAIL',
             r"the cursor after 20 ender pearls on the main hand: nothing \(4 ender_pearl\) \(not as expected\)"),
            ("A piece that cannot be written keeps the pack out of the file", 'hunger_never_keeps_the_pack_from_its_file',
             'FAIL', r"after a piece of 100 that cannot be written: nothing \(5 bread\) \(not as expected\)"),
            ("A stored number has no bound", 'hunger_never_keeps_the_pack_from_its_file', 'FAIL',
             r"saturation is finite: no \(yes\) \(not as expected\)"),
            ("The piece in a condition set aside is lost", 'hunger_piece_kept_with_a_wrong_number', 'FAIL',
             r"beside the pack with one that is no number: \[\] \(\[1 bread\]\) \(not as expected\)"),
            ("Closing the pack leaves the meal going", 'hunger_meal_ends_as_the_pack_closes', 'FAIL',
             r"meals after it closed: 1 begun, 0 stopped \(2 begun, 1 stopped\) \(not as expected\)"),
        ],
    },
    # A piece put on any companion goes to every owner whose slot is bare, in other checks too, which run side by side:
    # they may fail with it, and no other proof of this start reads what is worn.
    'b3': {
        'run': 3,
        'edits': [
            (PACK, "stack.split(getMaxStackSize(stack))));", "stack.copyAndClear()));"),
            (PACKS, "            pack.owner.tell(unread.forItsOwner(companionName));\n", ""),
            (COMPANION, "            asksToBeReplaced = false;\n            feeding.stopEating();\n",
             "            asksToBeReplaced = false;\n"),
            (STORED, "        setAside.map(SetAside::tag).ifPresent(unread::add);\n", ""),
            (FOODS, ".map(left -> left.convertInto().create());", ".map(left -> ItemStack.EMPTY);"),
            (PACKS, "packs.values().stream().filter(pack -> pack.isOn(body)).forEach(", "packs.values().forEach("),
        ],
        'proofs': [
            ("A shift-click puts on the whole stack", 'pack_loses_nothing_of_a_stack_over_its_most', 'FAIL',
             r"the pack after it: \{36=3 iron_helmet, [^}]*\} \([^)]*\) \(not as expected\)"),
            ("The owner is not told of an item that cannot be read", 'pack_kept_over_a_restart', 'FAIL',
             r"told: \[\] \([^)]*\) \(not as expected\)"),
            ("A death leaves the piece in its hand", 'hunger_after_return', 'FAIL',
             r"in a save then: food 20, full health: yes, beside the pack: 1 \([^)]*\) \(not as expected\)"),
            ("A condition the game cannot read is lost", 'hunger_kept_over_a_restart', 'FAIL',
             r"written again: no \(yes\) \(not as expected\)"),
            ("The bowl is not seen", 'hunger_stew_bowl', 'FAIL', r"cannot stage: timed out"),
            ("A piece goes into every owner's pack", 'dispenser_armour_goes_into_the_pack', 'FAIL',
             r"the other owner's pack: \{[^}]+\} \(\{\}\) \(not as expected\)"),
        ],
    },
}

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
    results = root / "run/spike-results.tsv"
    log = root / "run/logs/latest.log"
    for old in (results, log):
        old.unlink(missing_ok=True)
    try:
        for file, text in edited(root, start["edits"]).items():
            (root / file).write_text(text, encoding="utf-8", newline="\n")
        with open(out / f"gradle-{name}.txt", "w", encoding="utf-8") as gradle:
            status = subprocess.run(["./gradlew", "--console=plain", "headlessChecks", "-x", "downloadAssets"],
                                    cwd=root, stdout=gradle, stderr=subprocess.STDOUT, timeout=720).returncode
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
        shown = ((status != 0) == (wanted != "PASS") and told == 1 and before == "PASS" and cells[1] == wanted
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
