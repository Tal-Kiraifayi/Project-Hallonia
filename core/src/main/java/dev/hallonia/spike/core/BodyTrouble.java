package dev.hallonia.spike.core;

/**
 * When a companion whose tick keeps failing outside its errand and its meal is given a new body where it stands, then
 * a replacement companion, and when that is only logged. {@link #threw} counts a tick in which a part of the
 * companion's tick threw, outside the errand and the meal, which have their own limits ({@link PartTrouble},
 * {@link MealTrouble}); {@link #ranClean} counts a tick in which none did.
 * A tick with no body, or a dead one, calls neither. Rules:
 *
 * <ul>
 *   <li>Throws under {@link #BODY_TRIES} in a row answer {@link Answer#NOTHING}.
 *   <li>The throw that reaches {@link #BODY_TRIES} in a row, the first time in this trouble, answers
 *       {@link Answer#RESET}, and the count starts again from zero.
 *   <li>The second time in the same trouble it answers {@link Answer#REPLACE}, and the count starts again.
 *   <li>The third time it answers {@link Answer#STILL_THROWING}, once; any later one answers {@link Answer#NOTHING}.
 *   <li>A clean tick starts the count of throws in a row again; it does not end the trouble.
 *   <li>{@link #CLEAN_TICKS} clean ticks in a row end the trouble: the next throw to reach the limit answers
 *       {@link Answer#RESET} again. A throw breaks the run of clean ticks.
 *   <li>{@link #startOver} forgets the count and the trouble, for a death.
 * </ul>
 *
 * One is kept for one companion, not for a body: a new body does not end the trouble, and a replacement companion goes
 * on with the same one, so that the ladder is climbed once and there is no loop of replacements.
 *
 * <p>No game types.
 */
public final class BodyTrouble {
    /**
     * How many ticks in a row may throw outside the errand and the meal before the companion is given a new body: 5
     * seconds at 20 ticks a second. Proposed.
     */
    public static final int BODY_TRIES = 100;
    /** How many clean ticks in a row end a trouble: a minute at 20 ticks a second. Proposed. */
    public static final int CLEAN_TICKS = 1200;

    /** What a throw means for the body. */
    public enum Answer {
        /** Nothing is done: under the limit, or this trouble has been dealt with already. */
        NOTHING,
        /** The limit is reached for the first time in this trouble: the companion is given a new body. */
        RESET,
        /** The limit is reached for the second time in this trouble: a replacement companion takes its place. */
        REPLACE,
        /** The limit is reached for the third time in this trouble: it is logged, once, and nothing else. */
        STILL_THROWING
    }

    private final PartTrouble count;
    private final int cleanTicks;
    private int cleanInARow;
    /** How many times the limit was reached in this trouble. */
    private int limitsReached;

    public BodyTrouble() {
        this(BODY_TRIES, CLEAN_TICKS);
    }

    /** For tests, with a smaller limit and run of clean ticks. */
    public BodyTrouble(int tries, int cleanTicks) {
        if (cleanTicks < 1) {
            throw new IllegalArgumentException("the clean ticks are at least 1: " + cleanTicks);
        }
        this.count = new PartTrouble(tries);
        this.cleanTicks = cleanTicks;
    }

    /** A tick in which a counted part threw. */
    public Answer threw() {
        cleanInARow = 0;
        if (!count.threw()) {
            return Answer.NOTHING;
        }
        limitsReached++;
        return switch (limitsReached) {
            case 1 -> Answer.RESET;
            case 2 -> Answer.REPLACE;
            case 3 -> Answer.STILL_THROWING;
            default -> Answer.NOTHING;
        };
    }

    /** A tick in which no counted part threw: the count of throws starts again, and enough in a row end the trouble. */
    public void ranClean() {
        count.ranClean();
        cleanInARow++;
        if (cleanInARow >= cleanTicks) {
            startOver();
        }
    }

    /** The companion died: the count and the trouble are forgotten. */
    public void startOver() {
        count.forget();
        cleanInARow = 0;
        limitsReached = 0;
    }
}
