package dev.hallonia.spike.core;

/**
 * When a companion that keeps failing to eat stops trying for a while, and when its owner is told. {@link #mayTry}
 * is asked on each tick the meal is asked for; {@link #threw} counts one throw ({@link PartTrouble}); {@link #eaten}
 * is called when a meal was eaten to its end, and only then does the count start again: a tick with nothing to eat,
 * or one that put a piece back, does not, because a start that throws and a give-back that works can alternate. On
 * the throw that reaches {@link #MEAL_TRIES} the answer is to rest, and the next {@link #MEAL_REST_TICKS} asks of
 * {@link #mayTry} are no. The owner is told at the first rest and not again until a meal has been eaten. One is kept
 * for one companion's meal, not for a body.
 *
 * <p>No game types.
 */
public final class MealTrouble {
    /**
     * How many tries may throw with no meal eaten between them before the meal rests: 5 seconds at 20 ticks a second if
     * every tick throws, 10 if each throw is followed by a tick that puts the piece back. Proposed.
     */
    public static final int MEAL_TRIES = 100;
    /** How many asks a resting meal lets by before it is tried again: a minute at 20 ticks a second. Proposed. */
    public static final int MEAL_REST_TICKS = 1200;

    /** What a throw means for the meal. */
    public enum Answer {
        /** Under the limit: the next ask is tried as usual. */
        GO_ON,
        /** The limit is reached: the meal rests. The owner was told already for this trouble. */
        REST,
        /** The limit is reached for the first time since a meal was eaten: the meal rests and the owner is told. */
        REST_AND_TELL
    }

    private final PartTrouble trouble;
    private final int restTicks;
    private int restLeft;
    private boolean told;

    public MealTrouble() {
        this(MEAL_TRIES, MEAL_REST_TICKS);
    }

    /** For tests, with a smaller limit and rest. */
    public MealTrouble(int tries, int restTicks) {
        if (restTicks < 1) {
            throw new IllegalArgumentException("the rest is at least 1 tick: " + restTicks);
        }
        this.trouble = new PartTrouble(tries);
        this.restTicks = restTicks;
    }

    /** Asked on each tick the meal is asked for. False while the meal rests; each such ask uses up one tick of it. */
    public boolean mayTry() {
        if (restLeft > 0) {
            restLeft--;
            return false;
        }
        return true;
    }

    /** One try threw. */
    public Answer threw() {
        if (!trouble.threw()) {
            return Answer.GO_ON;
        }
        restLeft = restTicks;
        if (told) {
            return Answer.REST;
        }
        told = true;
        return Answer.REST_AND_TELL;
    }

    /** A meal was eaten to its end: the count starts again and the owner is told again of the next trouble. */
    public void eaten() {
        trouble.ranClean();
        told = false;
    }
}
