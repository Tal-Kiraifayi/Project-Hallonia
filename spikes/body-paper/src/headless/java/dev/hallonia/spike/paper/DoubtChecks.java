package dev.hallonia.spike.paper;

import dev.hallonia.spike.paper.ShadowRecordChecks.Interferer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.bukkit.Material;
import org.bukkit.event.HandlerList;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.inventory.ItemStack;

/**
 * Items in doubt (issue 450) over a record that is live ({@link RecordUse#LIVE}, #434): our own handlers then make no
 * move, the record is still written, and the game's own clicks go on. What the owner's file holds when a click is done
 * is asked here, before any tick or tidying; the game's own player ({@link RealPlayer}) makes the clicks. Items in
 * doubt are not a record that is frozen: that companion stands still and takes no click ({@link StandstillChecks}).
 *
 * <p>Nothing here has run on a server yet (Hypothesis). What makes each check fail is named in the README.
 */
final class DoubtChecks {
    /** A slot of the pack's storage; the game's shift-click fills the first free one, and that is another. */
    private static final int PACK_SLOT = 10;
    private static final int OFF_HAND_BUTTON = 40;

    private DoubtChecks() {
    }

    static List<Check> all() {
        return List.of(new MoveIsInTheFileAtOnce(), new NumberKeyAsksTheDoor());
    }

    /** A companion with items in doubt over a live record, and the staging of one click after another. */
    private abstract static class DoubtCheck extends StandstillChecks.StandstillCheck {
        /**
         * What lies where before a move; null for nothing.
         *
         * @param pack in the pack's slot
         * @param hotbar in the first slot of the owner's hotbar
         */
        record Before(ItemStack pack, ItemStack hotbar, ItemStack offHand, ItemStack cursor) {
        }

        final List<String> traces = new ArrayList<>();

        DoubtCheck(int number) {
            super(number);
        }

        final List<Step> isInDoubt() {
            return List.of(until(this::hasABody), doIt(() -> OneMoveChecks.putInDoubt(pack())));
        }

        /** The scene; then, in the one call that sees the record hold the pack, the move, the save and the judging. */
        final List<Step> staged(String name, Before before, Runnable move) {
            return List.of(doIt(() -> {
                clearScene();
                setSlot(PACK_SLOT, copyOf(before.pack()));
                self().getInventory().setItem(0, copyOf(before.hotbar()));
                self().getInventory().setItemInOffHand(copyOf(before.offHand()));
                self().openInventory(packInventory());
            }), () -> {
                if (!recordHolds(carried())) {
                    return WAIT;
                }
                self().setItemOnCursor(copyOf(before.cursor()));
                expect(pack().moves().inDoubt() && !isFrozen() && showsThePack(), name + ": not staged, in doubt "
                        + pack().moves().inDoubt() + ", frozen " + isFrozen() + ", the pack's window open "
                        + showsThePack());
                Map<Material, Integer> all = inPlay();
                move.run();
                expectOnceInTheFile(name, all, savedNowInItsFile());
                return null;
            });
        }

        private void expectOnceInTheFile(String name, Map<Material, Integer> all, Map<Material, Integer> file) {
            // What lies on the ground is out of the file; only what is on the cursor may be in it or not.
            Map<Material, Integer> notOnTheGround = ShadowRecordChecks.plus(onTheCursorButMarkers(),
                    ShadowRecordChecks.plus(inPack(), inInventory(self())));
            ShadowRecordChecks.conservation(notOnTheGround, file, onTheCursorButMarkers())
                    .forEach(line -> wrong.add(name + ", in the file: " + line));
            expect(inPlay().equals(all), name + ": in play is " + inPlay() + ", and should be " + all);
            traces.add(name + ": " + file);
        }

        final List<ClickType> clicksHeardDuring(Runnable action) {
            List<ClickType> heard = new ArrayList<>();
            Interferer probe = new Interferer();
            probe.beforeOurs = click -> heard.add(click.getClick());
            hear(probe);
            try {
                action.run();
            } finally {
                HandlerList.unregisterAll(probe);
            }
            return heard;
        }

        /** Nothing moves by this press, on either side, and the owner is told this line and no other. */
        final void expectRefused(String name, String line, Runnable press) {
            Map<Integer, ItemStack> packBefore = copyOfThePack();
            List<ItemStack> ownersBefore = ownersSlots();
            int toldBefore = player.told().size();
            press.run();
            expect(packBefore.equals(carried()) && ownersBefore.equals(ownersSlots()), name
                    + ": not refused, the pack holds " + carried() + " of " + packBefore + ", the owner "
                    + ownersSlots() + " of " + ownersBefore);
            List<String> told = player.told();
            List<String> toldNow = told.subList(toldBefore, told.size());
            expect(toldNow.equals(List.of(line)), name + ": the owner was told " + toldNow + ", not once: " + line);
        }

