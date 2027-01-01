package dev.hallonia.spike.paper;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.MerchantInventory;
import org.bukkit.inventory.MerchantRecipe;

/**
 * The last check of step 4 of #434 that was missing before the stored pack is switched on for players: the batch of a
 * hand-over on the request screen ({@code RequestMenu.handOver}) over the live record, in three cases that end three
 * ways, refused, merged and split. The rule is the page's (sections 3, 5 and 10.4): in what any save writes, the
 * owner's inventory and the companion's record together, an item is never twice and never missing. Each case reads
 * the file as a save writes it at the end of the click's own call, and again after the tick that closes the screen,
 * and counts every kind over the owner's inventory, the cursor, the screen's two price slots, the ground and the
 * record.
 *
 * <p>All three ask for the cobblestone slab, which costs three cobblestone and needs a crafting table. The floor has
 * none, so the errand the hand-over starts ends at once without touching the pack, and the second look sees the pack
 * as the click left it. The owner leaves five in the price slot, so that two are left over: they are in no file while
 * the screen is open (P5) and in the owner's inventory once it has closed.
 *
 * <p>The list of lines is made when the screen opens, and the pack can change while it is open (the companion picks
 * something up), so each case changes the pack after the screen is open: that is how a hand-over meets a stack that is
 * nearly full, which a fresh list never asks for, since it asks only for what the pack lacks.
 *
 * <p>The refusal is the record's door, a stack too heavy for the bound, which the page names in section 5. Not shown
 * here: the other refusals of the hand-over (no room, the sum of the parts, a pack that throws), which
 * {@link CraftChecks} and {@link OneMoveChecks} hold without the record; and a part that finds no room, which the code
 * does not let in at all: it asks for room for every part first and refuses the whole hand-over (all parts or none).
 * Tested in server run 188 (GitHub run 53145179547 at 45427a29), five of five passes.
 */
final class RequestScreenChecks {
    private static final Material KIND = Material.COBBLESTONE;
    private static final Material MADE = Material.COBBLESTONE_SLAB;
    /** What one craft of the slab costs: three in a row. */
    private static final int ASKED = 3;
    private static final int IN_THE_SLOT = 5;
    private static final int LEFT_OVER = IN_THE_SLOT - ASKED;
    private static final int APPLES = 4;
    private static final int APPLE_SLOT = 20;
    private static final int RESULT_SLOT = 2;
    private static final long SMALL_BOUND = 3_000;
    private static final int HEAVY_CHARACTERS = 12_000;
    /** How the door's line for a stack that is too heavy ends (PackDoor); the item's name stands before it. */
    private static final String TOO_HEAVY = " is too heavy to keep safely in the pack, so it is not taken in.";

    private RequestScreenChecks() {
    }

    /** The floors 153 to 155; the shadow has no twin of these, so their names do not start with live_. */
    static List<Check> all() {
        return List.of(new Refused(), new Merged(), new Split());
    }

    private static Map<Integer, ItemStack> copyOf(Map<Integer, ItemStack> slots) {
        Map<Integer, ItemStack> copy = new TreeMap<>();
        slots.forEach((slot, item) -> copy.put(slot, item.clone()));
        return copy;
    }

    /** The screen, the owner and the pack as the three cases need them; each case says what it expects of them. */
    private abstract static class HandOverCheck extends ShadowRecordChecks.ShadowCheck {
        private Map<Material, Integer> totalBefore = Map.of();
        private Map<Material, Integer> ownerBefore = Map.of();
        private Map<Material, Integer> fileBefore = Map.of();
        private Map<Material, Integer> recordBefore = Map.of();
        private Map<Integer, ItemStack> packBefore = Map.of();
        private Map<Integer, ItemStack> packAtOnce = Map.of();

        /** The floor is the number and 99: the live checks' floors start there. */
        HandOverCheck(int number) {
            super(number, RecordUse.LIVE);
        }

        /** What the owner leaves in the price slot. */
        abstract ItemStack inThePriceSlot();

        /** The pack's slots after the screen is open: what it holds when the owner clicks. */
        abstract Map<Integer, ItemStack> packWhenClicked();

        /** What the click puts into the pack by the page's rule, by kind; the file holds it with the record. */
        abstract Map<Material, Integer> handedOver();

        /** What the pack, the price slot and the owner hold, slot by slot, by the page's rule. */
        abstract void judgeWhereItIs(String when);

        /** The steps after the click, which end with the verdict. */
        abstract List<Step> afterTheClick();

