package dev.hallonia.spike.core;

/**
 * One turn a tick for the scan of the beds' range, whichever companion asks first: a scan reads about 14,100 blocks,
 * and several companions choosing on one tick would read that many times over. One for the whole server, as the beds
 * are ({@link BedMarks}). Asked on the server thread only.
 */
public final class SearchTurns {
    private long lastTurn = Long.MIN_VALUE;
    private int taken;

    /** True, and the turn is taken, if no one has had it at this tick; false for the others at the same tick. */
    public boolean take(long tick) {
        if (taken > 0 && tick == lastTurn) {
            return false;
        }
        lastTurn = tick;
        taken++;
        return true;
    }

    /** How many turns were taken, for the checks. */
    public int taken() {
        return taken;
    }
}
