# Not counted: the full run of #446 (the record's shadow, step 3 of #434) at 9e36c9480605599c3d4fbe22b1c609771b8b0960. Paper job 1
# runs the 3 starts of #446 after its counted pass (12 edits for the 13 checks of the first round; 12 minutes each at most);
# Paper job 2 runs the start 446d (the door asks the storage, not the worn slot), so that no job has more than 3 starts.
# Paper job 3 runs the start 446e (the checks hear every login again), as the check of the harness itself.
# What may fail together is kept apart: a start holds only edits that cannot make one check fail for two causes. The checks
# added later (the off-hand key, the cancelled click, the pack-internal move) have no start here. All other starts are kept
# with run 0: not run here.
# Usage: python3 faults.py <spikes/body-paper> <output folder> <counted spike-results.tsv>   (--check: only that every edit
# fits once; the environment variable TRIAL_RUN names the Paper job, and only the starts of that run are made)
import os, re, shutil, subprocess, sys
from pathlib import Path

# A row that is there only when a stand-in player was asked something untaught outside any check (#391).
OUTSIDE_ROW = "stand_in_untaught_calls_outside_a_check"

CORE = "../../core/src/main/java/dev/hallonia/spike/core/"
BODY = CORE + "BodyPresence.java"
RETURN = "demo_return_with_a_refused_health_steers_the_new_body"
AWAY = "put_away_while_a_return_that_threw_is_tried_again"
JOIN_LOG = "demo_join_whose_log_throws_is_logged_and_the_companion_stays"
JOIN = "demo_join_that_throws_is_contained"
LOGOUT = "log_out_with_a_body_that_will_not_go_makes_no_second_body_at_the_login"
SEQUENCE = "fresh_after_a_return_that_threw_while_put_away_brings_one_body_and_the_pack_once"
COME = "come_after_put_away_with_a_body_that_cannot_be_bound_and_one_that_refuses_its_health"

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
REMOVAL_FAILS = (CORE + "BodyPresence.java", "        undo.run(this::takeOutTheLeftOver);\n",
                 "        undo.run(() -> {\n"
                 "            throw new IllegalStateException(\"staged: it does not go out\");\n"
                 "        });\n")
LEFT_OVER_STAYS = (BODY, "            takeOutTheLeftOver();\n            return true;\n", "            return true;\n")
RAISED_EACH_TIME = (CORE + "Resurrection.java",
                    "            causes.tell(threw, \"the return threw again, for another cause: \", say);\n"
                    "            return Optional.empty();\n",
                    "            throw threw;\n")
NOT_DRESSED_AGAIN = (BODY, "        if (toDressAgain == body && undressed == body) {\n", "        if (false) {\n")
LETTING_GO_NOT_CONTAINED = (BODY, "        contained(\"as it died, letting go\", () -> changes.lettingGo(body));\n",
                            "        changes.lettingGo(body);\n")


# Each expectation that fails adds "<what>: <found>, not <expected>" to the detail, in the order the check asks them.
ALIVE = r"bodies of theirs alive {}: 1, not 0"
STAYS_THROUGHOUT = ("^wrong: " + ALIVE.format("after the first try") + "; " + ALIVE.format("once put away") + "; "
                    + ALIVE.format("on its own tick 1 after the come"))

LEAVING = "back_when_ai_app_talks_while_still_leaving_brings_nothing"
LOOP = CORE + "loop/Loop.java"
WAIT_ASKS_FOR_A_RETURN = (LOOP,
                          "            // The arrival was counted, and asked for a return, by heardFrom; this only moves the time on.\n"
                          "            lastContactNanos = contactNanos.getAsLong();\n",
                          "            heard();\n")


