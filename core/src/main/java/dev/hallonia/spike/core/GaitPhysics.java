package dev.hallonia.spike.core;

/**
 * What a pace changes in the game's own movement rules (26.3), so that a companion moves as a player does at that
 * pace (issue 195, the owner's ruling "Like a player"). Only {@link Gait#SPRINTING} differs; walking and sneaking are
 * as they were. Nothing here knows a game class.
 *
 * <p>The sources: {@code Player.getFlyingSpeed} (0.02, sprinting 0.026) is the push in the air, and
 * {@code LivingEntity.travelInWater} is the share of its speed a body keeps each tick in water (0.8, sprinting 0.9;
 * Dolphin's Grace 0.96; water movement efficiency blends it towards 0.54600006, by half as much off the ground).
 */
public final class GaitPhysics {
    /** The push in water and in lava, at any pace ({@code travelInWater} and {@code travelInLava}'s own 0.02). */
    public static final double FLUID_PUSH = 0.02;
    /** The push in the air of a walking player. */
    public static final double WALKING_AIR_PUSH = 0.02;
    /** The push in the air of a sprinting player. */
    public static final double SPRINTING_AIR_PUSH = 0.026;
    /** The share of its speed a walking body keeps a tick in water. */
    public static final double WALKING_WATER_KEEP = 0.8;
    /** The share of its speed a sprinting player keeps a tick in water. */
    public static final double SPRINTING_WATER_KEEP = 0.9;
    /** The share kept under Dolphin's Grace, at any pace. */
    public static final double DOLPHINS_GRACE_KEEP = 0.96;
    /** What full water movement efficiency blends the share kept to. */
    public static final double WATER_DRAG_FLOOR = 0.54600006;
    /** Off the ground, only this share of the water movement efficiency counts. */
    private static final double EFFICIENCY_OFF_THE_GROUND = 0.5;

    private GaitPhysics() {
    }

    /** The push a body gains a tick in the air, before the input damping. */
    public static double airPush(Gait gait) {
        return gait == Gait.SPRINTING ? SPRINTING_AIR_PUSH : WALKING_AIR_PUSH;
    }

    /**
     * What a player at this pace gains a tick in the air over what the game gives a body it takes for a walker, before
     * the input damping: for a platform where the game itself pushes the body.
     */
    public static double airPushTheGameLeavesOut(Gait gait) {
        return airPush(gait) - WALKING_AIR_PUSH;
    }

    /** The share of its speed a player at this pace keeps a tick in water. */
    public static double waterKeep(Gait gait, double efficiency, boolean onGround, boolean dolphinsGrace) {
        if (dolphinsGrace) {
            return DOLPHINS_GRACE_KEEP;
        }
        double base = gait == Gait.SPRINTING ? SPRINTING_WATER_KEEP : WALKING_WATER_KEEP;
        double counted = onGround ? efficiency : efficiency * EFFICIENCY_OFF_THE_GROUND;
        return counted > 0.0 ? base + (WATER_DRAG_FLOOR - base) * counted : base;
    }

    /**
     * What the speed a body has kept in water, which the game slowed as it slows a walk, is multiplied by so that it is
     * what a sprinting player's would be: the sprint's share kept over the walk's.
     */
    public static double waterCarry(double efficiency, boolean onGround, boolean dolphinsGrace) {
        return waterKeep(Gait.SPRINTING, efficiency, onGround, dolphinsGrace)
                / waterKeep(Gait.WALKING, efficiency, onGround, dolphinsGrace);
    }
}
