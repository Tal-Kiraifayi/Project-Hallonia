package dev.hallonia.spike.core;

import java.util.Locale;
import java.util.function.Consumer;

/**
 * Notices health a body has lost since the last tick, from any cause, logs it and has the hunger charged what a
 * player pays for being hit. It outlives each body and is pointed at the new one when it spawns.
 */
public final class HealthWatch {
    /** The log line starts with this; the headless checks match by it. */
    public static final String TOOK_PREFIX = "took ";
    private final Consumer<String> say;
    private double lastHealth;

    public HealthWatch(Consumer<String> say) {
        this.say = say;
    }

    /** Starts watching a new body at the health it has. */
    public void watch(double health) {
        lastHealth = health;
    }

    /** @param chargeHit run if health was lost, once it is logged */
    public void noteDamageTaken(double health, Runnable chargeHit) {
        if (health < lastHealth) {
            say.accept(String.format(Locale.ROOT, TOOK_PREFIX + "%.1f damage, %.1f left", lastHealth - health, health));
            chargeHit.run();
        }
        lastHealth = health;
    }

    /** Healing is not damage: without this, a heal followed by a smaller hit would go unnoticed next tick. */
    public void noteHealing(double health) {
        lastHealth = Math.max(lastHealth, health);
    }
}
