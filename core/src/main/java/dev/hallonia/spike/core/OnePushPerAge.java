package dev.hallonia.spike.core;

/**
 * The rule that a body is walked once per tick it has lived: steering adds a push to a body's velocity, and a body
 * the server does not tick never spends it, so a push added again on every call piles up and the body jumps when it
 * is ticked again. Ask {@link #pushedAt} first and {@link #record} only once the push has been made: a stride that
 * stands, or one that throws, uses up no age. Nothing here knows a game class.
 *
 * <p>After a real push the first direction wins for that tick; another goal is not kept and must be asked for again
 * in the next tick. While the body is not ticked the steering's walking tick count stands still; other
 * callers' timers go on. One instance belongs to one body: a replaced body gets a new steering, hence a new
 * instance (the plugin's
 * {@code DemoCompanion} makes it), so no age has to be compared across bodies.
 */
public final class OnePushPerAge {
    private boolean pushed;
    private int ageAtLastPush;

    /** True if a push was already made at this age of the body. */
    public boolean pushedAt(int ageInTicks) {
        return pushed && ageInTicks == ageAtLastPush;
    }

    /** Remembers that the body was pushed at this age; call it after the push was made. */
    public void record(int ageInTicks) {
        pushed = true;
        ageAtLastPush = ageInTicks;
    }
}
