package dev.hallonia.spike.core;

import java.util.Optional;

/**
 * The last cell a body's middle was in where it could stand: where it goes back to, one leg and no search, when its
 * middle has got into a cell it cannot stand in, so that its next search starts where a body can stand (issue 10 in
 * the body test plan). A body that is put somewhere, not walked there, forgets it: the cell is from before. It is
 * told so ({@link #put}); a body moved further across between two looks than it can walk is taken to have been put.
 */
public final class LastStanding {
    /**
     * Hallonia's own: moved further than this across, in blocks, between two looks, the body was put there. Walking
     * or sprinting it moves under 0.3 blocks a tick in ordinary conditions (0.283 at most: a sprint in the air; 0.281
     * on the ground, measured by the long-walk checks). With Dolphin's Grace in still water it settles at 0.49 and,
     * with a current of 0.014 a tick on top, at (0.0196 + 0.014) / 0.04 = 0.84: still under this 1.0.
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

    /**
     * It was put somewhere, not walked there: it forgets, wherever that is. Across, {@link #at} tells a placement
     * only by its distance; put on another floor over the same spot (onto a bed, up to two floors from where it
     * stood), only this tells it.
     */
    public void put() {
        cell = null;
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
