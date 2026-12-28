package dev.hallonia.spike.core;

import java.util.function.BiPredicate;

/**
 * Two places exchange what they hold. Each place is written once; then both are read again, and only what they hold by
 * then counts, not whether a write threw. An undo starts only if a write threw or a place was read and holds something
 * else than it should: each place is then given back what it held, on its own, so that a throw at one does not keep
 * the other from its undo, and both are read again. If both writes came back without a throw and a place cannot be
 * read, nothing more is written: UNKNOWN.
 *
 * <p>Not "both or neither" in every case: UNKNOWN can leave a stack twice (X/X or Y/Y) or gone, in play and not only in
 * a file. The caller records it as it stands and logs it; before this slice is merged it has to stop the companion,
 * as pull request #452 does for items in doubt. No retry and no guessed compensation here.
 *
 * <p>{@link GiveBack} is not enough here: its undo is one step that stops at its first throw, and a write that did not
 * take without a throw is not seen by it. No exception goes out of here; an Error does.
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
        boolean threw = attempt(() -> {
            one.put(otherHeld);
            other.put(oneHeld);
        });
        Boolean firstIs = holds(one, otherHeld, same);
        Boolean secondIs = holds(other, oneHeld, same);
        if (Boolean.TRUE.equals(firstIs) && Boolean.TRUE.equals(secondIs)) {
            return Outcome.EXCHANGED;
        }
        if (!threw && !Boolean.FALSE.equals(firstIs) && !Boolean.FALSE.equals(secondIs)) {
            // Both writes came back and nothing was seen to differ, but a place cannot be read: what it holds is not
            // known, and a guess written over it could make it worse. Nothing more is written.
            return Outcome.UNKNOWN;
        }
        attempt(() -> one.put(oneHeld));
        attempt(() -> other.put(otherHeld));
        return Boolean.TRUE.equals(holds(one, oneHeld, same)) && Boolean.TRUE.equals(holds(other, otherHeld, same))
                ? Outcome.UNDONE : Outcome.UNKNOWN;
    }

    /**
     * As {@link #make(Place, Object, Place, Object, BiPredicate)}, for the items of a companion: they are in doubt
     * ({@link ItemMoves#unknown}) if the answer is UNKNOWN, and also if an Error came between the two writes, which are
     * then neither made nor undone for sure. The Error goes on to the caller.
     *
     * @param what the exchange, in the log's words
     */
    public static <T> Outcome make(ItemMoves moves, String what, Place<T> one, T oneHeld, Place<T> other, T otherHeld,
                                   BiPredicate<T, T> same) {
        Outcome outcome = Outcome.UNKNOWN;
        try {
            outcome = make(one, oneHeld, other, otherHeld, same);
            return outcome;
        } finally {
            if (outcome == Outcome.UNKNOWN) {
                moves.unknown(what);
            }
        }
    }

    /** @return true if the write threw; what the places then hold is read, and that is the answer */
    private static boolean attempt(Runnable write) {
        try {
            write.run();
            return false;
        } catch (RuntimeException failed) {
            return true;
        }
    }

    /** @return whether the place holds the item; null if it cannot be read */
    private static <T> Boolean holds(Place<T> place, T item, BiPredicate<T, T> same) {
        try {
            return same.test(place.now(), item);
        } catch (RuntimeException unread) {
            return null;
        }
    }
}
