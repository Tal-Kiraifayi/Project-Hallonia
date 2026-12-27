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

    private RecordBound() {
    }

    /**
     * @param slots the pack slots to give back
     * @param beside the places in {@code beside} to give back
     * @param stillOver how many bytes the record is over the bound with those gone: only unread bytes, which are
     *     never cut (they came out of a record within the bound), are left to cause it; 0 if it then fits
     */
    public record Overflow(List<Integer> slots, List<Integer> beside, int stillOver) {
    }

    private record Candidate(boolean isSlot, int place, int length) {
    }

    /**
     * What to give back, slots and {@code beside} ranked together, heaviest first (a slot before a beside item, the
     * lower place first, among equals), until the record fits the bound. One oversized beside item is the only one to
     * go while the rest fits. Unread bytes are never cut.
     */
    public static Overflow slotsToGiveBack(CompanionRecord record, int bound) {
        List<Candidate> ranked = new ArrayList<>();
        record.slots().forEach((slot, bytes) -> ranked.add(new Candidate(true, slot, bytes.length)));
        for (int index = 0; index < record.beside().size(); index++) {
            ranked.add(new Candidate(false, index, record.beside().get(index).length));
        }
        ranked.sort(Comparator.comparingInt(Candidate::length).reversed()
                .thenComparing((Candidate candidate) -> !candidate.isSlot()).thenComparingInt(Candidate::place));
        int total = record.size();
        List<Integer> slots = new ArrayList<>();
        List<Integer> beside = new ArrayList<>();
        for (Candidate candidate : ranked) {
            if (total <= bound) {
                break;
            }
            total -= candidate.length();
            (candidate.isSlot() ? slots : beside).add(candidate.place());
        }
        return new Overflow(slots, beside, Math.max(0, total - bound));
    }
}
