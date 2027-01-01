package dev.hallonia.spike.core;

import java.util.Collection;
import java.util.Optional;
import java.util.function.Predicate;

/** A companion's pack as its meal ({@link Meal}) sees it; each platform's adapter answers. */
public interface Larder<I> {
    /** One piece, a copy, of the first food in the carried rows that is wanted; empty if there is none. */
    Optional<I> firstFood(Predicate<I> wanted);

    /** Takes this piece out of the pack. False if the pack did not have it; if it throws, the pack has it still. */
    boolean takeOut(I piece);

    /** Puts this into the carried rows; what has no room there is the answer. */
    Collection<I> takeIn(I item);

    /** True while it is not known where every item is: no meal is begun then, and nothing goes in. */
    boolean isInDoubt();

    /** True while its companion stands still for its record's sake: nothing goes in. */
    boolean isClosed();
}