        @Override
        final List<Step> script() {
            List<Step> steps = new ArrayList<>();
            steps.add(doIt(this::openTheScreen));
            steps.add(whenThen(this::screenIsOpen, this::changeThePack));
            // The record has followed the change: its slots are the pack's, so that the click is judged against it.
            steps.add(whenThen(() -> screenIsOpen() && shadowIsPack(), this::clickAndLook));
            steps.addAll(afterTheClick());
            return steps;
        }

        // ---- the screen ----

        final boolean screenIsOpen() {
            return self().getOpenInventory().getTopInventory() instanceof MerchantInventory;
        }

        final Inventory screen() {
            return self().getOpenInventory().getTopInventory();
        }

        /** The two price slots; the third is a preview of the result and no item of the owner's. */
        final Map<Material, Integer> inTheScreen() {
            if (!screenIsOpen()) {
                return Map.of();
            }
            return ShadowRecordChecks.tally(Arrays.asList(screen().getItem(0), screen().getItem(1)));
        }

        /** Every kind in the pack, the owner's inventory, the cursor, the screen's slots and on the ground. */
        final Map<Material, Integer> total() {
            return ShadowRecordChecks.plus(everything(), inTheScreen());
        }

        /** What a save does not write: the screen's slots and the cursor, and what lies on the ground. */
        private Map<Material, Integer> outOfTheFile() {
            return ShadowRecordChecks.plus(ShadowRecordChecks.plus(inTheScreen(), onTheCursor()), onTheGround());
        }

        final List<Integer> slotsHolding(Material kind) {
            return carried().entrySet().stream().filter(slot -> slot.getValue().getType() == kind)
                    .map(Map.Entry::getKey).toList();
        }

        // ---- the case ----

        /** The owner carries what the line asks for, so that the list has it; the pack is empty then. */
        private void openTheScreen() {
            clearScene();
            self().getInventory().setItem(0, new ItemStack(KIND, ASKED));
            demo.requests().open(self(), companion);
        }

        private void changeThePack() {
            packWhenClicked().forEach(this::setSlot);
        }

        /**
         * One call: the owner's things and the price slot are set, the baseline is taken, the click is made, and the
         * file is read as a save writes it, before any tick, task or tidying has run since the click.
         */
        private void clickAndLook() {
            self().getInventory().clear();
            // Other things of the owner's, so that the file's inventory side must be left as it was.
            self().getInventory().setItem(APPLE_SLOT, new ItemStack(Material.APPLE, APPLES));
            screen().setItem(0, inThePriceSlot());
            MerchantRecipe chosen = ((MerchantInventory) screen()).getSelectedRecipe();
            expect(((MerchantInventory) screen()).getMerchant().getRecipeCount() == 1 && chosen != null
                    && chosen.getResult().getType() == MADE, "not staged: the screen's one line is not the slab; the"
                    + " line selected is " + chosen);
            totalBefore = total();
            ownerBefore = inInventory(self());
            fileBefore = ShadowRecordChecks.plus(ownerBefore, inPack());
            expect(shadowItems(self()) != null, "not staged: the owner's record cannot be read");
            recordBefore = inShadow(self());
            packBefore = copyOf(carried());
            player.clickNow(RESULT_SLOT, 0, "PICKUP");
            packAtOnce = copyOf(carried());
            expect(screenIsOpen(), "not staged: the screen closed inside the click's own call");
            judgeWhereItIs("at the click's end");
            look("at the click's end", handedOver());
        }

        /**
         * A save now, and what the file holds of the owner's inventory and of the record: each kind as often as the
         * page's rule says, so that none is twice and none is missing beyond what is out of every file, and the
         * record's slots are the pack's.
         *
         * @param inTheFile what the file holds beyond what the owner and the pack held before the click
         */
        final void look(String when, Map<Material, Integer> inTheFile) {
            Map<Material, Integer> play = total();
            expect(play.equals(totalBefore), when + ": all that is in play is " + play + ", and was " + totalBefore
                    + " before the click");
            self().saveData();
            Player file = fromItsFile();
            PlayerRecord.Items items = shadowItems(file);
            expect(items != null, when + ": the file has no record of the companion to read");
            Map<Integer, ItemStack> recordSlots = items == null ? Map.of() : items.slots();
            Map<Material, Integer> found = ShadowRecordChecks.plus(inInventory(file), inShadow(file));
            ShadowRecordChecks.conservation(play, found, outOfTheFile())
                    .forEach(line -> wrong.add(when + ": " + line));
            Map<Material, Integer> shouldHold = ShadowRecordChecks.plus(fileBefore, inTheFile);
            expect(found.equals(shouldHold), when + ": the file holds " + found + ", and should hold " + shouldHold);
            expect(recordSlots.equals(carried()), when + ": the record's slots are " + recordSlots
                    + ", and the pack's are " + carried());
        }

