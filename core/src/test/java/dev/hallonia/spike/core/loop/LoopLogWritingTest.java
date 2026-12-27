package dev.hallonia.spike.core.loop;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/**
 * TD-17: the loop makes each decision-log line with its lock held and writes it after the lock is let go, in the order
 * made (loop contract, section 5; {@link LogOutbox}). A log that blocks, or throws, changes no answer and holds no
 * other call up.
 */
class LoopLogWritingTest {
    private static final Duration WAIT = Duration.ofMillis(200);
    private static final Duration HAND_OFF = Duration.ofMillis(100);
    private static final long REAL_SECONDS = 5;
    private static final String KEY = "owner-a";

    private final FakeGame game = new FakeGame();
    private final Loop loop = new Loop(game, 1000, WAIT, HAND_OFF);
    private final ExecutorService calls = Executors.newCachedThreadPool(runnable -> {
        Thread thread = new Thread(runnable, "loop-log-test-call");
        thread.setDaemon(true);
        return thread;
    });

    @AfterEach
    void stop() {
        calls.shutdownNow();
    }

    private <T> T within(Supplier<T> call) throws Exception {
        return calls.submit(() -> call.get()).get(REAL_SECONDS, TimeUnit.SECONDS);
    }

    @Test
    void aLogThatBlocksHoldsNeitherTheLockNorAnotherCallsAnswer() throws Exception {
        CountDownLatch inTheLog = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        AtomicBoolean first = new AtomicBoolean(true);
        game.asALineIsLogged = () -> {
            if (first.getAndSet(false)) {
                inTheLog.countDown();
                try {
                    release.await(REAL_SECONDS, TimeUnit.SECONDS);
                } catch (InterruptedException stopped) {
                    Thread.currentThread().interrupt();
                }
            }
        };
        game.candidates.add(KEY);
        Future<String> blocked = calls.submit(() -> loop.companionMade(KEY, DecisionLines.Made.JOINED));
        try {
            assertTrue(inTheLog.await(REAL_SECONDS, TimeUnit.SECONDS), "the log was never reached");
            // Calls that need the lock, and one that makes a line of its own, get through while the log is stalled.
            assertFalse(within(loop::isAttached));
            assertEquals("2", within(() -> loop.companionMade("owner-b", DecisionLines.Made.JOINED)));
            assertEquals(1, game.logged.size(), "a second line was written while the first was stalled");
        } finally {
            release.countDown();
        }
        assertEquals("1", blocked.get(REAL_SECONDS, TimeUnit.SECONDS));
        assertEquals(List.of(KEY, "owner-b"), game.logged.stream().map(LogLine::companion).toList(),
                "the stalled line first, then the line made while it stalled");
    }

    @Test
    void aLogThatThrowsChangesNoAnswerAndLosesOnlyItsLine() {
        game.asALineIsLogged = () -> {
            throw new IllegalStateException("the disk is full");
        };
        game.candidates.add(KEY);
        assertEquals("1", loop.companionMade(KEY, DecisionLines.Made.JOINED));
        loop.raise(KEY, new EventDetail.Request(PersonText.byOwner("hello")));
        Map<String, Object> answer = loop.waitForEvent();
        assertTrue(answer.containsKey("event"), "the wait call did not deliver its event: " + answer);
        assertEquals(List.of(), loop.queued(KEY));
        assertTrue(game.logged.size() >= 3, "later lines were not tried after one failed: " + game.logged.size());
    }

