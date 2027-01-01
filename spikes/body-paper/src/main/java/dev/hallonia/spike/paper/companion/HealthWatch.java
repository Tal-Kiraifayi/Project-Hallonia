package dev.hallonia.spike.paper.companion;

import java.util.function.Consumer;
import org.bukkit.entity.Mannequin;

/** The core's {@link dev.hallonia.spike.core.HealthWatch} over a mannequin, which charges a hit to this hunger. */
public final class HealthWatch {
    private final dev.hallonia.spike.core.HealthWatch rules;
    private final HungerUpkeep hungerUpkeep;

    public HealthWatch(Consumer<String> say, HungerUpkeep hungerUpkeep) {
        this.rules = new dev.hallonia.spike.core.HealthWatch(say);
        this.hungerUpkeep = hungerUpkeep;
    }

    /** Starts watching a new body at its full health. */
    public void watch(Mannequin body) {
        rules.watch(body.getHealth());
    }

    public void noteDamageTaken(Mannequin body) {
        rules.noteDamageTaken(body.getHealth(), () -> hungerUpkeep.chargeHit(body));
    }

    /** {@link dev.hallonia.spike.core.HealthWatch#noteHealing}. */
    public void noteHealing(Mannequin body) {
        rules.noteHealing(body.getHealth());
    }
}
