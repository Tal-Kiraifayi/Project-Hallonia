package dev.hallonia.spike.core.loop;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicLong;

/**
 * A {@link LoopClock} a test moves (xUnit: a fake). It stands still until {@link #advance} moves it; a blocking wait on
 * it blocks for a millisecond at a time and then looks at the clock again, so a wait ends soon after the test moved the
 * clock past it, and a test sleeps nowhere. It counts the slices waited, so a test can wait for "the wait has begun",
 * or "three more slices went by with the time frozen", without a sleep of its own ({@link #awaitSlices}).
 */
final class FakeLoopClock implements LoopClock {
    private static final long SLICE_NANOS = 1_000_000L;
    private static final long REAL_LIMIT_MILLIS = 10_000L;

    private final AtomicLong nanos = new AtomicLong(1_000_000_000L);
    private long slices;

    @Override
    public long nanos() {
        return nanos.get();
    }

    @Override
    public long waitSlice(long remainingNanos) {
        synchronized (this) {
            slices++;
            notifyAll();
        }
        return Math.min(remainingNanos, SLICE_NANOS);
    }

    void advance(Duration by) {
        nanos.addAndGet(by.toNanos());
    }

    void advanceNanos(long by) {
        nanos.addAndGet(by);
    }

    /** The slices waited so far. */
    synchronized long slices() {
        return slices;
    }

    /** Blocks until {@code count} slices have been waited in all; fails, after a long real limit, if they never are. */
    synchronized void awaitSlices(long count) throws InterruptedException {
        long giveUp = System.nanoTime() + REAL_LIMIT_MILLIS * 1_000_000L;
        while (slices < count) {
            long left = (giveUp - System.nanoTime()) / 1_000_000L;
            if (left <= 0L) {
                throw new AssertionError("only " + slices + " of " + count + " wait slices were waited");
            }
            wait(left);
        }
    }
}
