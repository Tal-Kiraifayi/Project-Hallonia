package dev.hallonia.spike.core;

/**
 * How long a body that has found no way waits before it searches again: a search that finds nothing is not
 * repeated at once, and the wait doubles after each one in a row, as an exponential back-off does, so that an
 * owner out of reach for a long while (hovering, across a river) does not cost a full search every two seconds.
 * The wait goes back to the first when its leader has moved, since the answer may have changed, or when a search
 * has found a way.
 */
public final class SearchBackoff {
    /** Hallonia's own: the wait after a first search that finds no way, in ticks (2 seconds). */
    public static final int FIRST_WAIT_TICKS = 40;
    /** Hallonia's own: the longest wait, in ticks (20 seconds). */
    public static final int LONGEST_WAIT_TICKS = 400;

    private int waitTicks = FIRST_WAIT_TICKS;
    private boolean foundNothingLastTime;

    /** Ticks to wait after the last search before the next one. */
    public int waitTicks() {
        return waitTicks;
    }

    /** A search found no way: the next wait is twice the last, up to the longest. The first is the first wait. */
    public void foundNothing() {
        waitTicks = foundNothingLastTime ? Math.min(waitTicks * 2, LONGEST_WAIT_TICKS) : FIRST_WAIT_TICKS;
        foundNothingLastTime = true;
    }

    /** A search found a way, or its leader has moved: back to the first wait. */
    public void startOver() {
        waitTicks = FIRST_WAIT_TICKS;
        foundNothingLastTime = false;
    }
}
