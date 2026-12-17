package dev.hallonia.spike.core.loop;

import java.util.Locale;

/** What else an order did to the work in hand, each with its own line to the owner (loop contract, section 3). */
public enum Effect {
    /** The job in hand goes on the backlog. */
    JOB_SET_ASIDE,
    /** The job in hand ends for good, the backlog being full. */
    JOB_STOPPED,
    /** An errand that waited for the unit in hand goes on the backlog, never started. */
    WAITING_ERRAND_SET_ASIDE,
    /** The same, the backlog being full. */
    WAITING_ERRAND_DROPPED,
    /** A {@code resume} names a waiting job too far away, beside the one it took up: one for each line. */
    TOLD_OUT_OF_RANGE;

    public String wire() {
        return name().toLowerCase(Locale.ROOT);
    }
}
