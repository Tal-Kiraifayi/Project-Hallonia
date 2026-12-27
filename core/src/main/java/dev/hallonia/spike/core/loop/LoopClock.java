package dev.hallonia.spike.core.loop;

/**
 * The one source of time the {@link Loop} counts durations on: its wait timer, the hand-off limit, the retry interval
 * and the count of leaving (loop contract, sections 4 and 6). Monotonic, so that a jump of the wall clock cannot end a
 * timer early or late. The wall-clock times the decision log shows and the nudge and gone-after limits judge by are
 * the game's ({@link LoopGame#now}), a port of its own.
 */
public interface LoopClock {
    /** Monotonic time in nanoseconds, with {@link System#nanoTime}'s contract: only differences are meaningful. */
    long nanos();

    /**
     * How long, in real nanoseconds, a blocking wait for something that ends in {@code remainingNanos} of this
     * clock's time may block before it looks at the clock again. The system clock runs with real time, so it waits
     * for the whole time; a clock a test moves answers short slices, so that a wait ends soon after the clock was
     * moved past it.
     *
     * <p>A clock that does not run with real time and that nobody moves during a wait must let its time pass here, or
     * the wait never ends: a wait ends by this clock alone.
     */
    default long waitSlice(long remainingNanos) {
        return remainingNanos;
    }

    /** The system's monotonic clock: {@link System#nanoTime}. */
    static LoopClock system() {
        return System::nanoTime;
    }
}
