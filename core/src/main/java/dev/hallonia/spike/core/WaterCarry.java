package dev.hallonia.spike.core;

/**
 * When a sprinting body's kept speed is scaled up to a sprinting player's. The game slows a body in water by its
 * walking share (0.8) after each tick; a sprinting player keeps 0.9. Walking the body adds the push to its velocity
 * between two of its ticks, so the speed it kept is scaled by the carry (0.9 over 0.8) first, and then the push is
 * added: the speed before the next move is the player's {@code 0.9 w + push}, equal, not near.
 *
 * <p>It scales only when the body was ticked once since the last ask (age one higher: a body the server holds, or
 * a second ask in one tick, has no slowdown to make good and is never scaled again), at a sprint both times and in
 * water now. One instance belongs to one body. Nothing here knows a game class.
 *
 * <p>Not exact where something else changes the speed between a tick and the ask (a knockback, a plugin's push):
 * that part is scaled too, once. And a body that leaves the water is scaled once more by the game's own view of that
 * tick, which the caller reads one tick late.
 */
public final class WaterCarry {
    private boolean asked;
    private int ageAtLastAsk;
    private Gait gaitAtLastAsk = Gait.WALKING;

    /** The factor for the speed the body kept: the carry, or 1. Ask once a push, with the body's age. */
    public double factorAt(int ageInTicks, Gait gait, boolean inWater, double carry) {
        if (asked && ageInTicks == ageAtLastAsk) {
            return 1.0;
        }
        boolean scaled = asked && ageInTicks == ageAtLastAsk + 1
                && gait == Gait.SPRINTING && gaitAtLastAsk == Gait.SPRINTING && inWater;
        asked = true;
        ageAtLastAsk = ageInTicks;
        gaitAtLastAsk = gait;
        return scaled ? carry : 1.0;
    }
}