MAIN = "src/main/java/dev/hallonia/spike/paper/"
PACKAGE = "src/main/java/dev/hallonia/spike/paper/"
HAND_OVER = "request_hand_over_whose_pack_throws_leaves_the_items_in_the_trade_slots"
TWO_PARTS = "request_hand_over_of_two_parts_whose_second_write_throws_puts_both_back"
HAND_OVER_UNDO = "request_hand_over_whose_pack_write_and_undo_throw_one_object_says_the_undo_failed"
PICKUP_ROOM = "pickup_with_room_for_part_takes_that_part_and_leaves_the_held_stack_alone"
PICKUP_THROWS = "pickup_whose_pack_throws_half_way_leaves_every_log_on_the_ground_only"
PICKUP_UNDO = "pickup_whose_pack_write_and_undo_throw_one_object_says_the_undo_failed"
TIDY_NO_ROOM = "tidy_gives_a_misplaced_piece_a_carried_slot_or_hands_back_what_found_none"
TIDY_THROWS = "tidy_whose_pack_throws_half_way_leaves_the_piece_where_it_lay"
TIDY_UNDO = "tidy_whose_pack_write_and_undo_throw_one_object_says_the_undo_failed"
TIDY_HANDS_OUT = "tidy_hands_out_what_found_no_room_before_the_next_piece_throws"
HAND_OUT = "pack_screen_hand_out_keeps_what_the_world_refuses_to_drop"
SCREEN_TIDY = "pack_screen_tidy_keeps_what_nobody_took_and_leaves_it_in_its_slot_when_nobody_can_keep_it"
MEAL_CUT = "meal_cut_short_with_the_drop_refused_keeps_the_food"
# What the checks print (OneMoveChecks and PutAwayChecks at the head).
TRADE_SLOTS_LOST = r"trade slots as they were( \(name, amount, metadata\))?: false"
UNDO_NOT_TOLD = r"the undo's failure went out, with the one object: false"
PACK_CHANGED = r"pack as it was: false"
WORN_ROW_CHANGED = r"the error went out: true; every carried and worn slot as it was \(name, amount, metadata\): false"
NOTHING_MAIN = "src/main/java/dev/hallonia/spike/paper/"
CORE = "../../core/src/main/java/dev/hallonia/spike/core/"
MODE = MAIN + "DemoMode.java"
WRITE_LINE = "            shadowOf(ownerId).write(player, companion);\n"

# Nothing is tidied at a quit: the tidying the click queued runs after it and moves what the shadow has as it was.
NO_TIDY_AT_QUIT = (MAIN + "DemoCompanion.java", "    void settlesForTheRecord() {\n        TickParts parts = new TickParts();\n",
                   "    void settlesForTheRecord() {\n        if (true) {\n            return;\n        }\n"
                   "        TickParts parts = new TickParts();\n")
# Nothing is written while the player is anywhere but in the End.
NOT_OUT_OF_THE_END = (MODE, WRITE_LINE,
                      "            if (player.getWorld().getEnvironment() != org.bukkit.World.Environment.THE_END) {\n"
                      "                return;\n            }\n" + WRITE_LINE)
# Nothing is written while the owner's inventory has no free slot.
NOT_WITH_A_FULL_INVENTORY = (MODE, WRITE_LINE,
                             "            if (player.getInventory().firstEmpty() == -1) {\n                return;\n            }\n"
                             + WRITE_LINE)
# Nothing is written while the owner has 63 cobblestones.
NOT_WITH_63_COBBLESTONE = (MODE, WRITE_LINE,
                           "            if (player.getInventory().contains(org.bukkit.Material.COBBLESTONE, 63)) {\n"
                           "                return;\n            }\n" + WRITE_LINE)
# The base moves before the write: a write that threw is never tried again.
BASE_BEFORE_THE_WRITE = (CORE + "RecordShadow.java", "        long began = clock.getAsLong();\n",
                         "        base = now;\n        long began = clock.getAsLong();\n")
# The piece in the hand is not written beside the pack.
NO_PIECE_IN_HAND = (MAIN + "ShadowRecord.java", "        ItemStack inHand = companion.mealInHand();\n",
                    "        ItemStack inHand = null;\n")
# The pack's last write at a quit is left out.
NO_WRITE_AT_QUIT = (MODE, "        recordNow(ownerId);\n        ShadowRecord shadow = shadows.remove(ownerId);\n",
                    "        ShadowRecord shadow = shadows.remove(ownerId);\n")
# The write after a start to leave is left out.
NO_WRITE_AT_LEAVING = (MODE, "        // Beginning to leave tidies the pack and gives the owner an item, outside the tick.\n        recordNow(ownerId);\n",
                       "        // Beginning to leave tidies the pack and gives the owner an item, outside the tick.\n")
# The slot changes of the owner's inventory write nothing.
NO_WRITE_AT_SLOT_CHANGE = (MAIN + "PackRecordEvents.java",
                           "    public void onSlotChange(PlayerInventorySlotChangeEvent event) {\n"
                           "        writeIfItsPackIsOpen(event.getPlayer());\n",
                           "    public void onSlotChange(PlayerInventorySlotChangeEvent event) {\n")
