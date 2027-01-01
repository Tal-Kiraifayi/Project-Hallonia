package dev.hallonia.spike.core;

import java.util.function.Supplier;

/**
 * The parts of one tick, run so that a part that throws does not stop the parts after it. One is used for one tick:
 * each part goes through {@link #run} or {@link #ask}, which catch a {@link RuntimeException} and let the next part go
 * on, and {@link #finish} at the end of the tick throws the first one caught, with the later ones added to it as
 * suppressed, so that the tick as a whole still reports its trouble once. An {@link Error} is not caught.
 *
 * <p>No game types, so it can move into the core as it is.
 */
public final class TickParts {
    private RuntimeException first;
    private boolean counted;

    /** Runs a part; what it throws is kept for {@link #finish}. */
    public void run(Runnable part) {
        try {
            part.run();
        } catch (RuntimeException trouble) {
            keep(trouble);
        }
    }

    /** Runs a part that answers: its answer, or {@code ifItThrows} if it threw, which is kept for {@link #finish}. */
    public <T> T ask(Supplier<T> part, T ifItThrows) {
        try {
            return part.get();
        } catch (RuntimeException trouble) {
            keep(trouble);
            return ifItThrows;
        }
    }

    /** At the end of the tick: throws the first thing a part threw, the later ones suppressed; returns if none did. */
    public void finish() {
        if (first != null) {
            throw first;
        }
    }

    /** For a throw out of the tick from outside the parts: adds to it what a part threw before, so that it shows too. */
    public void suppressInto(RuntimeException outsideTheParts) {
        if (first != null && first != outsideTheParts) {
            outsideTheParts.addSuppressed(first);
        }
    }

    /**
     * As {@link #run}, for a part with a limit of its own (the errand, the meal): what it throws is kept for
     * {@link #finish} but does not make {@link #countedPartThrew} true.
     */
    public void runUncounted(Runnable part) {
        try {
            part.run();
        } catch (RuntimeException trouble) {
            keep(trouble, false);
        }
    }

    /** As {@link #ask}, for a part with a limit of its own: what it throws is kept but not counted. */
    public <T> T askUncounted(Supplier<T> part, T ifItThrows) {
        try {
            return part.get();
        } catch (RuntimeException trouble) {
            keep(trouble, false);
            return ifItThrows;
        }
    }

    /** True if a part run with {@link #run} or {@link #ask} threw: one run uncounted does not make it true. */
    public boolean countedPartThrew() {
        return counted;
    }

    private void keep(RuntimeException trouble) {
        keep(trouble, true);
    }

    private void keep(RuntimeException trouble, boolean countsToo) {
        counted |= countsToo;
        if (first == null) {
            first = trouble;
        } else if (trouble != first) {
            first.addSuppressed(trouble);
        }
    }
}
