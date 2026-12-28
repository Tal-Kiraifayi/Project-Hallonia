package dev.hallonia.spike.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.hallonia.spike.core.loop.DecisionLines;
import dev.hallonia.spike.core.loop.Escalation;
import dev.hallonia.spike.core.loop.LogLine;
import dev.hallonia.spike.core.loop.Loop;
import dev.hallonia.spike.core.loop.LoopGame;
import dev.hallonia.spike.core.loop.LoopSettings;
import dev.hallonia.spike.core.loop.OrderResult;
import dev.hallonia.spike.core.loop.OrderWord;
import dev.hallonia.spike.core.loop.OwnerLine;
import dev.hallonia.spike.core.loop.Snapshot;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

/**
 * The clock the headless checks of the leaving move ({@link AiLeaveChecks.MovableClock}), under the loop itself and
 * with no server. A wait on it ends though nobody moves it, each test failing at a real limit if one does not; and the
 * times the checks claim (119 and 120, 199 and 200 seconds after the last contact) are exact, whatever the waits took.
 */
class MovableClockTest {
    private static final String KEY = "owner-a";
    private static final Duration WATCHDOG = Duration.ofSeconds(20);
    private static final Duration SHORT = Duration.ofMillis(200);
    private static final Map<String, Object> NOTHING_YET = Map.of("nothing_yet", true, "companion", "here");

    private final AiLeaveChecks.MovableClock clock = new AiLeaveChecks.MovableClock();

    private Loop loopWithWaitTimer(Duration waitLimit) {
        LoopSettings defaults = LoopSettings.DEFAULTS;
        Loop loop = new Loop(new OneCompanionBusyMainThread(), defaults.queueLength(), waitLimit, SHORT,
                defaults.nudgeInterval(), Duration.ofSeconds(120), Duration.ofSeconds(200), clock);
        loop.companionMade(KEY, DecisionLines.Made.JOINED);
        return loop;
    }

    @Test
    void anEmptyWaitCallEndsOnItsTimerThoughNobodyMovesTheClock() {
        Loop loop = loopWithWaitTimer(SHORT);
        assertEquals(NOTHING_YET,
                assertTimeoutPreemptively(WATCHDOG, loop::waitForEvent, "the wait never ended"));
    }

    @Test
    void aHandOffTheMainThreadNeverAnswersEndsThoughNobodyMovesTheClock() {
        Loop loop = loopWithWaitTimer(SHORT);
        assertEquals(Map.of("refused", "server_busy"),
                assertTimeoutPreemptively(WATCHDOG, loop::getStatus, "the hand-off never ended"));
    }

    @Test
    void whatAWaitTookIsPartOfTheSecondsSinceTheContactNotAddedToThem() {
        Loop loop = loopWithWaitTimer(SHORT);
        assertTimeoutPreemptively(WATCHDOG, loop::waitForEvent, "the wait never ended");
        assertTrue(clock.nanos() >= SHORT.toNanos(), "the wait took no time on the clock");
        clock.advance(119);
        assertEquals(0, loop.askWhetherGone(clock.instant()).size(), "gone at 119");
        clock.advance(1);
        assertEquals(1, loop.askWhetherGone(clock.instant()).size(), "not gone at 120");
        clock.advance(79);
        assertEquals(Optional.empty(), loop.askWhetherToLeave(), "left at 199");
        clock.advance(1);
        assertEquals(Optional.of(KEY), loop.askWhetherToLeave(), "not left at 200");
    }

    /** The third check's 300 seconds: past the gone-after time with one wait call open all the while. */
    @Test
    void theWallTimeAloneLeavesAWaitCallOpenAndBothTimesEndIt() {
        Loop loop = loopWithWaitTimer(Duration.ofSeconds(45));
        assertTimeoutPreemptively(WATCHDOG, () -> {
            CompletableFuture<Map<String, Object>> open = CompletableFuture.supplyAsync(loop::waitForEvent);
            while (!loop.hasOpenWait()) {
                Thread.sleep(1);
            }
            clock.advanceWall(300);
            assertEquals(0, loop.askWhetherGone(clock.instant()).size(), "gone with a wait call open");
            assertTrue(loop.hasOpenWait(), "the wall time ended the wait call");
            clock.advance(100);
            assertEquals(NOTHING_YET, open.get(WATCHDOG.toSeconds(), TimeUnit.SECONDS));
        }, "the wait never ended");
    }

    /** One companion, here; the main server thread never gets round to work handed to it. */
    private final class OneCompanionBusyMainThread implements LoopGame {
        @Override
        public List<String> candidates() {
            return List.of(KEY);
        }

        @Override
        public Optional<Snapshot> snapshot(String companionKey) {
            throw new IllegalStateException("not asked in this test");
        }

        @Override
        public OrderResult applyOrder(String companionKey, OrderWord word, Map<String, Object> arguments) {
            throw new IllegalStateException("not asked in this test");
        }

        @Override
        public String tellOwner(String companionKey, OwnerLine line) {
            return "";
        }

        @Override
        public boolean leave(String companionKey) {
            return true;
        }

        @Override
        public void askOwner(String companionKey, Escalation.Asked.TheOwner asked) {
            throw new IllegalStateException("not asked in this test");
        }

        @Override
        public <T> Future<T> onMainThread(Callable<T> work) {
            return new CompletableFuture<>();
        }

        @Override
        public boolean isMainServerThread() {
            return true;
        }

        @Override
        public Instant now() {
            return clock.instant();
        }

        @Override
        public void log(LogLine line) {
        }
    }
}
