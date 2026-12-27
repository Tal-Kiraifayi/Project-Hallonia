package dev.hallonia.spike.core;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * The bound on a stored record: a byte array of 16 MiB makes the player's whole file unreadable, so all item bytes of a
 * record together stay under {@link #BYTES} (Proposed). Over it, the heaviest stack leaves the pack first, and so on
 * until the record fits.
 */
public final class RecordBound {
    public static final int BYTES = 1_048_576;

    private RecordBound() {
    }

    /**
     * @param slots the pack slots to give back, heaviest first
     * @param stillOver how many bytes the record is over the bound with those gone: only {@code beside} and unread
     *     bytes are left to cause it, and they are never cut; 0 if it then fits. A caller is told, so that it can give
     *     a {@code beside} item back; {@link CompanionRecord#write} refuses a record over the bound.
     */
    public record Overflow(List<Integer> slots, int stillOver) {
    }

    /**
     * The slots to give back, heaviest first (the lower slot first among equals), until the record fits the bound.
     * Only a pack slot can be given: if the record is over with every slot gone, {@code stillOver} says by how much.
     */
    public static Overflow slotsToGiveBack(CompanionRecord record, int bound) {
        List<Map.Entry<Integer, byte[]>> heaviest = new ArrayList<>(record.slots().entrySet());
        heaviest.sort(Comparator.<Map.Entry<Integer, byte[]>>comparingInt(entry -> entry.getValue().length)
                .reversed().thenComparing(Map.Entry::getKey));
        int total = record.size();
        List<Integer> give = new ArrayList<>();
        for (Map.Entry<Integer, byte[]> entry : heaviest) {
            if (total <= bound) {
                break;
            }
            total -= entry.getValue().length;
            give.add(entry.getKey());
        }
        return new Overflow(give, Math.max(0, total - bound));
    }
}
