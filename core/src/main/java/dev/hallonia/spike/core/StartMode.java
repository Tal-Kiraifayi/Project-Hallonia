package dev.hallonia.spike.core;

import java.util.Optional;

/**
 * The two ways the game's adapter starts companions for the players of a server (docs/design/normal-start.md). The
 * companions are the same in both; the demo also prepares the server for a tester.
 */
public enum StartMode {
    /**
     * A server somebody plays on: neither the start nor a join sets a difficulty or gives a right. The start does take
     * back the rights a demo recorded and left, and clears away Hallonia's own tagged bodies and bed marks.
     */
    NORMAL,
    /**
     * One of the project's own test servers: every world is made peaceful, a joining player is made an operator on a
     * server that listens on its own machine only, and the test words are everyone's ({@link TestWords}).
     */
    DEMO;

    private static final String DEMO_FLAG = "demo";

    /**
     * @param asked what the start flag was given; null for no flag
     * @return empty for a value that names no way to start: then nothing starts, so that a slip of the keyboard never
     *     does more than was asked
     */
    public static Optional<StartMode> of(String asked) {
        if (asked == null) {
            return Optional.of(NORMAL);
        }
        return DEMO_FLAG.equals(asked) ? Optional.of(DEMO) : Optional.empty();
    }
}