    /** A guard: it passes before TD-17 too, and fails if the lines ever come out of the lock's order. */
    @Test
    void linesMadeOnTwoThreadsAreWrittenInTheOrderTheLockGaveThem() throws Exception {
        game.candidates.add(KEY);
        loop.companionMade(KEY, DecisionLines.Made.JOINED);
        game.asALineIsLogged = () -> {
            if (game.logged.size() % 7 == 0) {
                Thread.yield();
            }
        };
        int each = 150;
        List<Future<?>> raisers = new ArrayList<>();
        for (int thread = 0; thread < 2; thread++) {
            raisers.add(calls.submit(() -> {
                for (int i = 0; i < each; i++) {
                    loop.raise(KEY, new EventDetail.Request(PersonText.byOwner("words")));
                }
            }));
        }
        for (Future<?> raiser : raisers) {
            raiser.get(REAL_SECONDS * 2, TimeUnit.SECONDS);
        }
        List<Integer> serials = game.logged.stream().filter(line -> line.kind() == LogLine.Kind.EVENT_MADE)
                .map(line -> (String) line.fields().get("event_id"))
                .map(id -> Integer.parseInt(id.substring(id.indexOf('-') + 1))).toList();
        assertEquals(2 * each, serials.size());
        for (int i = 1; i < serials.size(); i++) {
            assertTrue(serials.get(i) == serials.get(i - 1) + 1, "event_made lines out of order at " + i + ": "
                    + serials.get(i - 1) + " then " + serials.get(i));
        }
    }

    /** A guard, passing before TD-17 too: what is gathered when the AI stops is written when the call returns. */
    @Test
    void theLinesOfAStopAreWrittenWhenTheCallReturns() {
        game.candidates.add(KEY);
        loop.companionMade(KEY, DecisionLines.Made.JOINED);
        loop.waitForEvent();
        int before = game.logged.size();
        loop.stop();
        assertEquals(before + 1, game.logged.size(), "the gone line was not written when stop returned");
        assertEquals(LogLine.Kind.GONE, game.logged.getLast().kind());
    }

    /**
     * Thread A is stalled in the log with the first line; the AI's {@code stop} on thread B finds A writing and would
     * leave its {@code gone} line to A. B waits for A, on the loop's clock, no longer than the limit: past it, B
     * answers {@code stopped} and one warning says how many lines are left. (Before TD-17, B waited for the lock A held.)
     */
    @Test
    void aStopWaitsForAStalledWriteOnlyUntilTheClockPassesItsLimitAndWarnsWithTheCount() throws Exception {
        FakeLoopClock clock = new FakeLoopClock();
        Loop onClock = new Loop(game, 16, WAIT, HAND_OFF, LoopSettings.DEFAULTS.nudgeInterval(),
                LoopSettings.DEFAULTS.goneAfter(), LoopSettings.DEFAULTS.leaveAfter(), clock);
        game.candidates.add(KEY);
        onClock.companionMade(KEY, DecisionLines.Made.JOINED);
        onClock.raise(KEY, new EventDetail.Request(PersonText.byOwner("so the wait call ends at once")));
        onClock.waitForEvent();
        CountDownLatch inTheLog = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        AtomicBoolean armed = new AtomicBoolean(true);
        game.asALineIsLogged = () -> {
            if (armed.getAndSet(false)) {
                inTheLog.countDown();
                try {
                    release.await(REAL_SECONDS, TimeUnit.SECONDS);
                } catch (InterruptedException stopped) {
                    Thread.currentThread().interrupt();
                }
            }
        };
        Future<?> stalled = calls.submit(
                () -> onClock.raise(KEY, new EventDetail.Request(PersonText.byOwner("its line stalls the log"))));
        try {
            assertTrue(inTheLog.await(REAL_SECONDS, TimeUnit.SECONDS), "the log was never reached");
            long before = clock.slices();
            Future<Map<String, Object>> stop = calls.submit(onClock::stop);
            clock.awaitSlices(before + 3);
            assertFalse(stop.isDone(), "the stop ended with the time frozen, with a line still being written");
            clock.advance(Duration.ofSeconds(2));
            assertEquals(Map.of("stopped", true), stop.get(REAL_SECONDS, TimeUnit.SECONDS));
            assertEquals(1, game.warnings.size(), game.warnings.toString());
            assertTrue(game.warnings.getFirst().contains("lines are still waiting"), game.warnings.getFirst());
        } finally {
            release.countDown();
        }
        stalled.get(REAL_SECONDS, TimeUnit.SECONDS);
        assertTrue(game.logged.stream().anyMatch(line -> line.kind() == LogLine.Kind.GONE), "the gone line was lost");
    }
}
