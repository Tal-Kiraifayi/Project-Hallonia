package dev.hallonia.spike.paper;

import java.util.function.BooleanSupplier;

/**
 * When an arena forced in during a run is settled and its check may start: at least {@code minimum} ticks after it was
 * forced and its chunks ready (entity-ticking, entities loaded), or given up on after {@code limit} ticks so the run
 * cannot hang (issue #411). No game type: unit-tested alone.
 */
final class Settling {
    enum Verdict { WAIT, START, GIVE_UP }

    private Settling() {
    }

    /**
     * What to do with an arena that has waited this many ticks, counting the tick it was forced in as the first. The
     * readiness is asked only once the minimum has passed, and is asked again each tick until it holds.
     */
    static Verdict at(int waited, BooleanSupplier ready, int minimum, int limit) {
        if (waited < minimum) {
            return Verdict.WAIT;
        }
        if (ready.getAsBoolean()) {
            return Verdict.START;
        }
        return waited >= limit ? Verdict.GIVE_UP : Verdict.WAIT;
    }
}
