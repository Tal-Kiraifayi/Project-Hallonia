package dev.hallonia.spike.core;

import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.BiPredicate;

/**
 * The end state of a drag into the pack (the stored-record page, section 10.4): the event says exactly what each
 * dragged slot will hold, and the game then fills only empty slots or adds to the same item. Until a dragged slot has
 * changed the pack is written as the drag will leave it, with no cursor and nothing beside it; once one has changed
 * the game has filled, the drag is over, and the pack is written as it is. A refused drag is no image at all.
 *
 * @param <I> the platform's item
 */
public final class DragImage<I> {
    private final Set<Integer> dragged;
    private final Map<Integer, I> before;
    private final Map<Integer, I> after;
    private final BiPredicate<I, I> same;

    /**
     * @param dragged the pack slots the drag touches
     * @param before what they held, filled ones only, copied so that a later change is seen
     * @param after what the event says they will hold, filled ones only
     * @param same whether two items are the same item, amount and data too
     */
    public DragImage(Set<Integer> dragged, Map<Integer, I> before, Map<Integer, I> after, BiPredicate<I, I> same) {
        this.dragged = new HashSet<>(dragged);
        this.before = new TreeMap<>(before);
        this.after = new TreeMap<>(after);
        this.same = same;
    }

    /**
     * The pack as a write must have it now.
     *
     * @param pack the filled slots of the pack as they are now
     * @return the pack with the dragged slots as they will be; empty if any dragged slot is no longer as it was
     *     before, which means the game has filled them and the pack as it is is the truth
     */
    public Optional<Map<Integer, I>> endState(Map<Integer, I> pack) {
        for (int slot : dragged) {
            I was = before.get(slot);
            I now = pack.get(slot);
            boolean unchanged = was == null ? now == null : now != null && same.test(was, now);
            if (!unchanged) {
                return Optional.empty();
            }
        }
        Map<Integer, I> end = new TreeMap<>(pack);
        for (int slot : dragged) {
            I filled = after.get(slot);
            if (filled == null) {
                end.remove(slot);
            } else {
                end.put(slot, filled);
            }
        }
        return Optional.of(end);
    }
}
