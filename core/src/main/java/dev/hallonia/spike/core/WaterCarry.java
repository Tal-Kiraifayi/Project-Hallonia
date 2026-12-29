package dev.hallonia.spike.core;

/**
 * When a sprinting body's kept speed is scaled up to a sprinting player's. The game slows a body in water by its
 * walking share (0.8) after each tick; a sprinting player keeps 0.9. Walking the body adds the push to its velocity
 * between two of its ticks, so the speed it kept is scaled by the carry (0.9 over 0.8) first, and then the push is
 * added: the speed before the next move is the player's {@code 0.9 w + push}, equal, not near.
 *
 * <p>It scales only when the body was ticked once since the last ask (age one higher: a body the server holds, or
 * a second ask in one tick, has no slowdown to make good and is never scaled again), at a sprint both times and in
 * water both times. One instance belongs to one body. Nothing here knows a game class.
 *
 * <p>Why in water at the last ask too: the game decides at the start of a tick which way it travels, but
 * {@code LivingEntity.checkFallDamage}, inside the move, refreshes the water state of a body that was not in water.
 * A body that falls in water is read as in water right after a tick that kept the air's 0.91, not the water's 0.8;
 * scaling that tick's speed by 1.125 would be a gain (0.91 times 1.125 is 1.02). A tick that began in water is one
 * that began after an ask that read water, so that is the test.
 *
 * <p>What is left: not exact where something else changes the speed between a tick and the ask (a knockback, a
 * plugin's push): that part is scaled too, once. On the ask after a body left the water, the push is the water's
 * 0.02, not the air's 0.026, because the body is read as in water one tick late: the body is short of a player by
 * that 0.006 once, and about 4 percent short at the worst for a body that bobs.
 */
public final class WaterCarry {
    private boolean asked;
    private int ageAtLastAsk;
    private Gait gaitAtLastAsk = Gait.WALKING;
    private boolean inWaterAtLastAsk;

    /** The factor for the speed the body kept: the carry, or 1. Ask once a push, with the body's age. */
    public double factorAt(int ageInTicks, Gait gait, boolean inWater, double carry) {
        if (asked && ageInTicks == ageAtLastAsk) {
            return 1.0;
        }
        boolean scaled = asked && ageInTicks == ageAtLastAsk + 1
                && gait == Gait.SPRINTING && gaitAtLastAsk == Gait.SPRINTING && inWater && inWaterAtLastAsk;
        asked = true;
        ageAtLastAsk = ageInTicks;
        gaitAtLastAsk = gait;
        inWaterAtLastAsk = inWater;
        return scaled ? carry : 1.0;
    }
}
