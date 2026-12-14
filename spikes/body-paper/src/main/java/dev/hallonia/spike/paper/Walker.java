package dev.hallonia.spike.paper;

import org.bukkit.block.Block;
import org.bukkit.entity.Mannequin;
import org.bukkit.util.Vector;

/**
 * The only public way to walk a mannequin on Paper: turn it, then add to its velocity each tick by what
 * vanilla's travel() would add for a full forward input (water, ground friction or air).
 *
 * @platform.paper walk: The API can read the movement input but not set it, so the body is walked by adding
 *     to its velocity each tick, using the game's own acceleration rule. Tested: same distances as NeoForge.
 */
final class Walker {
    /** The movement speed of a walking player. */
    static final float WALK_SPEED = 0.1F;
    /** The movement speed of a sprinting player. */
    static final float SPRINT_SPEED = 0.13F;

    private static final double INPUT_DAMPING = 0.98;
    private static final double AIR_OR_WATER_ACCELERATION = 0.02;
    private static final float GROUND_FACTOR = 0.21600002F;

    private Walker() {
    }

    /** One tick of walking straight ahead in the direction of {@code yaw} (Minecraft degrees: 0 is +Z, -90 is +X). */
    static void step(Mannequin mannequin, float yaw, float speed) {
        mannequin.setBodyYaw(yaw);
        double push = acceleration(mannequin, speed) * INPUT_DAMPING;
        double radians = Math.toRadians(yaw);
        Vector forward = new Vector(-Math.sin(radians) * push, 0.0, Math.cos(radians) * push);
        mannequin.setVelocity(mannequin.getVelocity().add(forward));
    }

    private static double acceleration(Mannequin mannequin, float speed) {
        if (mannequin.isInWater() || !mannequin.isOnGround()) {
            return AIR_OR_WATER_ACCELERATION;
        }
        // The body's own column, and a body is valid only while its chunk is at full load (MannequinBody): read loaded.
        Block below = mannequin.getLocation().subtract(0.0, 0.500001, 0.0).getBlock();
        float friction = below.getType().getSlipperiness();
        return speed * (GROUND_FACTOR / (friction * friction * friction));
    }
}
