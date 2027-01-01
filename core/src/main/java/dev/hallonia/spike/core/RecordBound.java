package dev.hallonia.spike.core;

import java.util.List;
import java.util.function.LongSupplier;

/**
 * The sizes of a stored record. Two numbers, of two kinds:
 *
 * <ul>
 *   <li>{@link #ARRAY_LIMIT}: the game refuses a byte array of 16 MiB on reading, and then the player's whole file is
 *       unreadable. This is the only limit the file has, and it is for one array: an item whose own bytes reach it can
 *       not be stored and is left out by the writer. No readable item is ever left out for the sum.
 *   <li>{@link #BYTES}: the bound for the sum, 1 MiB (Confirmed: the owner, 2026-12-28). It is no
 *       cut: a write over it is whole and says by how much it is over ({@link CompanionRecord.Written#stillOver}); the
 *       doors of a pack take nothing in that would make the record larger while it is over ({@link #doorTakes}).
 * </ul>
 */
public final class RecordBound {
    public static final int BYTES = 1_048_576;
    /** The game's limit for one byte array: 16,777,216 bytes or more is refused on reading (P8 of the page). */
    public static final int ARRAY_LIMIT = 16_777_216;
    /**
     * What the container holds besides item bytes: our keys and the list framing (an estimate, rounded up). The 60 bytes
     * of a mark ({@link SavedMark}) are in it once, whether one is there or not, so that a door admits the same before,
     * during and after a try to lift a freeze.
     */
    public static final int FIXED = 512;
    /** What each row of a list holds besides its bytes: key names, the slot number and the framing (an estimate). */
    public static final int PER_ROW = 96;

    /**
     * What a live record holds beside what the companion has: the bytes nobody here can read, and what a newer version
     * keeps in the container.
     *
     * @param bytes as {@link CompanionRecord#counted} counts them
     * @param measured false if a part could not be measured; {@code bytes} then leaves it out
     */
    public record Kept(long bytes, boolean measured) {
        public static final Kept NOTHING = new Kept(0L, true);

        /** @param outside measures what a newer version keeps; a throw is "could not be measured" */
        public static Kept of(List<CompanionRecord.Unread> unread, LongSupplier outside) {
            long rows = 0L;
            for (CompanionRecord.Unread each : unread) {
                rows += rowCost(each.bytes().length);
            }
            try {
                return new Kept(rows + outside.getAsLong(), true);
            } catch (RuntimeException unmeasured) {
                return new Kept(rows, false);
            }
        }
    }

    /** What a door says of a move (the page, section 10.4, rule 2). */
    public enum DoorAnswer {
        TAKES,
        /** Too heavy for what the companion has by itself. */
        TOO_HEAVY,
        /** It would fit but for what is kept, or a part of that could not be measured. */
        KEPT_FILLS_IT
    }

    private RecordBound() {
    }

    /** True if these bytes can be one array of the record; false for one the game would refuse to read back. */
    public static boolean storable(byte[] bytes) {
        return bytes.length < ARRAY_LIMIT;
    }

    /** What a row for an item of this many bytes adds to the record, as {@link CompanionRecord#counted} counts. */
    public static long rowCost(int itemBytes) {
        return (long) itemBytes + PER_ROW;
    }

    /**
     * The question of a door (the page, section 5): may an item come in?
     *
     * @param before what the whole record takes now, counted as a write counts
     * @param after what it would take after the move
     * @param measured false if a part of it could not be measured: a move that makes the record larger is then
     *     refused, for 0 is no proof of room
     * @param bound the bound for the sum
     * @return true if the move leaves the record as large or smaller (over the bound too: taking out is always
     *     allowed), or makes it larger and still under the bound with everything measured
     */
    public static boolean doorTakes(long before, long after, boolean measured, long bound) {
        if (after <= before) {
            return true;
        }
        return measured && after <= bound;
    }

    /**
     * {@link #doorTakes} for the whole record, with what is kept in it counted too, and why not.
     *
     * @param before what the companion has takes now, without what is kept
     * @param after the same after the move
     */
    public static DoorAnswer doorAnswers(long before, long after, Kept kept, long bound) {
        if (doorTakes(before + kept.bytes(), after + kept.bytes(), kept.measured(), bound)) {
            return DoorAnswer.TAKES;
        }
        return doorTakes(before, after, true, bound) ? DoorAnswer.KEPT_FILLS_IT : DoorAnswer.TOO_HEAVY;
    }
}
