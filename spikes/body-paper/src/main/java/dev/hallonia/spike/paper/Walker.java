package dev.hallonia.spike.paper;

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
 * <p>Sprinting is walked as a sprinting player moves (issue 195): a bigger push in the air, and in water the speed
 * the game kept at its walking 0.8 is scaled up to a sprinting player's 0.9 before the push ({@link WaterCarry}).
 *
 * @platform.paper sprint-like-a-player: The API cannot mark a mannequin as sprinting (only Player#setSprinting), and
 *     the game takes its sprinting numbers only for a body that is. So the plugin adds the air push of a sprint
 *     itself, and in water scales the horizontal speed the body kept by 0.9/0.8 (from the attribute for water
 *     movement efficiency, one for Dolphin's Grace) before adding the push. Hypothesis: no server has run it.
 * @platform.paper walk: The API can read the movement input but not set it, so the body is walked by adding
 *     to its velocity each tick, using the game's own acceleration rule. Tested: same distances as NeoForge.
 */
final class Walker {
    /** The movement speed of a walking player. */
    static final float WALK_SPEED = 0.1F;
    /** The movement speed of a sprinting player. */
    static final float SPRINT_SPEED = 0.13F;

    private static final double INPUT_DAMPING = 0.98;
    private static final float GROUND_FACTOR = 0.21600002F;

    private final Mannequin mannequin;
    private final WaterCarry waterCarry = new WaterCarry();

    /** One walker belongs to one body: it remembers the age at which it last walked it. */
    Walker(Mannequin mannequin) {
        this.mannequin = mannequin;
    }

    /** The movement speed of a walking or sprinting player. */
    static float speedOf(Gait gait) {
        return gait == Gait.SPRINTING ? SPRINT_SPEED : WALK_SPEED;
    }

    /** One tick of walking straight ahead in the direction of {@code yaw} (Minecraft degrees: 0 is +Z, -90 is +X). */
    void step(float yaw, Gait gait) {
        mannequin.setBodyYaw(yaw);
        double push = acceleration(gait) * INPUT_DAMPING;
        double radians = Math.toRadians(yaw);
        double keep = waterCarry.factorAt(mannequin.getTicksLived(), gait, mannequin.isInWater(), carry());
        Vector velocity = mannequin.getVelocity();
        mannequin.setVelocity(new Vector(velocity.getX() * keep - Math.sin(radians) * push, velocity.getY(),
                velocity.getZ() * keep + Math.cos(radians) * push));
    }

    /** Sprint's share kept in water over the walk's, for what the body wears and is under now. */
    private double carry() {
        AttributeInstance efficiency = mannequin.getAttribute(Attribute.WATER_MOVEMENT_EFFICIENCY);
        return GaitPhysics.waterCarry(efficiency == null ? 0.0 : efficiency.getValue(), mannequin.isOnGround(),
                mannequin.hasPotionEffect(PotionEffectType.DOLPHINS_GRACE));
    }

    private double acceleration(Gait gait) {
        if (mannequin.isInWater()) {
            return GaitPhysics.WATER_PUSH;
        }
        if (!mannequin.isOnGround()) {
            return GaitPhysics.airPush(gait);
        }
        // The body's own column: a valid body has its chunk at full load (MannequinBody), so this read loads nothing.
        Block below = mannequin.getLocation().subtract(0.0, 0.500001, 0.0).getBlock();
        float friction = below.getType().getSlipperiness();
        return speedOf(gait) * (GROUND_FACTOR / (friction * friction * friction));
    }
}
