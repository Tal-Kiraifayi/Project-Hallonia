package dev.hallonia.spike.core;

import java.util.Optional;
import java.util.function.Predicate;

/**
 * Whether a click on the pack's window can put something into the pack, and what (section 10.4, rule 3 of the door): by
 * the click's own type and what the slot, the cursor and the hotbar hold NOW, never by the action the event named when
 * it was made, which a handler that changed the cursor or the hotbar has made out of date.
 */
public final class ComesIntoPack {
    private ComesIntoPack() {
    }

    /** The click types of the game's own list; {@link #OTHER} is any it has that this does not know. */
    public enum Click {
        LEFT, SHIFT_LEFT, RIGHT, SHIFT_RIGHT, NUMBER_KEY, SWAP_OFFHAND, DOUBLE_CLICK, DROP, CONTROL_DROP, CREATIVE,
        MIDDLE, WINDOW_BORDER_LEFT, WINDOW_BORDER_RIGHT, UNKNOWN, OTHER;

        /** The click of this name, or {@link #OTHER}. */
        public static Click named(String name) {
            try {
                return valueOf(name);
            } catch (IllegalArgumentException unknown) {
                return OTHER;
            }
        }
    }

    /**
     * What comes in.
     *
     * @param incoming the item that comes into the pack
     * @param displaced what it takes out of the slot in the same move; null if the slot is empty
     * @param shift true if it goes wherever the game's shift-click puts it, not into the clicked slot
     * @param <I> the platform's item
     */
    public record Move<I>(I incoming, I displaced, boolean shift) {
    }

    /**
     * @param click the click's type
     * @param inPack true if the clicked slot is in the pack's own part of the window
     * @param current what the clicked slot holds now
     * @param cursor what the cursor holds now
     * @param hotbar what the hotbar slot a number key names holds now; null for another click
     * @param nothing true for an empty or air item
     * @param bundle true for a bundle: with a bundle in the slot, on the cursor or on the hotbar, nothing is credited
     * @return the move that puts something into the pack, or empty if this click puts nothing in
     */
    public static <I> Optional<Move<I>> of(Click click, boolean inPack, I current, I cursor, I hotbar,
                                           Predicate<I> nothing, Predicate<I> bundle) {
        // Judged as nothing displaced for a bundle: the bundle's row is then not subtracted, which errs to refusing.
        I displaced = nothing.test(current) || bundle.test(current) ? null : current;
        // Design rule 3: no credit for the displaced slot when the cursor or the hotbar item is a bundle either.
        I held = click == Click.NUMBER_KEY ? hotbar : cursor;
        if (held != null && bundle.test(held)) {
            displaced = null;
        }
        switch (click) {
            case LEFT, RIGHT -> {
                // A put-down, a swap or a merge onto the slot: only with something held, and only in the pack.
                return inPack && !nothing.test(cursor) ? Optional.of(new Move<>(cursor, displaced, false))
                        : Optional.empty();
            }
            case NUMBER_KEY -> {
                return inPack && hotbar != null && !nothing.test(hotbar)
                        ? Optional.of(new Move<>(hotbar, displaced, false)) : Optional.empty();
            }
            case SHIFT_LEFT, SHIFT_RIGHT -> {
                return !inPack && !nothing.test(current) ? Optional.of(new Move<>(current, null, true))
                        : Optional.empty();
            }
            default -> {
                // The off-hand key has its own door; a double-click, a throw, a middle click and the rest take out of
                // the pack or move nothing, and a creative click is no click of a player of this plugin's.
                return Optional.empty();
            }
        }
    }
}
