package dev.hallonia.spike;

import dev.hallonia.spike.core.SessionLog;
import java.util.HashSet;
import java.util.Set;

/**
 * Runs what posts events to the other mods, so that what one of their listeners throws ends here: the companion goes on
 * with its tick, and a mob enters its level. One line in the log for each kind of thing that threw, and another only
 * once it has gone well again, as most of them are tried again on the next tick. What threw is not finished: a hit does
 * not land.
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
        try {
            work.run();
            threwLast.remove(what);
        } catch (RuntimeException threw) {
            if (threwLast.add(what)) {
                log.trouble("SPIKE|demo|something threw at " + what, threw);
            }
        }
    }
}
