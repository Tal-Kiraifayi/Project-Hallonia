package dev.hallonia.spike.core.loop;

import java.util.concurrent.atomic.AtomicLong;

/**
 * A {@link LoopClock} a test sets to an exact time (xUnit: a fake). It stands still: a loop on it needs a wait timer
 * of zero, or an event to deliver, so that no wait call blocks; a blocking wait on it waits real milliseconds.
 */
final class SteppedLoopClock implements LoopClock {
    private static final long SLICE_NANOS = 1_000_000L;

    private final AtomicLong nanos = new AtomicLong();

    @Override
    public long nanos() {
        return nanos.get();
    }

    @Override
    public long waitSlice(long remainingNanos) {
        return Math.max(0L, Math.min(remainingNanos, SLICE_NANOS));
    }

    void set(long toNanos) {
        nanos.set(toNanos);
    }
}
