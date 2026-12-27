package dev.hallonia.spike.core.loop;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.Map;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.Test;

/**
 * TD-17: only a call that made lines writes them, and only as it lets go of the lock for good. A call that made none,
 * a read of the loop's state, never inherits another call's lines or a slow log.
 */
class LetGoLockTest {
    private final List<String> written = new CopyOnWriteArrayList<>();
    private final LogOutbox outbox = new LogOutbox(line -> written.add(line.companion()), message -> { });
    private final LetGoLock lock = new LetGoLock(outbox::publish, outbox::write);

    private static LogLine line(String name) {
        return new LogLine(Instant.parse("2026-12-27T10:00:00.000Z"), LogLine.Kind.TABLE_ROW, name, LogLine.Tier.TABLE,
                Map.of());
    }

    @Test
    void aCallThatMadeNoLineWritesNothingThoughLinesWaitInTheQueue() {
        outbox.gather(line("waiting"));
        outbox.publish();
        lock.lock();
        lock.unlock();
        assertEquals(List.of(), written, "a call that made no line wrote another call's line");
        assertTrue(outbox.hasLines());
    }

    @Test
    void aCallThatMadeLinesWritesThemAsItLetsGoForGoodAndNotBefore() {
        lock.lock();
        try {
            lock.lock();
            try {
                outbox.gather(line("a"));
            } finally {
                lock.unlock();
            }
            assertEquals(List.of(), written, "written while the outer hold was still on");
        } finally {
            lock.unlock();
        }
        assertEquals(List.of("a"), written);
    }
}
