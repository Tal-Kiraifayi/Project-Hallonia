package dev.hallonia.spike.core;

/**
 * How soon a companion's next body is made after a suspect loss: a body found gone with its chunk on a tick when the
 * ground reads that chunk loaded, which a real unload almost never gives, and a platform that keeps reading a live body
 * as gone gives every tick (decision 10, the owner, 2026-12-21: "1.B"). The first {@value #REMADE_AT_ONCE} suspect
 * losses in a row are remade at once, as before; from the next one the next body waits, first
 * {@value #FIRST_WAIT_TICKS} ticks, twice as long after each further suspect loss, up to {@value #LONGEST_WAIT_TICKS},
 * an exponential back-off as {@link SearchBackoff}'s. It never stops: the next body is always tried once its wait is
 * over.
 *
 * <p>A body the world refuses as it is made ({@link #refused}) waits by the same steps, from the first refusal on: it
 * never stood, so there is nothing to put back at once. It is no suspect loss and is not counted as one.
 *
 * <p>A run of suspect losses or refusals ends, the count to 0 and the wait back to none, when a live body has stayed
 * {@value #STAYED_TICKS} ticks, or by {@link #startOver}: a real loss, the companion's death, or a try that finds the
 * chunk not loaded. A new presence (a join, {@code /companion fresh}, a restart) starts with none: the count is held in
 * memory only. Every number is an estimate kept by the owner (decision 10, "Keep all").
 */
public final class RemakeBackoff {
    /** Suspect losses in a row remade at once: above the longest misread seen, 15 ticks (HAL-DEF-15). Estimate. */
    public static final int REMADE_AT_ONCE = 16;
    /** The first wait, in ticks (1 second): the arrival's own retry ({@link Arrival#RETRY_TICKS}). Estimate. */
    public static final int FIRST_WAIT_TICKS = Arrival.RETRY_TICKS;
    /** The longest wait, in ticks (20 seconds): the way search's longest ({@link SearchBackoff}). Estimate. */
    public static final int LONGEST_WAIT_TICKS = SearchBackoff.LONGEST_WAIT_TICKS;
    /** Ticks a live body stays in the world that end a run of suspect losses (5 seconds). Estimate. */
    public static final int STAYED_TICKS = 100;

    /** Suspect losses in this run; 0 outside a run. */
    private int suspectLosses;
    /** The wait set at the last suspect loss or refusal of this run; 0 while the run is not slowed. */
    private int waitTicks;
    /** Ticks still to wait before the next body is tried. */
    private int ticksToWait;
    /** Ticks in a row a live body has been found in the world in this run. */
    private int ticksStayed;
    /** Whether its owner has been told in this run that it is too far away. */
    private boolean toldTooFarAway;

    /**
     * A body was found gone with its chunk while that chunk reads loaded: counted, and from the
     * {@value #REMADE_AT_ONCE}th on, the next body waits. True on the one loss of a run that first slows it, when the
     * presence says so.
     */
    public boolean suspectLoss() {
        suspectLosses++;
        ticksStayed = 0;
        if (suspectLosses <= REMADE_AT_ONCE) {
            return false;
        }
        lengthenTheWait();
        ticksToWait = waitTicks;
        return suspectLosses == REMADE_AT_ONCE + 1;
    }

    /**
     * The world refused a new body as it was made: the next one waits, from the first refusal on. Refused on tick T
     * with a wait of W, the next body is tried on tick T + W, as {@link #mayTry} has been asked on tick T already.
     */
    public void refused() {
        ticksStayed = 0;
        lengthenTheWait();
        ticksToWait = waitTicks - 1;
    }

    private void lengthenTheWait() {
        waitTicks = waitTicks == 0 ? FIRST_WAIT_TICKS : Math.min(waitTicks * 2, LONGEST_WAIT_TICKS);
    }

    /**
     * Ask on each tick with no body, before a body is tried: false while the wait lasts, true once it is over. A loss
     * found on tick T with a wait of W lets the next body be tried on tick T + W.
     */
    public boolean mayTry() {
        if (ticksToWait > 0) {
            ticksToWait--;
            return false;
        }
        return true;
    }

    /**
     * Ask on each tick a live body is found in the world. On the {@value #STAYED_TICKS}th such tick in a row of a run,
     * the run ends; true then if suspect losses had slowed it, when the presence says the body stays again. False
     * outside a run, and at the end of one that only refusals slowed: its "body spawned" has said it all.
     */
    public boolean stayedATick() {
        if (!inARun()) {
            return false;
        }
        ticksStayed++;
        if (ticksStayed < STAYED_TICKS) {
            return false;
        }
        boolean wasSlowed = suspectLosses > REMADE_AT_ONCE;
        startOver();
        return wasSlowed;
    }

    /**
     * Ask when its owner would be told it is too far away: true outside a run; in a run, true once (decision 10,
     * question 2, the owner, 2026-12-21: "2 yes").
     */
    public boolean mayTellTooFarAway() {
        if (!inARun()) {
            return true;
        }
        if (toldTooFarAway) {
            return false;
        }
        toldTooFarAway = true;
        return true;
    }

    /** The run ends with nothing said: a real loss, the companion's death, or a try that finds the chunk not loaded. */
    public void startOver() {
        suspectLosses = 0;
        waitTicks = 0;
        ticksToWait = 0;
        ticksStayed = 0;
        toldTooFarAway = false;
    }

    /** True from a suspect loss or a refusal until the run ends. */
    public boolean inARun() {
        return suspectLosses > 0 || waitTicks > 0;
    }

    /** The wait last set in this run, in ticks; 0 while the run is not slowed or there is none. */
    public int waitTicks() {
        return waitTicks;
    }
}
