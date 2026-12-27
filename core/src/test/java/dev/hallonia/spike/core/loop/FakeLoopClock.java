package dev.hallonia.spike.core.loop;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicLong;

/**
 * A {@link LoopClock} a test moves (xUnit: a fake). It stands still until {@link #advance} moves it; a blocking wait on
 * it blocks for a millisecond at a time and then looks at the clock again, so a wait ends soon after the test moved the
 * clock past it, and a test sleeps nowhere.
 */
final class FakeLoopClock implements LoopClock {
    private static final long SLICE_NANOS = 1_000_000L;

    private final AtomicLong nanos = new AtomicLong(1_000_000_000L);

    @Override
    public long nanos() {
        return nanos.get();
    }

    @Override
    public long waitSlice(long remainingNanos) {
        return Math.min(remainingNanos, SLICE_NANOS);
    }

    void advance(Duration by) {
        nanos.addAndGet(by.toNanos());
    }
}