# The door lets in whatever would make the record larger.
DOOR_ALWAYS_OPEN = (CORE + "RecordBound.java", "        return measured && after <= bound;\n", "        return true;\n")
# A stack of over 2500 bytes is left out of the record, as the cut once left it out.
CUT_OVER_5000 = (CORE + "CompanionRecord.java", "            if (!RecordBound.storable(entry.getValue())) {\n",
                 "            if (!RecordBound.storable(entry.getValue()) || entry.getValue().length > 2500) {\n")
# The door of a shift-click asks the storage even when the piece goes to a free worn slot of its own.
DOOR_ASKS_THE_STORAGE = (MAIN + "CompanionPack.java",
                         "        return freeArmourSlotFor(incoming) == null ? refusalForShiftIn(incoming) : refusalFor(incoming, null);\n",
                         "        return refusalForShiftIn(incoming);\n")
# Every listener of a check hears every login's events again.
HEARS_EVERY_LOGIN = ("src/headless/java/dev/hallonia/spike/paper/OwnLoginListener.java",
                     "        return who != null && !who.equals(login);\n", "        return false;\n")
# The pack is taken for changed at every look.
ALWAYS_CHANGED = (CORE + "RecordShadow.java", "        if (base != null && base.equals(now.without(leftOut))) {\n",
                  "        if (false) {\n")

WAITING = "timed out: step {} of {}; wrong so far \\[\\]"
KEPT = r"kept by the companion \[\]; new on the ground \{\}"
NOTHING_KEPT_FOR_A_PLAYER = r"kept for a player \[\];"
NO_STEW_KEPT = r"stews kept beside the pack: 0, not 1"

# The old order of RequestMenu.handOver: the trade slot emptied before the pack is written, and no undo.
HAND_OVER_NO_UNDO = (PACKAGE + "RequestMenu.java",
                     "        GiveBack.runChecked(() -> parts.forEach(part -> move(part, tradeSlots, store)), () -> {\n"
                     "            packBack.run();\n            slotsBack.run();\n        });\n",
                     "        GiveBack.runChecked(() -> parts.forEach(part -> move(part, tradeSlots, store)), () -> { });\n")
SLOT_EMPTIED_FIRST = (PACKAGE + "RequestMenu.java",
                      "        if (store.add(part.items().clone()) > 0) {\n"
                      "            throw new IllegalStateException(\"the pack took less of \" + part.items().getType()"
                      " + \" than its copy did\");\n        }\n"
                      "        ItemStack inSlot = tradeSlots.getItem(part.slot());\n"
                      "        int stays = inSlot.getAmount() - part.items().getAmount();\n"
                      "        tradeSlots.setItem(part.slot(), stays == 0 ? null : inSlot.asQuantity(stays));\n",
                      "        ItemStack inSlot = tradeSlots.getItem(part.slot());\n"
                      "        int stays = inSlot.getAmount() - part.items().getAmount();\n"
                      "        tradeSlots.setItem(part.slot(), stays == 0 ? null : inSlot.asQuantity(stays));\n"
                      "        if (store.add(part.items().clone()) > 0) {\n"
                      "            throw new IllegalStateException(\"the pack took less of \" + part.items().getType()"
                      " + \" than its copy did\");\n        }\n")
# Pickup: no undo of the pack's partial writes.
PICKUP_NO_UNDO = (PACKAGE + "Pickup.java", "        GiveBack.runChecked(() -> left[0] = store.add(lying.clone()), packBack);\n",
                  "        GiveBack.runChecked(() -> left[0] = store.add(lying.clone()), () -> { });\n")
# Pickup: the home is the whole inventory (the hand's stack among them).
PICKUP_WHOLE_INVENTORY = (PACKAGE + "Pickup.java", "left[0] = store.add(lying.clone())",
                          "left[0] = worker.pack().getInventory().addItem(lying.clone()).values().stream()"
                          ".mapToInt(ItemStack::getAmount).sum()")
# Meal: the food dropped with no question whether the world took it.
MEAL_DROP_NOT_ASKED = (PACKAGE + "Meal.java", "            PackHandOver.drop(body.getLocation(), item);\n",
                       "            body.getWorld().dropItem(body.getLocation(), item);\n")
