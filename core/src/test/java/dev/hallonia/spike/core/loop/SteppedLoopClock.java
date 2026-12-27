package dev.hallonia.spike.core.loop;

import java.util.concurrent.atomic.AtomicLong;

/**
 * A {@link LoopClock} a test sets to an exact time (xUnit: a fake). It stands still, but a blocking wait on it lets
 * virtual time pass: each wait slice moves the clock on by the slice, so a wait timer of a millisecond ends after one
 * slice, and a test sets the clock again after a wait where it needs an exact time.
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
        long slice = Math.max(0L, Math.min(remainingNanos, SLICE_NANOS));
        nanos.addAndGet(slice);
        return slice;
    }

    void set(long toNanos) {
        nanos.set(toNanos);
    }
}
