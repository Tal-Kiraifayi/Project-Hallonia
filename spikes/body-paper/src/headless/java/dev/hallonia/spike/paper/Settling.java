package dev.hallonia.spike.paper;

import java.util.function.BooleanSupplier;

/**
 * When one arena's check may start, counted from the tick its chunks were forced in: at least {@code minimum} ticks
 * later, once every arena before it in the list has started or is done, and once its chunks are ready. After
 * {@code limit} ticks an arena that is not ready is given up on, so that the run cannot hang (issue #411). The limit
 * counts from its own forcing, so arenas that wait for one given up on do not add their waits up.
 * No game type: unit-tested alone.
 */
final class Settling {
    enum Verdict { WAIT, START, GIVE_UP }

    private static final int NOT_YET = -1;

    private final int minimum;
    private final int limit;
    private int forcedAt = NOT_YET;
    private int startedAt = NOT_YET;

    Settling(int minimum, int limit) {
        this.minimum = minimum;
        this.limit = limit;
    }

    /** Its chunks are being forced in at this server tick. */
    void forcedAt(int serverTick) {
        forcedAt = serverTick;
    }

    boolean isForced() {
        return forcedAt != NOT_YET;
    }

    boolean hasStarted() {
        return startedAt != NOT_YET;
    }

    /**
     * What to do with it at this server tick; the tick it was forced in at counts as the first it waited. Whether its
     * chunks are ready is asked only when nothing else holds it back, and a throw from that goes to the caller.
     */
    Verdict at(int serverTick, boolean allBeforeItStarted, BooleanSupplier ready) {
        if (!isForced() || waitedAt(serverTick) < minimum || !allBeforeItStarted) {
            return Verdict.WAIT;
        }
        if (ready.getAsBoolean()) {
            startedAt = serverTick;
            return Verdict.START;
        }
        return waitedAt(serverTick) >= limit ? Verdict.GIVE_UP : Verdict.WAIT;
    }

    /** The ticks since its check started: 0 on the tick it starts. */
    int checkTick(int serverTick) {
        return serverTick - startedAt;
    }

    /** The ticks from its forcing to its check's start, both counted; -1 if it never started. */
    int waited() {
        return hasStarted() ? waitedAt(startedAt) : NOT_YET;
    }

    private int waitedAt(int serverTick) {
        return serverTick - forcedAt + 1;
    }
}
