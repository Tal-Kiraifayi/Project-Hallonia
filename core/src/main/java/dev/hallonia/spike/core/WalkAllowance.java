package dev.hallonia.spike.core;

/**
 * How long a companion may walk to one place before it gives up. Only a tick in which its body aged counts as walking:
 * a body the server does not tick cannot move, however often it is asked to ({@link OnePushPerAge}). Ticks without
 * ageing have a limit of their own, so that an errand whose body is never ticked still ends. Ask {@link #count} once a
 * tick of the walk. Nothing here knows a game class.
 */
public final class WalkAllowance {
    /** Hallonia's own number: a minute without a tick of the body, after which the walk is given up all the same. */
    public static final int MOST_TICKS_HELD = 60 * GameTime.TICKS_PER_SECOND;

    private final int mostTicksWalked;
    private int walked;
    private int held;
    private boolean counted;
    private int ageAtLastCount;

    public WalkAllowance(int mostTicksWalked) {
        this.mostTicksWalked = mostTicksWalked;
    }

    /** One tick of the walk, with the body's age now. The first one counts as walked, as the first push is made. */
    public void count(int ageInTicks) {
        if (counted && ageInTicks == ageAtLastCount) {
            held++;
        } else {
            walked++;
        }
        counted = true;
        ageAtLastCount = ageInTicks;
    }

    /** True once it has walked, or been held without a tick of its body, for longer than it may. */
    public boolean isSpent() {
        return walked > mostTicksWalked || held > MOST_TICKS_HELD;
    }

    /** A fresh allowance: on arrival, for a new start of the walk, or after headway. */
    public void restart() {
        walked = 0;
        held = 0;
    }
}
