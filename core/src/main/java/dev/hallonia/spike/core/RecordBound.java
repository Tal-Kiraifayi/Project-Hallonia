package dev.hallonia.spike.core;

/**
 * The sizes of a stored record. Two numbers, of two kinds:
 *
 * <ul>
 *   <li>{@link #ARRAY_LIMIT}: the game refuses a byte array of 16 MiB on reading, and then the player's whole file is
 *       unreadable. This is the only limit the file has, and it is for one array: an item whose own bytes reach it can
 *       not be stored and is left out by the writer. No readable item is ever left out for the sum.
 *   <li>{@link #BYTES}: the bound for the sum (Proposed). It is no cut: a write over it is whole and says by how much
 *       it is over ({@link CompanionRecord.Written#stillOver}); the doors of a pack take nothing in that would make the
 *       record larger while it is over ({@link #doorTakes}).
 * </ul>
 */
public final class RecordBound {
    public static final int BYTES = 1_048_576;
    /** The game's limit for one byte array: 16,777,216 bytes or more is refused on reading (P8 of the page). */
    public static final int ARRAY_LIMIT = 16_777_216;
    /** What the container holds besides item bytes: our keys and the list framing (an estimate, rounded up). */
    public static final int FIXED = 512;
    /** What each row of a list holds besides its bytes: key names, the slot number and the framing (an estimate). */
    public static final int PER_ROW = 96;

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
}