        /** Each slot of the owner's inventory, the off hand too, copied; null for an empty one. */
        private List<ItemStack> ownersSlots() {
            return Arrays.stream(self().getInventory().getContents()).map(DoubtCheck::copyOf).toList();
        }

        private static ItemStack copyOf(ItemStack item) {
            return item == null ? null : item.clone();
        }
    }

    /**
     * Each move that the game makes over the pack's window with items in doubt, then the owner saved in that same call:
     * each item is once in the file, record and inventory together. Only what is on the cursor may be missing from it,
     * and what was dropped is on the ground and not in it. The off-hand key is refused and moves nothing. The owner has
     * nothing else that a move could change, so that no other write hides a missing one.
     */
    private static final class MoveIsInTheFileAtOnce extends DoubtCheck {
        /**
         * A move that is to be made.
         *
         * @param inStorage what the pack's storage holds after it
         * @param withTheOwner what the owner's inventory holds after it
         */
        private record Move(String name, Before before, Runnable make, Map<Material, Integer> inStorage,
                            Map<Material, Integer> withTheOwner) {
        }

        private static final ItemStack BREAD = new ItemStack(Material.BREAD, 3);
        private static final ItemStack LOGS = new ItemStack(Material.OAK_LOG, 6);
        private static final ItemStack HELMET = new ItemStack(Material.IRON_HELMET);
        private static final Map<Material, Integer> NOTHING = Map.of();
        private static final Map<Material, Integer> THE_BREAD = Map.of(Material.BREAD, 3);
        private static final Map<Material, Integer> THE_LOGS = Map.of(Material.OAK_LOG, 6);
        private static final Map<Material, Integer> HALF_THE_LOGS = Map.of(Material.OAK_LOG, 3);

        MoveIsInTheFileAtOnce() {
            super(107);
        }

        @Override
        public String id() {
            return "record_move_with_items_in_doubt_is_in_the_file_when_the_packet_is_done";
        }

        @Override
        public String claim() {
            return "Items in doubt, a live record, and the owner saved in the call of the click: after the off-hand key"
                    + " (both places full, either one empty), a number key, a shift-click out and in, a put-down, a"
                    + " swap with the cursor, a pick-up, a double-click and a drag each item is once in the file, or"
                    + " on the cursor; after a drop the 3 bread are on the ground and none is in the file; the"
                    + " off-hand key changes no slot and the owner is told the line on items in doubt, once";
        }

        private List<Move> moves() {
            return List.of(
                    new Move("a number key", new Before(BREAD, LOGS, null, null),
                            () -> player.clickNow(PACK_SLOT, 0, "SWAP"), THE_LOGS, THE_BREAD),
                    new Move("a number key out", new Before(BREAD, null, null, null),
                            () -> player.clickNow(PACK_SLOT, 0, "SWAP"), NOTHING, THE_BREAD),
                    new Move("a number key in", new Before(null, LOGS, null, null),
                            () -> player.clickNow(PACK_SLOT, 0, "SWAP"), THE_LOGS, NOTHING),
                    new Move("a shift-click out", new Before(BREAD, null, null, null),
                            () -> player.clickNow(PACK_SLOT, 0, "QUICK_MOVE"), NOTHING, THE_BREAD),
                    new Move("a shift-click in", new Before(null, LOGS, null, null),
                            () -> player.clickNow(ShadowRecordChecks.HOTBAR_RAW, 0, "QUICK_MOVE"), THE_LOGS, NOTHING),
                    // Its slot is bare: without the doubt our own handler would put it on; now it goes to the storage.
                    new Move("a shift-click of a helmet", new Before(null, HELMET, null, null),
                            () -> player.clickNow(ShadowRecordChecks.HOTBAR_RAW, 0, "QUICK_MOVE"),
                            Map.of(Material.IRON_HELMET, 1), NOTHING),
                    new Move("a put-down", new Before(null, null, null, LOGS),
                            () -> player.clickNow(PACK_SLOT, 0, "PICKUP"), THE_LOGS, NOTHING),
                    new Move("a swap with the cursor", new Before(BREAD, null, null, LOGS),
                            () -> player.clickNow(PACK_SLOT, 0, "PICKUP"), THE_LOGS, NOTHING),
                    new Move("a pick-up", new Before(BREAD, null, null, null),
                            () -> player.clickNow(PACK_SLOT, 0, "PICKUP"), NOTHING, NOTHING),
                    new Move("a double-click", new Before(BREAD, null, null, new ItemStack(Material.BREAD)),
                            () -> player.clickNow(PACK_SLOT + 1, 0, "PICKUP_ALL"), NOTHING, NOTHING),
                    new Move("a drag in the pack", new Before(null, null, null, LOGS), () -> drags(1, 2), THE_LOGS,
                            NOTHING),
                    new Move("a drag over both", new Before(null, null, null, LOGS),
                            () -> drags(1, ShadowRecordChecks.HOTBAR_RAW), HALF_THE_LOGS, HALF_THE_LOGS));
        }

