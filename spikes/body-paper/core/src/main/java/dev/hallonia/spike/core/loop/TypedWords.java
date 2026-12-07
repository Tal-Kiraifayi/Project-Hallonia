package dev.hallonia.spike.core.loop;

import java.util.Set;

/**
 * Which words the owner types after {@code /companion} raise the companion's version (loop contract, section 6,
 * "Versions"): the ones that change what the companion does. "The others do not." Every typed word is on one of the two
 * lists; a test fails for a new word until it is put on one.
 */
public final class TypedWords {
    /** The contract's list, and no others. */
    public static final Set<String> RAISE_THE_VERSION =
            Set.of("follow", "hold", "gather", "craft", "smelt", "resume", "drop", "come");
    /**
     * The contract's list of the others, with the two typed words it does not name, which are others too: {@code fresh}
     * makes a new companion, whose version starts at 0, and {@code ask} raises a request, not an order.
     */
    public static final Set<String> LEAVE_THE_VERSION =
            Set.of("backlog", "pack", "trade", "kit", "pose", "skin", "swing", "hunger", "mob", "help", "fresh", "ask");

    private TypedWords() {
    }

    public static boolean raiseTheVersion(String typedWord) {
        return RAISE_THE_VERSION.contains(typedWord);
    }
}
