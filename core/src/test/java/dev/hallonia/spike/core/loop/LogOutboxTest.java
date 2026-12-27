package dev.hallonia.spike.core.loop;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

/**
 * TD-17 on the outbox alone: lines gathered are written in the order gathered, one thread writes at a time, a thread
 * that finds another writing leaves its lines to that one, and a line the log cannot take costs that line only.
 */
class LogOutboxTest {
    private static final long REAL_SECONDS = 5;

    private final List<String> written = new CopyOnWriteArrayList<>();

    private static LogLine line(String name) {
        return new LogLine(Instant.parse("2026-12-27T10:00:00.000Z"), LogLine.Kind.TABLE_ROW, name, LogLine.Tier.TABLE,
                Map.of());
    }

    @Test
    void linesAreWrittenInTheOrderGatheredAndNotBefore() {
        LogOutbox outbox = new LogOutbox(line -> written.add(line.companion()));
        outbox.gather(line("a"));
        outbox.gather(line("b"));
        outbox.gather(line("c"));
        assertEquals(List.of(), written, "written before the lock was let go");
        assertTrue(outbox.hasLines());
        outbox.write();
        assertEquals(List.of("a", "b", "c"), written);
        assertFalse(outbox.hasLines());
    }

    @Test
    void aLineTheLogCannotTakeLosesThatLineOnly() {
        LogOutbox outbox = new LogOutbox(line -> {
            if (line.companion().equals("bad")) {
                throw new IllegalStateException("the disk is full");
            }
            written.add(line.companion());
        });
        outbox.gather(line("a"));
        outbox.gather(line("bad"));
        outbox.gather(line("c"));
        outbox.write();
        assertEquals(List.of("a", "c"), written);
        assertFalse(outbox.hasLines());
    }

    @Test
    void aThreadThatFindsAnotherWritingLeavesItsLinesToThatOneAndDoesNotWait() throws Exception {
        CountDownLatch writing = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        LogOutbox outbox = new LogOutbox(line -> {
            written.add(line.companion());
            if (line.companion().equals("slow")) {
                writing.countDown();
                try {
                    release.await(REAL_SECONDS, TimeUnit.SECONDS);
                } catch (InterruptedException stopped) {
                    Thread.currentThread().interrupt();
                }
            }
        });
        outbox.gather(line("slow"));
        Thread first = new Thread(outbox::write, "log-outbox-test-writer");
        first.setDaemon(true);
        first.start();
        try {
            assertTrue(writing.await(REAL_SECONDS, TimeUnit.SECONDS), "the writer never began");
            outbox.gather(line("later"));
            Thread second = new Thread(outbox::write, "log-outbox-test-other");
            second.setDaemon(true);
            second.start();
            second.join(TimeUnit.SECONDS.toMillis(REAL_SECONDS));
            assertFalse(second.isAlive(), "a thread waited for another thread's slow write");
            assertEquals(List.of("slow"), written, "written out of order, or twice");
        } finally {
            release.countDown();
        }
        first.join(TimeUnit.SECONDS.toMillis(REAL_SECONDS));
        assertEquals(List.of("slow", "later"), written);
    }
}
