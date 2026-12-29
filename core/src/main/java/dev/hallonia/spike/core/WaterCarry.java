package dev.hallonia.spike.core;

/**
 * Makes good what the game takes from a sprinting body in water. The game slows a body by its walking share (0.8)
 * after each tick in water; a sprinting player keeps {@code K}, 0.9 for a bare one. The walker sets the body's speed
 * between two of its ticks, so it can lift the speed the tick left to what a sprinting player has.
 *
 * <p>The rule. With {@code s} the horizontal speed the walker itself set at the last ask, {@code v} the speed now and
 * {@code r} the sprint's keep over the walk's: the new speed is {@code max(v, min(v r, K s))}, its direction as it
 * was. Still water: {@code v} is 0.8 s, so it is 0.9 s, a player's, exactly. A tick that kept more than K s (an air
 * tick, 0.91; Dolphin's Grace, 0.96; a knock) is left as the game made it. A body a wall
 * stopped is made good by {@code r} at most, and never above K s. A body the server did not tick has {@code v = s},
 * which is above K s: nothing happens.
 *
 * <p>What the bound cannot see, and so is a condition: a tick that began on land kept the ground's 0.546 or so, below
 * K s, so the water has to have been read at the last ask too; the tick has to be read in water now (a dry read is
 * an air tick); both asks have to be at a sprint (after a walk, the tick before kept the walk's 0.8 as a player's
 * would). One instance belongs to one body. Nothing here knows a game class.
 *
 * <p>Not exact: a current's push, added before the move, is made good only up to K s; a knock between the tick and
 * the ask is left as it is; a wall in the air is made good by {@code r} of what it left (it never adds more than
 * 12.5 percent of that). For one tick it can give up to 12.5 percent more than a player would keep, never above K s: one
 * dry tick on the ground between two wet readings, an air tick against a current, Depth Strider as the body leaves the
 * ground, and the first walk after ticks without one, when s is an old speed. Accepted (HAL-OBS-4).
 */
public final class WaterCarry {
    private double speedSet;
    private Gait gaitSet = Gait.WALKING;
    private boolean inWaterSet;

    /** The factor for the horizontal speed the tick left: 1 when nothing is made good. */
    public double factor(double speedNow, Gait gait, boolean inWater, double sprintKeep, double carry) {
        boolean sprintedInWater = gait == Gait.SPRINTING && gaitSet == Gait.SPRINTING && inWater && inWaterSet;
        if (!sprintedInWater || speedNow <= 0.0) {
            return 1.0;
        }
        return Math.max(speedNow, Math.min(speedNow * carry, sprintKeep * speedSet)) / speedNow;
    }

    /** Remembers the horizontal speed the walker left the body at, once the push is added, and how it was read. */
    public void remember(double speedSet, Gait gait, boolean inWater) {
        this.speedSet = speedSet;
        this.gaitSet = gait;
        this.inWaterSet = inWater;
    }
}
