package dev.hallonia.spike.paper.world;

import dev.hallonia.spike.core.Gait;
import dev.hallonia.spike.core.GaitPhysics;
import dev.hallonia.spike.core.WaterCarry;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.block.Block;
import org.bukkit.entity.Mannequin;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;

/**
 * The only public way to walk a mannequin on Paper: turn it, then add to its velocity each tick by what
 * vanilla's travel() would add for a full forward input (water, ground friction or air).
 *
 * <p>Sprinting is walked as a sprinting player moves (issue 195): a bigger push in the air (not in lava, where the
 * game gives a sprinting player the 0.02 of a walk), and in water the speed the game kept at its walking 0.8 is lifted
 * to a sprinting player's 0.9 before the push ({@link WaterCarry}).
 *
 * @platform.paper sprint-like-a-player: The API cannot mark a mannequin as sprinting (only Player#setSprinting), and
 *     the game takes its sprinting numbers only for a body that is. So the plugin adds the air push of a sprint
 *     itself, and in water lifts the horizontal speed the body kept to at most 0.9 of the speed the walker set at the
 *     last walk (the keep from the attribute for water movement efficiency, and Dolphin's Grace) before adding the
 *     push. Tested by the sprint_ checks (server run 188 (GitHub run 53145179547 at 45427a29), five of five passes); not seen in play.
 * @platform.paper walk: The API can read the movement input but not set it, so the body is walked by adding
 *     to its velocity each tick, using the game's own acceleration rule. Tested: same distances as NeoForge.
 */
public final class Walker {
    /** The movement speed of a walking player. */
    public static final float WALK_SPEED = 0.1F;
    /** The movement speed of a sprinting player. */
    static final float SPRINT_SPEED = 0.13F;

    private static final double INPUT_DAMPING = 0.98;
    private static final float GROUND_FACTOR = 0.21600002F;

    private final Mannequin mannequin;
    private final WaterCarry waterCarry = new WaterCarry();

    /** One walker belongs to one body: it remembers the speed it set at the last walk. */
    public Walker(Mannequin mannequin) {
        this.mannequin = mannequin;
    }

    /** The movement speed of a walking or sprinting player. */
    static float speedOf(Gait gait) {
        return gait == Gait.SPRINTING ? SPRINT_SPEED : WALK_SPEED;
    }

    /** One tick of walking straight ahead in the direction of {@code yaw} (Minecraft degrees: 0 is +Z, -90 is +X). */
    public void step(float yaw, Gait gait) {
        mannequin.setBodyYaw(yaw);
        boolean inWater = mannequin.isInWater();
        double push = acceleration(gait) * INPUT_DAMPING;
        double radians = Math.toRadians(yaw);
        Vector velocity = mannequin.getVelocity();
        double keep = madeGood(velocity, gait, inWater);
        double x = velocity.getX() * keep - Math.sin(radians) * push;
        double z = velocity.getZ() * keep + Math.cos(radians) * push;
        mannequin.setVelocity(new Vector(x, velocity.getY(), z));
        waterCarry.remember(Math.hypot(x, z), gait, inWater);
    }

    /** The factor that makes good the water's walking slowdown of what the last tick left (see {@link WaterCarry}). */
    private double madeGood(Vector velocity, Gait gait, boolean inWater) {
        AttributeInstance attribute = mannequin.getAttribute(Attribute.WATER_MOVEMENT_EFFICIENCY);
        double efficiency = attribute == null ? 0.0 : attribute.getValue();
        boolean onGround = mannequin.isOnGround();
        boolean grace = mannequin.hasPotionEffect(PotionEffectType.DOLPHINS_GRACE);
        return waterCarry.factor(Math.hypot(velocity.getX(), velocity.getZ()), gait, inWater,
                GaitPhysics.waterKeep(Gait.SPRINTING, efficiency, onGround, grace),
                GaitPhysics.waterCarry(efficiency, onGround, grace));
    }

    private double acceleration(Gait gait) {
        if (mannequin.isInWater()) {
            return GaitPhysics.FLUID_PUSH;
        }
        if (!mannequin.isOnGround()) {
            return mannequin.isInLava() ? GaitPhysics.FLUID_PUSH : GaitPhysics.airPush(gait);
        }
        // The body's own column: a valid body has its chunk at full load (MannequinBody), so this read loads nothing.
        Block below = mannequin.getLocation().subtract(0.0, 0.500001, 0.0).getBlock();
        float friction = below.getType().getSlipperiness();
        return speedOf(gait) * (GROUND_FACTOR / (friction * friction * friction));
    }
}
