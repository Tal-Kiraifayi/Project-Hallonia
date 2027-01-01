package dev.hallonia.spike.paper;

/**
 * The in-between rule of the reload checks: the live recipe iterator may show the new recipes a tick before
 * {@link dev.hallonia.spike.paper.errand.RecipeBook} has read them again, so a verdict that is not a pass waits
 * {@link #TICKS} ticks, counted from the first tick it was asked, before it stands. A pass stands at once.
 * One instance for one check.
 */
final class ReloadGrace {
    /** One second of server ticks, far more than the event after a reload needs. */
    static final int TICKS = 20;

    private final int ticks;
    private int firstAsked = -1;

    ReloadGrace() {
        this(TICKS);
    }

    /** A check whose verdict needs longer than the book's refresh, as a smelt that ends on its own, says how long. */
    ReloadGrace(int ticks) {
        this.ticks = ticks;
    }

    /** The outcome that stands now, or null while a not-passing outcome may still turn into a pass. */
    Check.Outcome settled(int tick, Check.Outcome now) {
        if (now.pass()) {
            return now;
        }
        if (firstAsked < 0) {
            firstAsked = tick;
        }
        return tick - firstAsked >= ticks ? now : null;
    }
}
