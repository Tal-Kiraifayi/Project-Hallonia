package dev.hallonia.spike.core;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * The bound on a stored record: a byte array of 16 MiB makes the player's whole file unreadable, so all item bytes of a
 * record together stay under {@link #BYTES} (Proposed). Over it, the heaviest stack leaves first, and so on until the
 * record fits.
 */
public final class RecordBound {
    public static final int BYTES = 1_048_576;
    /** What the container holds besides item bytes: our keys and the list framing (an estimate, rounded up). */
    public static final int FIXED = 512;
    /** What each row of a list holds besides its bytes: key names, the slot number and the framing (an estimate). */
    public static final int PER_ROW = 96;

    private RecordBound() {
    }

    /**
     * @param slots the pack slots to give back
     * @param beside the places in {@code beside} to give back
     * @param stillOver how many bytes the container is over the bound with those gone: unread bytes, which are never
     *     cut (they came out of a record within the bound), and the keys of a newer version kept beside them are left
     *     to cause it; 0 if it then fits
     */
    public record Overflow(List<Integer> slots, List<Integer> beside, long stillOver) {
    }

    private record Candidate(boolean isSlot, int place, int length) {
    }

    /**
     * What to give back, slots and {@code beside} ranked together, heaviest first (a slot before a beside item, the
     * lower place first, among equals), until the readable items fit the bound. One oversized beside item is the only
     * one to go while the rest fits. Unread bytes never push an item out and are never cut: they count in
     * {@code stillOver} only.
     */
    public static Overflow slotsToGiveBack(CompanionRecord record, int bound) {
        return slotsToGiveBack(record, bound, 0, 0);
    }

    /**
     * As above, counting what else goes into the container: {@code fixed} bytes (our keys and the unknown keys kept)
     * and {@code perRow} bytes of framing for each row, a row given back taking its framing with it.
     */
    public static Overflow slotsToGiveBack(CompanionRecord record, int bound, long fixed, int perRow) {
        List<Candidate> ranked = new ArrayList<>();
        record.slots().forEach((slot, bytes) -> ranked.add(new Candidate(true, slot, bytes.length + perRow)));
        for (int index = 0; index < record.beside().size(); index++) {
            ranked.add(new Candidate(false, index, record.beside().get(index).length + perRow));
        }
        ranked.sort(Comparator.comparingInt(Candidate::length).reversed()
                .thenComparing((Candidate candidate) -> !candidate.isSlot()).thenComparingInt(Candidate::place));
        long unreadBytes = 0;
        for (CompanionRecord.Unread each : record.unread()) {
            unreadBytes += each.bytes().length;
        }
        int unreadRows = record.unread().size();
        int rows = record.slots().size() + record.beside().size();
        // Only readable items are trimmed, for their own size: unread bytes (they came out of a record within the bound)
        // are kept as they are and only counted in what is still over.
        long readable = (long) record.size() - unreadBytes + fixed + (long) perRow * rows;
        long total = readable + unreadBytes + (long) perRow * unreadRows;
        List<Integer> slots = new ArrayList<>();
        List<Integer> beside = new ArrayList<>();
        for (Candidate candidate : ranked) {
            if (readable <= bound) {
                break;
            }
            readable -= candidate.length();
            total -= candidate.length();
            (candidate.isSlot() ? slots : beside).add(candidate.place());
        }
        return new Overflow(slots, beside, Math.max(0L, total - bound));
    }
}
