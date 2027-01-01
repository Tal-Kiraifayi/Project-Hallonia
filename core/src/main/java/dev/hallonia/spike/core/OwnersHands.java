package dev.hallonia.spike.core;

import java.util.function.Consumer;

/**
 * An owner, as one who takes what their companion cannot keep as they leave.
 *
 * @param <I> the platform's item
 */
@FunctionalInterface
public interface OwnersHands<I> {
    /**
     * Into their inventory, and what finds no room there on the ground at their feet. What neither takes goes to
     * {@code refused}, for the companion to keep. A throw says that nothing of it was taken.
     */
    PutAwayLines.Place take(I piece, Consumer<I> refused);
}
