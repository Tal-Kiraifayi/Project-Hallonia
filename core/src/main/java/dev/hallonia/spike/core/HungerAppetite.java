package dev.hallonia.spike.core;

/**
 * When a companion chooses to eat. The game only says when a player may eat; when to do it is the player's
 * choice, so these two rules are Hallonia's. No Bukkit imports.
 *
 * <ul>
 * <li><b>Food:</b> it eats when it is hungry enough that none of the food is wasted. Hurt, it eats as soon
 *     as a player would be allowed to, because healing needs a food level of 18 and fast healing a full one.
 * <li><b>Medicine:</b> a food a player may eat when full, and that gives status effects (a golden apple),
 *     is kept until the companion is down to half its health. It is then eaten before any food and
 *     whatever the food level, and not again while all of its effects are still running.
 * </ul>
 */
public final class HungerAppetite {
    private HungerAppetite() {
    }

    public static boolean wantsFood(int foodLevel, int nutrition, boolean hurt) {
        int room = HungerRules.MAX_FOOD - foodLevel;
        return nutrition > 0 && (hurt ? room > 0 : nutrition <= room);
    }

    public static boolean wantsMedicine(float health, float maxHealth, boolean effectsStillRunning) {
        return health <= maxHealth / 2.0F && !effectsStillRunning;
    }
}
