package dev.hallonia.spike.core;

import java.util.Arrays;
import java.util.Optional;

/**
 * The words the owner types after {@code /companion} that give the companion an order, and no others: the contract's
 * list of the words that raise the version (loop contract, section 6, "Versions"). One definition of each word's text
 * and of when it raises the version; {@code TypedWords} (in the loop package) and {@link Triage} build their tables
 * from it.
 *
 * <p>The AI is told fewer: {@code OrderWord} (in the loop package) holds the four of these it shares with the owner,
 * and {@code NO_CHANGE}.
 * It is not widened to this list, because that would change what the AI is told.
 */
public enum TypedWord {
    FOLLOW("follow", "the order is set: done"),
    HOLD("hold", "the order is set: done"),
    GATHER("gather", "taken on: started, or starts after the unit in hand"),
    RESUME("resume", "taken on: resumed, busy, or waiting out of range"),
    CRAFT("craft", "the errand is taken on"),
    SMELT("smelt", "the errand is taken on"),
    DROP("drop", "at least one waiting job is forgotten"),
    COME("come", "it finds ground and the companion is brought; or it brings back one who had left by themselves, then"
            + " also dead or with no ground");

    private final String wire;
    private final String raisesTheVersionWhen;

    TypedWord(String wire, String raisesTheVersionWhen) {
        this.wire = wire;
        this.raisesTheVersionWhen = raisesTheVersionWhen;
    }

    /** The word as the owner types it. */
    public String wire() {
        return wire;
    }

    /** When this word raises the companion's version (see {@code TypedWords.RAISE_THE_VERSION_WHEN}). */
    public String raisesTheVersionWhen() {
        return raisesTheVersionWhen;
    }

    /** The typed word whose text is exactly {@code word}, with the letter case as typed; empty for any other text. */
    public static Optional<TypedWord> of(String word) {
        return Arrays.stream(values()).filter(known -> known.wire.equals(word)).findFirst();
    }
}
