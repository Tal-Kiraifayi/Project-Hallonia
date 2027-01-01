package dev.hallonia.spike;

import dev.hallonia.spike.core.Gait;
import dev.hallonia.spike.core.GaitPhysics;
import dev.hallonia.spike.core.WaterCarry;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.decoration.Mannequin;
import net.minecraft.world.phys.Vec3;

/**
 * Walks a mannequin by the game's own movement input: the game's travel() works out the push and the braking on every
 * floor. It is the twin of the Paper plugin's Walker, which has to work them out itself.
 *
 * <p>Sprinting is walked as a sprinting player moves (issue 195), by the same core rules as on Paper: what the game
 * gives only a body that is marked as sprinting, or only a player, is added to the velocity between two of the body's
 * ticks. In the air that is the rest of the push ({@link GaitPhysics#airPushTheGameLeavesOut}), not in lava, where a
 * sprinting player has the walk's. In water the speed the game kept at its walking 0.8 is lifted to a sprinting
 * player's 0.9 ({@link WaterCarry}).
 *
 * @platform.neoforge walk: The forward input (zza) and setSpeed, read by the game in the body's next tick, whose
 *     travel() walks it. The game keeps the input, 0.98 of it a tick, until it is written again, so it is let go
 *     ({@link #stop}) before each of the companion's ticks. On land tested headless by the follow_ checks (GitHub run
 *     53068089224) while the walk wrote these two only, and again with the velocity written as well (below), which a
 *     walk leaves as it is (GitHub run 53073703827). The pace in water and in the air: Tested headless by the two
 *     sprint_ checks (GitHub run 53073703827).
 * @platform.neoforge sprint-like-a-player: The velocity between two ticks, by the core's rules, as on Paper.
 *     Mannequin#setSprinting(true) would have the game keep 0.9 in water, but it also adds 0.2 to the speed of each
 *     jump, takes the sinking in water away, marks the body as swimming and draws a sprinter's dust (26.3 source),
 *     none of which the companion does on Paper; and it gives no 0.026 in the air, which only Player#getFlyingSpeed
 *     has. Tested headless: the two sprint_ checks
 *     (GitHub run 53073703827, 5 of 5); nothing is said of what a player would see.
 */
final class InputWalker {
    /** The movement speed of a walking player and of a sprinting one. */
    private static final float WALK_SPEED = 0.1F;
    private static final float SPRINT_SPEED = 0.13F;
    /** The share of a full input the game takes each tick (LivingEntity#applyInput). */
    private static final double INPUT_DAMPING = 0.98;

    private final Mannequin mannequin;
    private final WaterCarry waterCarry = new WaterCarry();

    /** One walker belongs to one body: it remembers the speed it left the body at. */
    InputWalker(Mannequin mannequin) {
        this.mannequin = mannequin;
    }

    /** One tick of walking straight ahead in the direction of {@code yaw}, which the body already faces. */
    void step(float yaw, Gait gait) {
        mannequin.setYBodyRot(yaw);
        mannequin.setSpeed(gait == Gait.SPRINTING ? SPRINT_SPEED : WALK_SPEED);
        mannequin.zza = 1.0F;
        addWhatTheGameLeavesOut(yaw, gait);
    }

    /** Nothing walks it from now on; the game's friction does the braking. */
    void stop() {
        mannequin.zza = 0.0F;
    }

    /** A walk is left as the game made it: the factor is 1 and nothing is added. */
    private void addWhatTheGameLeavesOut(float yaw, Gait gait) {
        boolean inWater = mannequin.isInWater();
        Vec3 velocity = mannequin.getDeltaMovement();
        double keep = madeGood(velocity, gait, inWater);
        double push = isInTheAir(inWater) ? GaitPhysics.airPushTheGameLeavesOut(gait) * INPUT_DAMPING : 0.0;
        double aheadX = -Math.sin(Math.toRadians(yaw));
        double aheadZ = Math.cos(Math.toRadians(yaw));
        double x = velocity.x * keep + aheadX * push;
        double z = velocity.z * keep + aheadZ * push;
        mannequin.setDeltaMovement(x, velocity.y, z);
        // The speed the body moves at next: in water the game adds its own push first. Out of it, it is not read.
        double waterPush = GaitPhysics.FLUID_PUSH * INPUT_DAMPING;
        waterCarry.remember(Math.hypot(x + aheadX * waterPush, z + aheadZ * waterPush), gait, inWater);
    }

    private boolean isInTheAir(boolean inWater) {
        return !inWater && !mannequin.onGround() && !mannequin.isInLava();
    }

    /** The factor that makes good the water's walking slowdown of what the last tick left (see {@link WaterCarry}). */
    private double madeGood(Vec3 velocity, Gait gait, boolean inWater) {
        double efficiency = mannequin.getAttributeValue(Attributes.WATER_MOVEMENT_EFFICIENCY);
        boolean onGround = mannequin.onGround();
        boolean grace = mannequin.hasEffect(MobEffects.DOLPHINS_GRACE);
        return waterCarry.factor(Math.hypot(velocity.x, velocity.z), gait, inWater,
                GaitPhysics.waterKeep(Gait.SPRINTING, efficiency, onGround, grace),
                GaitPhysics.waterCarry(efficiency, onGround, grace));
    }
}
