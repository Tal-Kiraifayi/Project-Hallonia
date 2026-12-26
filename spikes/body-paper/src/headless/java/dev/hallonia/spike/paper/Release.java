package dev.hallonia.spike.paper;

import java.util.Optional;

/**
 * A slot's one release path: its steps are run once, each tried even when an earlier one threw, and a throw is handed
 * back, the later ones added to it, never lost and never thrown into the run (issue #411).
 */
final class Release {
    private boolean done;

    /** Runs the steps unless they were run before; returns what they threw, if anything. */
    Optional<Throwable> once(Runnable... steps) {
        if (done) {
            return Optional.empty();
        }
        done = true;
        Throwable first = null;
        for (Runnable step : steps) {
            try {
                step.run();
            } catch (RuntimeException | Error thrown) {
                if (first == null) {
                    first = thrown;
                } else if (thrown != first) {
                    first.addSuppressed(thrown);
                }
            }
        }
        return Optional.ofNullable(first);
    }

    boolean isDone() {
        return done;
    }
}
