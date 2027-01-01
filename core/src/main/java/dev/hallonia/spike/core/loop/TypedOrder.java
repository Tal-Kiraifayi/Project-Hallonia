package dev.hallonia.spike.core.loop;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * An order the owner gave in the game, typed after {@code /companion} or chosen on the request screen, that was taken
 * on: what the decision log's {@code order_typed} line records (loop contract, section 5): the word, its arguments as
 * the game checked them, and its outcome.
 *
 * @param arguments the word's own arguments, in the order the line writes them; none for a word that takes none
 * @param outcome the outcome in the contract's words (section 3) where the word has one there; {@code come} and
 *     {@code drop}, which section 3 gives none, are {@link Outcome#DONE} when taken on
 */
public record TypedOrder(String word, Map<String, Object> arguments, Outcome outcome) {
    public TypedOrder {
        Objects.requireNonNull(word, "word");
        Objects.requireNonNull(outcome, "outcome");
        arguments = Collections.unmodifiableMap(new LinkedHashMap<>(arguments));
    }

    /** A word taken on with no arguments. */
    public static TypedOrder of(String word, Outcome outcome) {
        return new TypedOrder(word, Map.of(), outcome);
    }
}
