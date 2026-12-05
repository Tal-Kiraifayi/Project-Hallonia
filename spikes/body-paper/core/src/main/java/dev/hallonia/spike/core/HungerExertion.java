package dev.hallonia.spike.core;

/**
 * Things a companion does that cost a player a fixed amount of exhaustion each time. Charge one with
 * {@link Hunger#exert}. Movement is charged by distance, and a hit taken by its damage type; see {@link Hunger}.
 * No Bukkit imports.
 */
public enum HungerExertion {
    /** ServerPlayer.jumpFromGround: FoodConstants.EXHAUSTION_JUMP. */
    JUMP(0.05F),
    /** ServerPlayer.jumpFromGround while sprinting: FoodConstants.EXHAUSTION_SPRINT_JUMP. */
    SPRINT_JUMP(0.2F),
    /** Player.attack, when the hit hurt its target: FoodConstants.EXHAUSTION_ATTACK. */
    STRIKE(0.1F),
    /** Block.playerDestroy: FoodConstants.EXHAUSTION_MINE, for each block broken. */
    MINE_BLOCK(0.005F);

    private final float exhaustion;

    HungerExertion(float exhaustion) {
        this.exhaustion = exhaustion;
    }

    public float exhaustion() {
        return exhaustion;
    }
}
