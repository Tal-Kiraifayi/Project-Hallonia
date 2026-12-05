package dev.hallonia.spike.core;

/**
 * A player's hunger numbers, so a companion's hunger runs as a player's does. Each is named after the place
 * it was read from in the decompiled 26.1.2 source; the 26.3 game jar was checked with javap and has the
 * same values. No Bukkit imports: this belongs in the core.
 */
public final class HungerRules {
    /** FoodConstants.MAX_FOOD: the food level runs from 0 to this. */
    public static final int MAX_FOOD = 20;
    /** FoodConstants.START_SATURATION: what a new or respawned player has, with a full food level. */
    public static final float START_SATURATION = 5.0F;
    /** FoodConstants.EXHAUSTION_DROP: above this much exhaustion, one point of saturation or food is spent. */
    public static final float EXHAUSTION_DROP = 4.0F;
    /** FoodData.addExhaustion: exhaustion never builds up past this. */
    public static final float MAX_EXHAUSTION = 40.0F;
    /** FoodConstants.SPRINT_LEVEL: at this food level or below there is no sprinting (LocalPlayer.isSprintingPossible). */
    public static final int SPRINT_LEVEL = 6;

    /** FoodConstants.HEAL_LEVEL: at this food level or above a hurt player heals. */
    public static final int HEAL_LEVEL = 18;
    /** FoodConstants.HEALTH_TICK_COUNT: ticks between slow heals, and between starvation hits. */
    public static final int HEALTH_TICKS = 80;
    /** FoodConstants.HEALTH_TICK_COUNT_SATURATED: ticks between fast heals, at a full food level with saturation left. */
    public static final int SATURATED_HEALTH_TICKS = 10;
    /** FoodConstants.EXHAUSTION_HEAL: what one health point costs, and the most saturation one fast heal spends. */
    public static final float EXHAUSTION_PER_HEALTH = 6.0F;
    /** FoodData.tick: one slow heal, and one starvation hit. */
    public static final float HEALTH_STEP = 1.0F;

    /** ServerPlayer.checkMovementStatistics: FoodConstants.EXHAUSTION_SPRINT, for each block sprinted on the ground. */
    public static final float SPRINT_PER_BLOCK = 0.1F;
    /** ServerPlayer.checkMovementStatistics: FoodConstants.EXHAUSTION_SWIM, for each block moved in water. */
    public static final float SWIM_PER_BLOCK = 0.01F;
    /** ServerPlayer.checkMovementStatistics: FoodConstants.EXHAUSTION_WALK. Walking and sneaking are free. */
    public static final float WALK_PER_BLOCK = 0.0F;
    /** ServerPlayer.checkMovementStatistics measures each tick's movement in whole centimetres. */
    public static final float CENTIMETRES_PER_BLOCK = 100.0F;
    /** HungerMobEffect.applyEffectTick: every tick, times the effect's level. */
    public static final float HUNGER_EFFECT_PER_TICK = 0.005F;

    /** ServerPlayer.tickRegeneration: on peaceful, ticks between one health point and one saturation point. */
    public static final int PEACEFUL_HEALTH_TICKS = 20;
    /** ServerPlayer.tickRegeneration: on peaceful, ticks between food points given back. */
    public static final int PEACEFUL_FOOD_TICKS = 10;
    /** FoodConstants.MAX_SATURATION: where peaceful stops topping saturation up. */
    public static final float MAX_SATURATION = 20.0F;

    private HungerRules() {
    }
}
