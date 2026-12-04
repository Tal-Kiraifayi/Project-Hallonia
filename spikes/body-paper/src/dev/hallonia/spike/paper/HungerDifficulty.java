package dev.hallonia.spike.paper;

/**
 * The world's difficulty, as far as hunger cares. On peaceful the food level never drops and refills by
 * itself; elsewhere the difficulty sets how far starvation takes a player's health (FoodData.tick).
 * No Bukkit imports.
 */
enum HungerDifficulty {
    PEACEFUL(10.0F),
    /** Starvation stops at half health. */
    EASY(10.0F),
    /** Starvation stops at one health point. */
    NORMAL(1.0F),
    /** Starvation kills. */
    HARD(0.0F);

    private final float starvationStopsAt;

    HungerDifficulty(float starvationStopsAt) {
        this.starvationStopsAt = starvationStopsAt;
    }

    /**
     * FoodData.tick: "health above 10, or hard, or health above 1 on normal". Peaceful has no line of its
     * own there, so the first clause is what applies to it.
     */
    boolean starves(float health) {
        return health > starvationStopsAt;
    }
}
