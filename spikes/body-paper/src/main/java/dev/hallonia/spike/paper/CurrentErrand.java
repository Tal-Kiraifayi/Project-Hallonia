package dev.hallonia.spike.paper;

import java.util.function.Consumer;

/**
 * The one errand a companion has in hand, if any, and its lifecycle: started, paused, ended early or
 * finished, each logged. When it may work is the companion's call; this only carries it out.
 */
final class CurrentErrand {
    private final Consumer<String> say;
    private Errand errand;

    CurrentErrand(Consumer<String> say) {
        this.say = say;
    }

    boolean isEmpty() {
        return errand == null;
    }

    /** Replaces any errand already running, which ends early. */
    void start(Errand newErrand, Worker worker) {
        endEarly(worker);
        errand = newErrand;
        say.accept("errand started: " + newErrand.name());
    }

    /** One tick of work. The errand is dropped once it says it is finished. */
    void work(Worker worker) {
        if (!errand.tick(worker)) {
            say.accept("errand finished: " + errand.name());
            errand = null;
        }
    }

    void pause(Worker worker) {
        if (errand != null) {
            errand.pause(worker);
        }
    }

    void endEarly(Worker worker) {
        if (errand == null) {
            return;
        }
        errand.pause(worker);
        say.accept("errand ended early: " + errand.name());
        errand = null;
    }
}
