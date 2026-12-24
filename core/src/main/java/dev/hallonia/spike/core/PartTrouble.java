package dev.hallonia.spike.core;

/**
 * How many tries in a row a part of the companion's work has thrown. {@link #threw} counts one throw and answers
 * true on the throw that reaches the limit, and then starts again from zero; {@link #ranClean} and {@link #forget}
 * set the count to zero. A tick in which the part was not tried calls none of them, so it changes nothing: an
 * errand that waits during a meal keeps its count. One is kept for one part, and forgotten whenever what it counts
 * is replaced.
 *
 * <p>No game types, so it can move into the core as it is.
 */
public final class PartTrouble {
    /**
     * How many tries in a row an errand may throw before it is stopped for good: 5 seconds at 20 ticks a second. A
     * starting value, Proposed.
     */
    public static final int ERRAND_TRIES = 100;

    private final int limit;
    private int inARow;

    public PartTrouble(int limit) {
        if (limit < 1) {
            throw new IllegalArgumentException("the limit is at least 1: " + limit);
        }
        this.limit = limit;
    }

    /** Counts one throw. True on the throw that reaches the limit; the count then starts again from zero. */
    public boolean threw() {
        inARow++;
        if (inARow >= limit) {
            inARow = 0;
            return true;
        }
        return false;
    }

    /** The part ran without throwing: the count starts again. */
    public void ranClean() {
        inARow = 0;
    }

    /** What was counted is no longer the part in hand: the count starts again. */
    public void forget() {
        inARow = 0;
    }
}
