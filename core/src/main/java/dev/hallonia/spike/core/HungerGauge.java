package dev.hallonia.spike.core;

import java.util.Locale;

/** What the gauge in the pack's screen says of a companion's hunger: an item whose count is the food level. */
public final class HungerGauge {
    private HungerGauge() {
    }

    /** How many pieces it shows: an item cannot show none. */
    public static int pieces(int foodLevel) {
        return Math.max(1, foodLevel);
    }

    public static String name(int foodLevel) {
        return String.format(Locale.ROOT, "Food %d of %d", foodLevel, HungerRules.MAX_FOOD);
    }

    /** The line under its name. */
    public static String detail(int foodLevel, float saturation, boolean hungerEffect) {
        return String.format(Locale.ROOT, "Saturation %.1f%s%s", saturation,
                foodLevel <= HungerRules.SPRINT_LEVEL ? ", too hungry to sprint" : "",
                hungerEffect ? ", Hunger effect" : "");
    }
}
