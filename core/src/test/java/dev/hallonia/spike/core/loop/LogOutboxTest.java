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
    private final List<String> warnings = new CopyOnWriteArrayList<>();

    private static LogLine line(String name) {
        return new LogLine(Instant.parse("2026-12-27T10:00:00.000Z"), LogLine.Kind.TABLE_ROW, name, LogLine.Tier.TABLE,
                Map.of());
    }

    @Test
    void linesAreWrittenInTheOrderGatheredAndNotBefore() {
        LogOutbox outbox = new LogOutbox(line -> written.add(line.companion()), warnings::add);
        outbox.gather(line("a"));
        outbox.publish();
        outbox.gather(line("b"));
        outbox.publish();
        outbox.gather(line("c"));
        outbox.publish();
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
        }, warnings::add);
        outbox.gather(line("a"));
        outbox.publish();
        outbox.gather(line("bad"));
        outbox.publish();
        outbox.gather(line("c"));
        outbox.publish();
        outbox.write();
        assertEquals(List.of("a", "c"), written);
        assertFalse(outbox.hasLines());
        assertEquals(2, warnings.size(), "one warning for the failure, one for writing again: " + warnings);
        assertTrue(warnings.getFirst().contains("could not be written"), warnings.getFirst());
        assertTrue(warnings.getLast().contains("written again"), warnings.getLast());
    }

    @Test
    void aRunOfFailuresGivesOneWarningNotOneForEachLine() {
        LogOutbox outbox = new LogOutbox(line -> {
            throw new IllegalStateException("the disk is full");
        }, warnings::add);
        for (int i = 0; i < 5; i++) {
            outbox.gather(line("n" + i));
            outbox.publish();
        }
        outbox.write();
        assertEquals(1, warnings.size(), warnings.toString());
    }

    @Test
    void aWarningThatCannotBeGivenChangesNothing() {
        LogOutbox outbox = new LogOutbox(line -> {
            throw new IllegalStateException("the disk is full");
        }, warning -> {
            throw new IllegalStateException("no warning either");
        });
        outbox.gather(line("a"));
        outbox.publish();
        outbox.write();
        assertFalse(outbox.hasLines());
    }

    /** A thread that must not leave its lines to another waits for that one, up to the clock's limit, then warns. */
    @Test
    void flushWaitsForAnotherThreadsWriteUntilTheClockPassesItsLimitThenWarnsWithTheCount() throws Exception {
        CountDownLatch writing = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        LogOutbox outbox = new LogOutbox(line -> {
            if (line.companion().equals("slow")) {
                writing.countDown();
                try {
                    release.await(REAL_SECONDS, TimeUnit.SECONDS);
                } catch (InterruptedException stopped) {
                    Thread.currentThread().interrupt();
                }
            }
            written.add(line.companion());
        }, warnings::add);
        outbox.gather(line("slow"));
        outbox.publish();
        Thread writer = new Thread(outbox::write, "log-outbox-test-writer");
        writer.setDaemon(true);
        writer.start();
        FakeLoopClock clock = new FakeLoopClock();
        try {
            assertTrue(writing.await(REAL_SECONDS, TimeUnit.SECONDS), "the writer never began");
            outbox.gather(line("gone"));
        outbox.publish();
            Thread flusher = new Thread(() -> outbox.flush(clock, java.time.Duration.ofSeconds(2)),
                    "log-outbox-test-flush");
            flusher.setDaemon(true);
            flusher.start();
            clock.awaitSlices(3);
            assertTrue(flusher.isAlive(), "the flush ended with the time frozen");
            clock.advance(java.time.Duration.ofSeconds(2));
            flusher.join(TimeUnit.SECONDS.toMillis(REAL_SECONDS));
            assertFalse(flusher.isAlive(), "the flush did not end when the clock passed its limit");
            assertEquals(1, warnings.size(), warnings.toString());
            assertTrue(warnings.getFirst().contains("1 lines are still waiting"), warnings.getFirst());
        } finally {
            release.countDown();
        }
        writer.join(TimeUnit.SECONDS.toMillis(REAL_SECONDS));
        assertEquals(List.of("slow", "gone"), written);
    }

    @Test
    void flushReturnsAtOnceWhenNothingIsLeft() {
        LogOutbox outbox = new LogOutbox(line -> written.add(line.companion()), warnings::add);
        outbox.gather(line("a"));
        outbox.publish();
        outbox.flush(new FakeLoopClock(), java.time.Duration.ofSeconds(2));
        assertEquals(List.of("a"), written);
        assertEquals(List.of(), warnings);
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
        }, warnings::add);
        outbox.gather(line("slow"));
        outbox.publish();
        Thread first = new Thread(outbox::write, "log-outbox-test-writer");
        first.setDaemon(true);
        first.start();
        try {
            assertTrue(writing.await(REAL_SECONDS, TimeUnit.SECONDS), "the writer never began");
            outbox.gather(line("later"));
        outbox.publish();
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

    /**
     * A line staged by a call that has not let go of the lock is not written, not even by a writer that is draining:
     * the writer takes it only once its call has published it as the lock is let go.
     */
    @Test
    void aLineIsNotWrittenBeforeTheCallThatMadeItHasLetGo() throws Exception {
        CountDownLatch writing = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        LogOutbox outbox = new LogOutbox(line -> {
            written.add(line.companion());
            if (line.companion().equals("first")) {
                writing.countDown();
                try {
                    release.await(REAL_SECONDS, TimeUnit.SECONDS);
                } catch (InterruptedException stopped) {
                    Thread.currentThread().interrupt();
                }
            }
        }, warnings::add);
        outbox.gather(line("first"));
        outbox.publish();
        Thread writer = new Thread(outbox::write, "log-outbox-test-writer");
        writer.setDaemon(true);
        writer.start();
        try {
            assertTrue(writing.await(REAL_SECONDS, TimeUnit.SECONDS), "the writer never began");
            outbox.gather(line("second"));
            assertTrue(outbox.hasStaged());
        } finally {
            release.countDown();
        }
        writer.join(TimeUnit.SECONDS.toMillis(REAL_SECONDS));
        assertEquals(List.of("first"), written, "a line was written before its call let go of the lock");
        assertTrue(outbox.publish());
        outbox.write();
        assertEquals(List.of("first", "second"), written);
    }
}
