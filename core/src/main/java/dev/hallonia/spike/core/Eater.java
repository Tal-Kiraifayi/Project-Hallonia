package dev.hallonia.spike.core;

import java.util.List;
import java.util.Optional;

/** A companion's body as its meal ({@link Meal}) sees it; each platform's adapter answers. */
public interface Eater<I> {
    double health();

    double greatestHealth();

    /** Puts this piece in its main hand and has the game start the use of it, as a player's right click does. */
    void startEating(I piece);

    /** True while the game has it use an item. */
    boolean isUsingAnItem();

    /** Has the game stop the use, unfinished. */
    void stopUsing();

    /** True if its main hand is empty, or holds this remainder of a meal. */
    boolean handIsEmptyOrHolds(Optional<I> remainder);

    /** Whether every status effect this food gives is on it now. */
    boolean hasAllEffectsOf(I food);

    /** The names of this food's effects that are on it now, for the log. */
    List<String> effectsNowOn(I food);

    /** Puts on it what the pack says it wears and holds. */
    void dress();

    /** Drops this at its feet; a throw means that it did not come into the world. */
    void drop(I item);
}