        final Map<Material, Integer> ownerBefore() {
            return ownerBefore;
        }

        final Map<Material, Integer> recordBefore() {
            return recordBefore;
        }

        final Map<Integer, ItemStack> packBefore() {
            return packBefore;
        }

        final Map<Integer, ItemStack> packAtOnce() {
            return packAtOnce;
        }
    }

    /** A hand-over the door takes: the screen closes a tick later and gives back what was not asked for. */
    private abstract static class Accepted extends HandOverCheck {
        Accepted(int number) {
            super(number);
        }

        @Override
        final Map<Material, Integer> handedOver() {
            return Map.of(KIND, ASKED);
        }

        @Override
        final List<Step> afterTheClick() {
            List<Step> steps = new ArrayList<>();
            // The call that sees the screen shut is the one that looks: the tick's own work is done by then.
            steps.add(() -> {
                if (screenIsOpen()) {
                    return WAIT;
                }
                expect(packAtOnce().equals(carried()), "after the tick: the pack is " + carried() + ", and was "
                        + packAtOnce() + " at the click's end");
                expect(inInventory(self()).equals(ShadowRecordChecks.plus(ownerBefore(), Map.of(KIND, LEFT_OVER))),
                        "after the tick: the owner holds " + inInventory(self()) + ", not the apples and the "
                                + LEFT_OVER + " the price slot gave back");
                expect(onTheGround().isEmpty(), "after the tick: " + onTheGround() + " lie on the ground");
                judgeWhereItIs("after the tick");
                look("after the tick", Map.of(KIND, IN_THE_SLOT));
                return verdict("pack " + inPack() + ", file " + savedInFile());
            });
            return steps;
        }

        final void expectLeftOverInTheSlot(String when) {
            ItemStack left = screenIsOpen() ? screen().getItem(0) : null;
            expect(left != null && left.getType() == KIND && left.getAmount() == LEFT_OVER, when
                    + ": the price slot holds " + left + ", not the " + LEFT_OVER + " not asked for");
        }

        /** After the tick the screen is shut, and the slot's rest is in the owner's inventory. */
        final boolean atTheClick(String when) {
            return when.startsWith("at the click");
        }
    }

    /** The door says no: a stack too heavy for the record stays in its slot and nothing is new in the record. */
    private static final class Refused extends HandOverCheck {
        private final ItemStack heavy = heavy(KIND, HEAVY_CHARACTERS, 7).asQuantity(IN_THE_SLOT);

        Refused() {
            super(54);
        }

        @Override
        public String id() {
            return "request_screen_hand_over_refused_is_whole_in_the_live_record";
        }

        @Override
        public String claim() {
            return "A hand-over of a stack too heavy for the record, made on the request screen with room in the pack:"
                    + " the door refuses it and the owner is told once, the stack lies in its price slot as it was,"
                    + " the pack and the record gain nothing, and a save at the click's end, a tick later and after the"
                    + " screen is closed finds each kind once in the file's inventory and record together";
        }

        /** Small, so that the stack is far over it and the pack and what else the record keeps far under. */
        @Override
        long bound() {
            return SMALL_BOUND;
        }

        @Override
        ItemStack inThePriceSlot() {
            return heavy.clone();
        }

        @Override
        Map<Integer, ItemStack> packWhenClicked() {
            return Map.of();
        }

        @Override
        Map<Material, Integer> handedOver() {
            return Map.of();
        }

        @Override
        void judgeWhereItIs(String when) {
            expect(carried().equals(packBefore()), when + ": the pack holds " + carried() + ", and held "
                    + packBefore());
            expect(screenIsOpen() && heavy.equals(screen().getItem(0)), when + ": the stack is not in the price slot"
                    + " as it was: " + (screenIsOpen() ? screen().getItem(0) : "the screen is shut"));
            expect(inInventory(self()).equals(ownerBefore()), when + ": the owner holds " + inInventory(self())
                    + ", and held " + ownerBefore());
            expect(inShadow(self()).equals(recordBefore()), when + ": the record holds " + inShadow(self())
                    + ", and held " + recordBefore());
            long told = player.told().stream().filter(line -> line.endsWith(TOO_HEAVY)).count();
            expect(told == 1, when + ": the owner was told that it is too heavy " + told + " times, not once: "
                    + player.told());
        }

