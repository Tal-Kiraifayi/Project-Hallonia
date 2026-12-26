package dev.hallonia.spike.core;

import java.util.function.IntSupplier;

/**
 * One turn a tick for the scan of the beds' range, whichever companion asks first: a scan looks at up to 14,105
 * positions, and several companions choosing on one tick would do that many times over. One for the whole server, as the
 * beds are ({@link BedMarks}). Asked on the server thread only.
 *
 * <p>The tick is the server's own, one for all worlds, which never stands still while companions are ticked. A world's
 * time is not: with its daylight stopped the second companion would wait for ever, and worlds whose times differ would
 * each have a turn on one tick.
 */
public final class SearchTurns {
    private final IntSupplier serverTick;
    private int lastTurn;
    private int taken;

    /** {@code serverTick} answers with the number of the server's tick now. */
    public SearchTurns(IntSupplier serverTick) {
        this.serverTick = serverTick;
    }

    /** True, and the turn is taken, if no one has had it on this tick; false for the others on the same tick. */
    public boolean take() {
        int now = serverTick.getAsInt();
        if (taken > 0 && now == lastTurn) {
            return false;
        }
        lastTurn = now;
        taken++;
        return true;
    }

    /** How many turns were taken, for the checks. */
    public int taken() {
        return taken;
    }
}