# PackScreens: what nobody took is not handed on.
REFUSED_NOT_KEPT = (PACKAGE + "PackScreens.java", "        GiveToOwner.give(viewer, piece, log).refused().forEach(keep);\n",
                    "        GiveToOwner.give(viewer, piece, log);\n")
# CompanionPack.tidy: the old slot emptied before the home is written, and no undo.
TIDY_SLOT_FIRST_NO_UNDO = (PACKAGE + "CompanionPack.java",
                           "            GiveBack.runChecked(() -> {\n"
                           "                left[0] = store.add(item.clone());\n"
                           "                // What the pack did not take stays in its slot until it has been handed on.\n"
                           "                inventory.setItem(worn.index, left[0] > 0 ? item.asQuantity(left[0]) : null);\n"
                           "            }, store.snapshot());\n",
                           "            inventory.setItem(worn.index, null);\n"
                           "            left[0] = store.add(item.clone());\n")
# CompanionPack.tidy: what found no room is handed on after the loop, not before the next piece is touched.
TIDY_HANDS_OUT_LAST = [
    (PACKAGE + "CompanionPack.java", "    void tidy(Consumer<ItemStack> handOut) {\n",
     "    void tidy(Consumer<ItemStack> handOut) {\n        List<ItemStack> pending = new ArrayList<>();\n"),
    (PACKAGE + "CompanionPack.java", "                handOut.accept(item.asQuantity(left[0]));\n",
     "                pending.add(item.asQuantity(left[0]));\n"),
    (PACKAGE + "CompanionPack.java", "        markEmptySlots();\n    }\n\n    /** Where what a companion wore",
     "        pending.forEach(handOut);\n        markEmptySlots();\n    }\n\n    /** Where what a companion wore"),
]
# CompanionPack.tidy: the home is the whole inventory.
TIDY_WHOLE_INVENTORY = (PACKAGE + "CompanionPack.java", "left[0] = store.add(item.clone());",
                        "left[0] = inventory.addItem(item.clone()).values().stream().mapToInt(ItemStack::getAmount).sum();")
# PackHandOver.drop: a drop that did not come into the world is not asked after.
DROP_NOT_ASKED = (PACKAGE + "PackHandOver.java", "        if (!dropped.isValid()) {\n", "        if (false) {\n")

