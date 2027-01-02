package dev.hallonia.spike.core.loop;

import dev.hallonia.spike.core.TypedWord;
import java.util.Arrays;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Which words the owner types after {@code /companion} raise the companion's version (loop contract, section 6,
 * "Versions"): the ones that change what the companion does. "The others do not." Every typed word is on one of the two
 * lists; a test fails for a new word until it is put on one.
 *
 * <p>A word on the contract's list raises the version only when the order is taken on, not when it is typed (same
 * section; Proposed, 2026-12-07): {@link #RAISE_THE_VERSION_WHEN} says when, for each. The four words the AI shares go
 * by their outcome ({@link Outcome#raisesTheVersion}), through the same entry point as the AI's order; the adapter
 * holds the rule for the others beside the code that carries them out.
 */
public final class TypedWords {
    /** Each word of the contract's list, and no others, with when it raises the version. */
    public static final Map<String, String> RAISE_THE_VERSION_WHEN = Arrays.stream(TypedWord.values())
            .collect(Collectors.toUnmodifiableMap(TypedWord::wire, TypedWord::raisesTheVersionWhen));
    /** The contract's list, and no others. */
    public static final Set<String> RAISE_THE_VERSION = RAISE_THE_VERSION_WHEN.keySet();
    /**
     * The contract's list of the others, with the three typed words it does not name, which are others too:
     * {@code fresh} makes a new companion, whose version starts at 0, {@code ask} raises a request, not an order, and
     * {@code book} only reads.
     */
    public static final Set<String> LEAVE_THE_VERSION =
            Set.of("backlog", "pack", "trade", "kit", "pose", "skin", "swing", "hunger", "mob", "help", "fresh", "ask",
                    "book");

    private TypedWords() {
    }

    /** True if this word, typed and taken on as {@link #RAISE_THE_VERSION_WHEN} says, raises the version. */
    public static boolean raiseTheVersion(String typedWord) {
        return RAISE_THE_VERSION.contains(typedWord);
    }
}
