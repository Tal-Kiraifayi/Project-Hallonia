package dev.hallonia.spike.core;

import java.util.Optional;

/**
 * The last cell a body's middle was in where it could stand: where it goes back to, one leg and no search, when its
 * middle has got into a cell it cannot stand in, so that its next search starts where a body can stand (issue 10 in
 * the body test plan). A body that is put somewhere, not walked there, forgets it: the cell is from before.
 */
public final class LastStanding {
    /**
     * Hallonia's own: moved further than this across, in blocks, between two looks, the body was put there. Walking
     * or sprinting it moves under 0.3 blocks a tick (0.281 at most, measured by the long-walk checks).
     */
    public static final double PUT_THERE = 1.0;

    private Cell cell;
    private boolean looked;
    private double lastX;
    private double lastZ;

    /** Where its middle is now, across; looked at every tick. Moved more than {@link #PUT_THERE} since the last look, it forgets. */
    public void at(double x, double z) {
        if (looked && Math.hypot(x - lastX, z - lastZ) > PUT_THERE) {
            cell = null;
        }
        looked = true;
        lastX = x;
        lastZ = z;
    }

    /** Its middle is in this cell, and it can stand there. */
    public void standsIn(Cell standing) {
        cell = standing;
    }

    /** The last cell its middle stood in since it was last put anywhere; empty if none. */
    public Optional<Cell> cell() {
        return Optional.ofNullable(cell);
    }
}
