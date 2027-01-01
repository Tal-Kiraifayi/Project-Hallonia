package dev.hallonia.spike;

import dev.hallonia.spike.core.SessionLog;
import java.util.HashSet;
import java.util.Set;
import java.util.function.BooleanSupplier;
import net.minecraft.world.entity.Mob;

/**
 * Runs what posts events to the other mods, so that what one of their listeners throws ends here: the companion goes on
 * with its tick, and a mob enters its level. One line in the log for each kind of thing that threw, and another only
 * once it has gone well again, as most of them are tried again on the next tick. What threw is not finished: a hit ends
 * where the listener threw.
 *
 * <p>The bus passes a listener's throw on to who posted the event; on Paper the server logs it and goes on with the
 * next listener (the listener-throws notes of {@link LevelDoors}).
 */
final class Contained {
    private final SessionLog log;
    private final Set<String> threwLast = new HashSet<>();

    Contained(SessionLog log) {
        this.log = log;
    }

    /** {@code what} names the kind of thing, and is the same each time it is tried. */
    void run(String what, Runnable work) {
        run(what, what, () -> {
            work.run();
            return true;
        });
    }

    /**
     * A hit by this mob or on it; {@code lands} is the game's own answer. A hit the game refuses, as it does in the
     * moment of invulnerability after another, shows nothing of the listeners, and one mob's hit shows nothing of
     * another's: only a hit of the same mob's that lands has gone well.
     */
    void hit(String what, Mob mob, BooleanSupplier lands) {
        run(what, what + " " + mob.getUUID(), lands);
    }

    private void run(String what, String remembered, BooleanSupplier wentWell) {
        try {
            if (wentWell.getAsBoolean()) {
                threwLast.remove(remembered);
            }
        } catch (RuntimeException threw) {
            if (threwLast.add(remembered)) {
                log.trouble("SPIKE|demo|something threw at " + what, threw);
            }
        }
    }
}
