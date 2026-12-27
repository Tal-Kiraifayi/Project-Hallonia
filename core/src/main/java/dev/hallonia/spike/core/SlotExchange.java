package dev.hallonia.spike.core;

import java.util.function.BiPredicate;

/**
 * Two places exchange what they hold, both or neither. Each place is written once; then both are read again, and only
 * what they hold by then counts, not whether a write threw. If the exchange is not what they hold, each place is given
 * back what it held, on its own, so that a throw at one does not keep the other from its undo, and both are read again.
 *
 * <p>{@link GiveBack} is not enough here: its undo is one step that stops at its first throw, and a write that did not
 * take without a throw is not seen by it. Nothing here throws.
 */
public final class SlotExchange {
    private SlotExchange() {
    }

    /**
     * One of the two places. Both calls may throw.
     *
     * @param <T> one item, as the caller's game has it
     */
    public interface Place<T> {
        /** What it holds now. */
        T now();

        /** Makes it hold this item. */
        void put(T item);
    }

    /** What came of it, as the two places were read at the end. */
    public enum Outcome {
        /** Each holds what the other held. */
        EXCHANGED,
        /** Each holds what it held before. */
        UNDONE,
        /** Neither of the two: a write and its undo both failed, or a place cannot be read. */
        UNKNOWN
    }

    /**
     * @param one the place written first
     * @param oneHeld what it held, a copy that no write can change
     * @param other the place written second
     * @param otherHeld what that one held, a copy too
     * @param same true if two items are the same in every way, with "nothing" the same as "nothing"
     */
    public static <T> Outcome make(Place<T> one, T oneHeld, Place<T> other, T otherHeld, BiPredicate<T, T> same) {
        attempt(() -> {
            one.put(otherHeld);
            other.put(oneHeld);
        });
        if (holds(one, otherHeld, same) && holds(other, oneHeld, same)) {
            return Outcome.EXCHANGED;
        }
        attempt(() -> one.put(oneHeld));
        attempt(() -> other.put(otherHeld));
        return holds(one, oneHeld, same) && holds(other, otherHeld, same) ? Outcome.UNDONE : Outcome.UNKNOWN;
    }

    private static void attempt(Runnable write) {
        try {
            write.run();
        } catch (RuntimeException failed) {
            // What the places hold is read after every write; that reading is the answer, not this throw.
        }
    }

    private static <T> boolean holds(Place<T> place, T item, BiPredicate<T, T> same) {
        try {
            return same.test(place.now(), item);
        } catch (RuntimeException unread) {
            return false;
        }
    }
}
