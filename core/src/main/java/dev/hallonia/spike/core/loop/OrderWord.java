package dev.hallonia.spike.core.loop;

import java.util.Arrays;
import java.util.Optional;

/**
 * The AI's order words for the proof (Epic 0 design, open point b, decision 9): the four typed words it shares with the
 * owner, and {@code NO_CHANGE}. Every other word is outside the list, the demo's other typed words included.
 */
public enum OrderWord {
    FOLLOW("follow"), HOLD("hold"), GATHER("gather"), RESUME("resume"), NO_CHANGE("NO_CHANGE");

    private final String wire;

    OrderWord(String wire) {
        this.wire = wire;
    }

    /** The word as the contract writes it. */
    public String wire() {
        return wire;
    }

    /**
     * The order word {@code word} names, compared without regard to letter case, as a typed command's are (loop contract,
     * section 3). Empty for anything that is not one of the five, a value that is not text included (open point c).
     */
    public static Optional<OrderWord> of(Object word) {
        return word instanceof String text
                ? Arrays.stream(values()).filter(known -> known.wire.equalsIgnoreCase(text)).findFirst()
                : Optional.empty();
    }
}
