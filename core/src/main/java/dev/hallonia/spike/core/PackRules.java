package dev.hallonia.spike.core;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;
import java.util.stream.IntStream;

/**
 * How a companion's pack is laid out, and what a new companion's holds: like a player's, four rows of pack, then a row
 * of worn and held items. What lies in the worn and held slots is what the body shows. The screen is a chest of five
 * rows, which cannot draw a player's icons of empty slots, so an empty worn slot shows a marker that says what goes
 * there. The platform keeps the items and draws the screen. No game types.
 */
public final class PackRules {
    public static final int SLOTS_IN_A_ROW = 9;
    /** All slots of the screen that are the pack's. */
    public static final int SIZE = 5 * SLOTS_IN_A_ROW;
    /** The carried slots, every row above the bottom one. */
    public static final int STORAGE_SLOTS = 4 * SLOTS_IN_A_ROW;
    /** The slots of the bottom row that hold nothing and say what the row is. */
    public static final List<Integer> FILLER_SLOTS = List.of(42);
    /** Where the Book of Life is shown; a filler on a platform that has none. */
    public static final int BOOK_SLOT = 43;
    /** The slot that shows how hungry the companion is. */
    public static final int HUNGER_GAUGE_SLOT = 44;
    /** What a filler slot says. */
    public static final String FILLER_LABEL = "Worn and held items are in this row";
    /** The pieces of bread a new companion has beside its kit, where it is given one. */
    public static final int RATION_PIECES = 8;
    /** The slots that hold what the companion has: the carried rows and the worn row, not the fillers or the gauge. */
    public static final List<Integer> CARRIED_SLOTS =
            IntStream.rangeClosed(0, Worn.OFF_HAND.index()).boxed().toList();

    /** The worn and held slots, in the order they lie in the bottom row. */
    public enum Worn {
        HELMET(36, "Helmet"),
        CHESTPLATE(37, "Chestplate"),
        LEGGINGS(38, "Leggings"),
        BOOTS(39, "Boots"),
        MAIN_HAND(40, "Main hand"),
        OFF_HAND(41, "Off hand");

        private final int index;
        private final String label;

        Worn(int index, String label) {
            this.index = index;
            this.label = label;
        }

        public int index() {
            return index;
        }

        public String label() {
            return label;
        }

        /** What the marker of this slot says while it is empty. */
        public String emptyLabel() {
            return label + " (empty)";
        }

        /** Either hand holds anything; an armour slot takes only what a player could wear there. */
        public boolean accepts(boolean wornThereByAPlayer) {
            return this == MAIN_HAND || this == OFF_HAND || wornThereByAPlayer;
        }

        public static Optional<Worn> at(int index) {
            return Arrays.stream(values()).filter(worn -> worn.index == index).findFirst();
        }
    }

    private PackRules() {
    }

    /** The title of the pack's screen. */
    public static String title(String companionName) {
        return companionName + "'s pack";
    }

    /**
     * Where a shift-click puts an item on, as it does for a player: the slot it is made for, if that is free; never the
     * main hand. Empty: it goes into the carried slots.
     */
    public static Optional<Worn> wornByAShiftClick(Predicate<Worn> isMadeFor, Predicate<Worn> isFree) {
        return Arrays.stream(Worn.values())
                .filter(worn -> worn != Worn.MAIN_HAND && isMadeFor.test(worn) && isFree.test(worn))
                .findFirst();
    }
}