KEPT = "record_kept_values_are_measured_and_never_push_items_out"
STARTS = {
    "446a": {
        "run": 1,
        "edits": [NO_TIDY_AT_QUIT, NOT_OUT_OF_THE_END, NOT_WITH_A_FULL_INVENTORY, BASE_BEFORE_THE_WRITE,
                  CUT_OVER_5000],
        "proofs": [
            ("no tidying at the quit: the sword is saved in the helmet slot", "record_click_then_quit_in_the_same_tick",
             "FAIL", r"the quit did not tidy: the sword is still in the helmet slot"),
            ("nothing written outside the End", "record_outlives_a_change_of_world", "FAIL", WAITING.format(5, 9)),
            ("nothing written with a full inventory: no room", "record_shift_click_with_no_room", "FAIL",
             WAITING.format(1, 9)),
            ("nothing written with a full inventory: room for one", "record_shift_click_with_room_for_one", "FAIL",
             WAITING.format(1, 9)),
            ("the base moves before the write that threw", "record_write_that_throws_is_only_logged", "FAIL",
             r"the pack was not written in the two ticks after writes worked again"),
            ("a stack of over 2500 bytes is cut out of the record", "record_over_the_bound_is_whole", "FAIL",
             WAITING.format(3, 8)),
        ],
    },
    "446b": {
        "run": 1,
        "edits": [NOT_WITH_63_COBBLESTONE, NO_WRITE_AT_SLOT_CHANGE, NO_WRITE_AT_QUIT, NO_WRITE_AT_LEAVING,
                  DOOR_ALWAYS_OPEN, ALWAYS_CHANGED],
        "proofs": [
            ("nothing written with 63 cobblestones: room for one", "record_shift_click_with_room_for_one", "FAIL",
             WAITING.format(1, 9)),
            ("the owner's slot changes write nothing", "record_after_each_click", "FAIL",
             r"number key swap with both slots full, saved at the packet's end: "),
            ("no write at the quit", "record_at_a_quit", "FAIL",
             r"the shadow is not the pack in memory after the quit"),
            ("no write at the quit, seen by the connections", "record_at_a_quit_seen_by_the_connections", "FAIL",
             r"the shadow is not the pack in memory after the quit"),
            ("no write as it starts to leave", "record_while_leaving_and_put_away", "FAIL",
             r"the record is not the pack as it starts to leave"),
            ("a door that takes all", "record_too_heavy_is_not_taken", "FAIL", r"the heavy item went into the pack"),
            ("the pack is taken for changed at every look", "record_write_time", "FAIL",
             r"^\d+ writes in 20 ticks with nothing changed"),
        ],
    },
    "446d": {
        "run": 2,
        "edits": [DOOR_ASKS_THE_STORAGE],
        "proofs": [("the door asks the storage, not the worn slot: the helmet one byte over goes on",
                    "record_worn_piece_at_the_exact_bound_goes_on_and_one_byte_more_does_not", "FAIL",
                    r"shift-click one byte over: the helmet is on, and should be not")],
    },
    "446e": {
        "run": 3,
        "edits": [HEARS_EVERY_LOGIN],
        "proofs": [("the filter taken out: another login's listener hears this login's click",
                    "record_checks_hear_only_the_clicks_of_their_own_login", "FAIL",
                    r"a listener of another login heard [1-9]\d* clicks of this one")],
    },
    "446c": {
        "run": 1,
        "edits": [NO_PIECE_IN_HAND],
        "proofs": [("the piece in the hand is not written beside the pack", "record_follows_work_and_meals", "FAIL",
                    WAITING.format(11, 12))],
    },
    "446f": {
        "run": 4,
        # Where the record's door meets items in doubt (issue 450): three faults, one for each of the three checks.
        "edits": [
            (MAIN + "CompanionPack.java",
             "        return moves.inDoubt() ? null : door.refusal(incoming, displaced, move);\n",
             "        return door.refusal(incoming, displaced, move);\n"),
            (MAIN + "PackScreens.java",
             "        try {\n            putOn(pack, wear, from);\n        } finally {\n"
             "            recordUnlessInDoubt(pack, who);\n        }\n",
             "        recordUnlessInDoubt(pack, who);\n        putOn(pack, wear, from);\n"),
            (MAIN + "PackRecordEvents.java",
             "            if (!pack.moves().inDoubt()) {\n                companions.recordNow(player.getUniqueId());\n"
             "            }\n",
             "            companions.recordNow(player.getUniqueId());\n"),
        ],
        "proofs": [
            ("the door is asked with items in doubt", "pack_door_is_not_asked_and_says_nothing_with_items_in_doubt",
             "FAIL", r"the door asked [1-9]\d* times \(wanted 0\)"),
            ("the record is written before the move is tried",
             "pack_door_is_asked_before_a_move_that_throws_and_the_record_is_written_once_it_is_undone", "FAIL",
             r"recorded \[before the move: worn 0, below 1\]"),
            ("the off-hand key records with items in doubt",
             "pack_off_hand_key_that_throws_is_undone_and_recorded_or_leaves_items_in_doubt", "FAIL",
             r"in doubt and not recorded: false"),
        ],
    },
    "446g": {
        "run": 5,
        # The door refuses too much: a marker click judged by the hotbar item, and a swap by what cannot be saved.
        "edits": [
            (MAIN + "PackScreens.java",
             "        if (inPack && CompanionPack.isMarker(event.getCurrentItem())) {\n",
             "        if (false) {\n"),
            (MAIN + "ShadowRecord.java",
             "rowsOf(incoming) - countedRowsOf(displaced)",
             "rowsOf(incoming) - rowsOf(displaced)"),
        ],
        "proofs": [
            ("a marker click is judged by the hotbar item",
             "record_worn_piece_at_the_exact_bound_goes_on_and_one_byte_more_does_not", "FAIL",
             r"number key on the marker: the helmet is not on, and should be"),
            ("a swap is refused for what cannot be saved", "record_too_heavy_is_not_taken", "FAIL",
             r"a light item was refused the place of one that cannot be saved"),
        ],
    },
    "446h": {
        "run": 5,
        # The last look does not ask about what the game itself moves.
        "edits": [(MAIN + "PackScreens.java", "        } else if (refusesWhatComesIn(event, pack, inPack)) {\n",
                   "        } else if (false) {\n")],
        "proofs": [("the marker goes between the two looks and the heavy item comes in",
                    "record_too_heavy_is_not_taken", "FAIL", r"the heavy item left the hotbar as the marker went")],
    },
    "433a": {
        "run": 0,
        "edits": [BINDING_LEFT_OUT, ROLL_BACK_LEFT_OUT],
        "only": True,
        "proofs": [
            ("the binding is left out when the health throws", RETURN, "FAIL",
             r"^wrong: it is steered by the dead body's steering after death 1 / "),
            ("the roll-back is left out", AWAY, "FAIL", STAYS_THROUGHOUT),
        ],
    },
    "433b": {
        "run": 0,
        "edits": [HEALTH_NOT_CONTAINED, REMOVAL_FAILS, LEFT_OVER_STAYS],
        "only": True,
        "proofs": [
            ("the health's throw is not contained", RETURN, "FAIL",
             r"^wrong: no body of theirs stands there after death 1; the lines after death 1: \[Ranger was killed\.[^\]]*"
             r", Ranger has run into a problem and may not respond\.\], not \["),
            ("the body the roll-back could not remove is left standing", AWAY, "FAIL", STAYS_THROUGHOUT),
        ],
    },
    "433c": {
        "run": 0,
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
    "433d": {
        "run": 0,
        "edits": [REMOVAL_FAILS, LETTING_GO_NOT_CONTAINED],
        "only": True,
        "proofs": [
            # The " / " ends what was wrong: nothing alive once put away, nor on its first own tick after the come.
            ("control: what the roll-back could not remove is out once put away", AWAY, "FAIL",
             r"^wrong: bodies of theirs alive after the first try: 1, not 0 / ; 2 bodies made, 0 alive;"
             r" the loop told \[made, isPutAway, cameBack\];"),
            ("a letting go that throws skips the killed line", RETURN, "FAIL",
             r"^wrong: the lines after death 2: \[Ranger has run into a problem and may not respond\., Ranger is resurrected now"
             r" at your respawn point\.\], not \[Ranger was killed\."),
        ],
    },
    "442a": {
        "run": 0,
        "edits": [ROLL_BACK_LEFT_OUT],
        "proofs": [("no roll-back on the road of come: the body it could not be bound to stays", COME,
                    "FAIL", r"the body it could not be bound to is still there")],
    },
    "442b": {
        "run": 0,
        "edits": [HEALTH_NOT_CONTAINED],
        "proofs": [("the health's throw is not contained on the road of come: the body stands unbound, another is made",
                    COME, "FAIL", r"bodies made, the first that threw included: 4, not 3")],
    },
    "442c": {
        "run": 0,
        "edits": [(BODY, "        contained(\"the new body stands, but logging it\", () -> say.accept(\"body spawned\"));\n",
                   "        say.accept(\"body spawned\");\n")],
        "proofs": [("the log's throw is not contained: a join whose log throws ends", JOIN_LOG, "FAIL",
                    r"the companion is not the player's")],
    },
    "442d": {
        "run": 0,
        "edits": [(CORE + "CompanionSession.java",
                   "            report(doing + \" threw; the companion is taken out\", trouble);\n"
                   "            takeOut(id, SessionListener.Ended.LEFT);\n",
                   "            report(doing + \" threw; the companion is taken out\", trouble);\n")],
        "proofs": [("a join that cannot be completed leaves its companion", JOIN, "FAIL", r"a companion is left")],
    },
    "436a": {
        "run": 0,
        "edits": [WAIT_ASKS_FOR_A_RETURN],
        "proofs": [("#437 a wait call after an arrival asks for a return again: the one still leaving, once put away, "
                    "is brought back by an earlier contact", LEAVING, "FAIL", r".")],
    },
    "440a": {
        "run": 0,
        "edits": [
            # The kept copy of a stack is the stack itself: a stack changed in place looks unchanged and is not written again.
            (MAIN + "ItemBytes.java", "ItemStack::clone, ItemStack::equals", "item -> item, ItemStack::equals"),
            # The bytes that could not be read are left out of what a decode gives back: they are lost at the next write.
            (MAIN + "PlayerRecord.java", "return new Items(slots, beside, unread);",
             "return new Items(slots, beside, List.of());"),
            # A container that is there is taken for a new one when it holds none of our keys.
            (MAIN + "PlayerRecord.java", "CompanionRecord.Written written = there ? record.replace(store, bound) : record.write(store, bound);",
             "CompanionRecord.Written written = record.write(store, bound);"),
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
    "440b": {
        "run": 0,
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