        @Override
        List<Step> script() {
            List<Step> whole = new ArrayList<>(isInDoubt());
            // The kit's own helmet away, or the shift-clicked one would find no free slot to be worn in.
            whole.add(doIt(() -> setSlot(JoinChecks.HELMET, null)));
            whole.addAll(offHandKey("the off-hand key", new Before(BREAD, null, LOGS, null)));
            whole.addAll(offHandKey("the off-hand key in", new Before(null, null, LOGS, null)));
            whole.addAll(offHandKey("the off-hand key out", new Before(BREAD, null, null, null)));
            moves().forEach(move -> whole.addAll(isMade(move)));
            whole.addAll(isDropped());
            whole.add(() -> verdict(String.join(" | ", traces)));
            return whole;
        }

        /** Over a live record this key is refused, with the line that stands for items in doubt everywhere. */
        private List<Step> offHandKey(String name, Before before) {
            return staged(name, before, () -> expectRefused(name, companion.itemsInDoubtLine(), () -> {
                List<ClickType> heard = clicksHeardDuring(
                        () -> player.clickNow(PACK_SLOT, OFF_HAND_BUTTON, "SWAP"));
                expect(heard.equals(List.of(ClickType.SWAP_OFFHAND)), name + ": not staged, the clicks heard were "
                        + heard);
            }));
        }

        /** The whole stack thrown out of the pack; that none of it is in the file is judged with the save. */
        private List<Step> isDropped() {
            return staged("a drop", new Before(BREAD, null, null, null), () -> {
                player.clickNow(PACK_SLOT, 1, "THROW");
                Map<Material, Integer> storage = ShadowRecordChecks.tally(Arrays.asList(pack().storage()));
                expect(onTheGround().equals(THE_BREAD) && storage.isEmpty() && inInventory(self()).isEmpty(),
                        "a drop: on the ground is " + onTheGround() + " of " + THE_BREAD + ", the storage has "
                                + storage + ", the owner " + inInventory(self()));
            });
        }

        private List<Step> isMade(Move move) {
            return staged(move.name(), move.before(), () -> {
                move.make().run();
                Map<Material, Integer> storage = ShadowRecordChecks.tally(Arrays.asList(pack().storage()));
                expect(move.inStorage().equals(storage) && move.withTheOwner().equals(inInventory(self())),
                        move.name() + ": not staged, the storage has " + storage + " of " + move.inStorage()
                                + ", the owner " + inInventory(self()) + " of " + move.withTheOwner());
            });
        }
    }

    /**
     * A number key in doubt is left to the game, but the door is asked first, as without the doubt: with room for 3,000
     * bytes more, a paper with 12,000 characters of lore stays in the hotbar, and light logs still go in.
     */
    private static final class NumberKeyAsksTheDoor extends DoubtCheck {
        private static final long ROOM = 3_000L;
        private final ItemStack heavy = heavy(Material.PAPER, 12_000, 108);
        private final ItemStack light = new ItemStack(Material.OAK_LOG, 6);

        NumberKeyAsksTheDoor() {
            super(108);
        }

        @Override
        public String id() {
            return "record_number_key_with_items_in_doubt_asks_the_door_first";
        }

        @Override
        public String claim() {
            return "Items in doubt, a live record with room for 3,000 bytes more, a number key over an empty slot of"
                    + " the pack: a paper too heavy for the record stays in the hotbar, no slot changes and the owner"
                    + " is told the door's line once; 6 logs under the same bound go into the pack; after each the"
                    + " owner's file holds each item once";
        }

        @Override
        List<Step> script() {
            List<Step> whole = new ArrayList<>(isInDoubt());
            whole.addAll(staged("a heavy item", new Before(null, heavy, null, null), () -> {
                demo.recordBoundTo(login.id(), demo.recordCounted(login.id()) + ROOM);
                expectRefused("a heavy item", "paper is too heavy to keep safely in the pack, so it is not taken in.",
                        this::pressesTheKey);
            }));
            // The bound stays as it is: what lets the logs in is their weight.
            whole.addAll(staged("a light item", new Before(null, light, null, null), () -> {
                pressesTheKey();
                expect(light.equals(packInventory().getItem(PACK_SLOT)) && inInventory(self()).isEmpty(),
                        "a light item: it did not go in, the pack holds " + carried() + ", the owner "
                                + inInventory(self()));
            }));
            whole.add(() -> verdict(String.join(" | ", traces)));
            return whole;
        }

        private void pressesTheKey() {
            List<ClickType> heard = clicksHeardDuring(() -> player.clickNow(PACK_SLOT, 0, "SWAP"));
            expect(heard.equals(List.of(ClickType.NUMBER_KEY)), "not staged, the clicks heard were " + heard);
        }
    }
}