        @Override
        List<Step> afterTheClick() {
            List<Step> steps = new ArrayList<>();
            steps.add(ticks(2));
            steps.add(doIt(() -> {
                judgeWhereItIs("a tick later");
                look("a tick later", Map.of());
            }));
            // Closing the screen gives the stack back to the owner, who then holds all of it, and the file too.
            steps.add(() -> {
                self().closeInventory();
                expect(inInventory(self()).equals(ShadowRecordChecks.plus(ownerBefore(), Map.of(KIND, IN_THE_SLOT))),
                        "after the screen was closed: the owner holds " + inInventory(self()));
                expect(inShadow(self()).equals(recordBefore()), "after the screen was closed: the record holds "
                        + inShadow(self()) + ", and held " + recordBefore());
                look("after the screen was closed", Map.of(KIND, IN_THE_SLOT));
                return verdict("refused with the line told once; pack " + inPack() + ", file " + savedInFile());
            });
            return steps;
        }
    }

    /** Five on an equal stack of ten: all three asked for go onto it, the stack is 13, the rest two come back. */
    private static final class Merged extends Accepted {
        private static final int HELD = 10;

        Merged() {
            super(55);
        }

        @Override
        public String id() {
            return "request_screen_hand_over_merged_is_whole_in_the_live_record";
        }

        @Override
        public String claim() {
            return "A hand-over on the request screen of a stack that goes wholly onto an equal stack in the pack: the"
                    + " one stack grows by what was asked for and no slot is laid beside it, what was not asked for"
                    + " stays in the price slot and is the owner's inventory once the screen is shut, and a save at"
                    + " the click's end and after the tick finds each kind once in the file's inventory and record"
                    + " together";
        }

        @Override
        ItemStack inThePriceSlot() {
            return new ItemStack(KIND, IN_THE_SLOT);
        }

        @Override
        Map<Integer, ItemStack> packWhenClicked() {
            return Map.of(0, new ItemStack(KIND, HELD));
        }

        @Override
        void judgeWhereItIs(String when) {
            ItemStack first = packInventory().getItem(0);
            expect(first != null && first.getType() == KIND && first.getAmount() == HELD + ASKED, when
                    + ": the pack's first slot holds " + first + ", not " + (HELD + ASKED) + " " + KIND);
            expect(slotsHolding(KIND).equals(List.of(0)), when + ": " + KIND + " is in the pack's slots "
                    + slotsHolding(KIND) + ", and should be in slot 0 alone");
            if (atTheClick(when)) {
                expectLeftOverInTheSlot(when);
            }
        }
    }

    /** Five on a stack of 62: two fill it, one goes to another slot, the two not asked for come back. */
    private static final class Split extends Accepted {
        private static final int ROOM = 2;

        Split() {
            super(56);
        }

        @Override
        public String id() {
            return "request_screen_hand_over_split_is_whole_in_the_live_record";
        }

        @Override
        public String claim() {
            return "A hand-over on the request screen of a stack of which part fills an equal stack in the pack and the"
                    + " rest goes to another slot: the first stack is full, the other holds the rest, nothing is on"
                    + " the ground, and a save at the click's end and after the tick finds each kind once in the"
                    + " file's inventory and record together";
        }

        @Override
        ItemStack inThePriceSlot() {
            return new ItemStack(KIND, IN_THE_SLOT);
        }

        @Override
        Map<Integer, ItemStack> packWhenClicked() {
            return Map.of(0, new ItemStack(KIND, KIND.getMaxStackSize() - ROOM));
        }

        @Override
        void judgeWhereItIs(String when) {
            ItemStack first = packInventory().getItem(0);
            expect(first != null && first.getType() == KIND && first.getAmount() == KIND.getMaxStackSize(), when
                    + ": the pack's first slot holds " + first + ", not a full stack of " + KIND);
            List<Integer> others = slotsHolding(KIND).stream().filter(slot -> slot != 0).toList();
            int rest = ASKED - ROOM;
            expect(others.size() == 1 && packInventory().getItem(others.get(0)).getAmount() == rest, when
                    + ": the rest of " + rest + " is not in one other slot, the slots with " + KIND + " are "
                    + slotsHolding(KIND) + " of " + carried());
            if (atTheClick(when)) {
                expectLeftOverInTheSlot(when);
            }
        }
    }
}
