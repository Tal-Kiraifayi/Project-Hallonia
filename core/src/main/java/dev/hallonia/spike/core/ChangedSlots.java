package dev.hallonia.spike.core;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.BiPredicate;
import java.util.function.Function;
import java.util.function.UnaryOperator;

/**
 * What changed in the pack since the last write, so that only a changed slot is turned into bytes again. It keeps, for
 * each filled slot, a copy of the item as it was encoded and its bytes; an item that equals its copy is not encoded
 * again. An item that cannot be encoded is reported at each update; it is
 * tried again only when the item in that slot has changed, as a slot that works is.
 *
 * @param <I> the platform's item
 */
public final class ChangedSlots<I> {
    /**
     * @param slots the bytes of each slot that could be encoded
     * @param failed the slots whose item could not be turned into bytes
     * @param encoded how many slots were encoded in this update
     * @param removed how many slots lost their bytes: emptied, or an item that cannot be encoded now
     */
    public record Result(Map<Integer, byte[]> slots, List<Integer> failed, int encoded, int removed) {
        /** True if the bytes differ from those of the last update. */
        public boolean changed() {
            return encoded > 0 || removed > 0;
        }
    }

    private final UnaryOperator<I> copy;
    private final BiPredicate<I, I> same;
    private final Function<I, byte[]> encode;
    private final Map<Integer, I> seen = new HashMap<>();
    private final Map<Integer, byte[]> bytes = new HashMap<>();
    private final Map<Integer, I> failedWith = new HashMap<>();

    /**
     * @param copy a copy of an item, so that a later change of the item itself is seen
     * @param same whether two items are the same item
     * @param encode the item's bytes; throws a RuntimeException if it cannot
     */
    public ChangedSlots(UnaryOperator<I> copy, BiPredicate<I, I> same, Function<I, byte[]> encode) {
        this.copy = copy;
        this.same = same;
        this.encode = encode;
    }

    /** Takes the pack as it is now (filled slots only) and gives the bytes of every slot that can be encoded. */
    public Result update(Map<Integer, I> now) {
        int encoded = 0;
        int removed = 0;
        List<Integer> failed = new ArrayList<>();
        for (Map.Entry<Integer, I> entry : now.entrySet()) {
            int slot = entry.getKey();
            I item = entry.getValue();
            if (seen.containsKey(slot) && same.test(seen.get(slot), item)) {
                continue;
            }
            if (failedWith.containsKey(slot) && same.test(failedWith.get(slot), item)) {
                failed.add(slot);
                continue;
            }
            try {
                byte[] made = encode.apply(item);
                failedWith.remove(slot);
                seen.put(slot, copy.apply(item));
                bytes.put(slot, made);
                encoded++;
            } catch (RuntimeException cannot) {
                // First, before anything that can throw: the bytes stored are of an item that is gone, and the file must
                // lose them, or it holds it twice.
                boolean had = bytes.remove(slot) != null;
                seen.remove(slot);
                if (had) {
                    removed++;
                }
                failedWith.put(slot, copy.apply(item));
                failed.add(slot);
            }
        }
        failedWith.keySet().removeIf(slot -> !now.containsKey(slot));
        // Over the bytes as well as the copies: a slot whose copy was lost with a throw must not keep its bytes.
        Set<Integer> kept = new HashSet<>(seen.keySet());
        kept.addAll(bytes.keySet());
        for (Integer slot : kept) {
            if (!now.containsKey(slot)) {
                seen.remove(slot);
                bytes.remove(slot);
                removed++;
            }
        }
        return new Result(new TreeMap<>(bytes), failed, encoded, removed);
    }
}
