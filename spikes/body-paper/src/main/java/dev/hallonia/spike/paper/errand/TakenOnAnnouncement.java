package dev.hallonia.spike.paper.errand;

/**
 * The one line an errand says when the owner's order for it has passed the errand's own first checks (its ingredients,
 * its table or furnace found). Said once: an errand that is set aside, resumed or taken up again from the backlog has
 * already passed them and says nothing. Nothing is said unless {@link #expect} was called, so work given as work is
 * silent and a refusal at the start is heard alone.
 */
final class TakenOnAnnouncement {
    private Runnable say = () -> { };

    /** The line to say once the first checks have passed. */
    void expect(Runnable sayIt) {
        say = sayIt;
    }

    /** The errand's first checks have passed: says the line if one is expected, and never again. */
    void checksPassed() {
        Runnable once = say;
        say = () -> { };
        once.run();
    }
}
