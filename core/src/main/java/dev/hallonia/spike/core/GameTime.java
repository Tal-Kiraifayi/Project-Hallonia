package dev.hallonia.spike.core;

/** How the game counts time. */
public final class GameTime {
    /** The game runs 20 ticks a second: vanilla {@code SharedConstants.TICKS_PER_SECOND}. */
    public static final int TICKS_PER_SECOND = 20;

    /** Whole seconds in this many ticks, rounded up: 100 ticks are 5 seconds, 81 are 5, 80 are 4. */
    public static int secondsRoundedUp(int ticks) {
        return (ticks + TICKS_PER_SECOND - 1) / TICKS_PER_SECOND;
    }

    private GameTime() {
    }
}
