package dev.hallonia.spike.paper;

import java.util.Locale;
import java.util.function.Consumer;
import org.bukkit.entity.Mannequin;

/**
 * Notices health a body has lost since the last tick, from any cause, logs it and charges the hunger a
 * player pays for being hit. It outlives each body and is pointed at the new one when it spawns.
 */
final class HealthWatch {
    private final Consumer<String> say;
    private final HungerUpkeep hungerUpkeep;
    private double lastHealth;

    HealthWatch(Consumer<String> say, HungerUpkeep hungerUpkeep) {
        this.say = say;
        this.hungerUpkeep = hungerUpkeep;
    }

    /** Starts watching a new body at its full health. */
    void watch(Mannequin body) {
        lastHealth = body.getHealth();
    }

    void noteDamageTaken(Mannequin body) {
        double health = body.getHealth();
        if (health < lastHealth) {
            say.accept(String.format(Locale.ROOT, "took %.1f damage, %.1f left", lastHealth - health, health));
            hungerUpkeep.chargeHit(body);
        }
        lastHealth = health;
    }

    /** Healing is not damage: without this, a heal followed by a smaller hit would go unnoticed next tick. */
    void noteHealing(Mannequin body) {
        lastHealth = Math.max(lastHealth, body.getHealth());
    }
}
