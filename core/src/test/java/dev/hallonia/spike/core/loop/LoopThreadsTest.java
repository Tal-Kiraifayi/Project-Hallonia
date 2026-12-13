package dev.hallonia.spike.core.loop;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * A wait call in the middle of a hand-off, with the main server thread a thread of its own, as on a server (loop contract,
 * section 6, "Threads"). The wait call lets its lock go for the hand-off, so the main thread can make events, end a
 * companion or take a second wait call meanwhile, and a hand-off that can never be answered ends the
 * call rather than spinning.
 */
class LoopThreadsTest {
    private static final String KEY = "owner-a";
    private static final Duration WAIT = Duration.ofMillis(600);
    private static final Duration HAND_OFF = Duration.ofMillis(150);
    private static final long JOIN_SECONDS = 5;

    private final FakeGame game = new FakeGame();
    private final Loop loop = new Loop(game, 16, WAIT, HAND_OFF);
    private final ExecutorService calls = Executors.newCachedThreadPool();

    @BeforeEach
    void aRequestMarkedForRefresh() {
        game.mainThread = Executors.newSingleThreadExecutor();
        game.candidates.add(KEY);
        loop.companionMade(KEY, DecisionLines.Made.JOINED);
        loop.raise(KEY, new EventDetail.Request(PersonText.byOwner("refresh me")));
        loop.aiOrderRaisedVersion(KEY);
    }

    @AfterEach
    void stopThreads() {
        calls.shutdownNow();
        game.mainThread.shutdownNow();
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> eventIn(Map<String, Object> answer) {
        return (Map<String, Object>) answer.get("event");
    }

    @Test
    void theMainThreadCanMakeAnEventWhileAWaitCallIsInTheMiddleOfAHandOff() throws Exception {
        game.onTheMainThreadFirst.set(() -> loop.raise(KEY,
                new EventDetail.NoRowMatches("unknown_word", new Escalation.Asked.Nobody())));
        Future<Map<String, Object>> call = calls.submit(loop::waitForEvent);
        Map<String, Object> event = eventIn(call.get(JOIN_SECONDS, TimeUnit.SECONDS));
        assertEquals("request", event.get("kind"));
        assertEquals(1L, event.get("version"));
        assertEquals(1, loop.queued(KEY).size(), "the event made meanwhile is not queued");
    }

    /** The companion ends while its event is refreshed; the snapshot is never asked for, and the call ends. */
    @Test
    void aCompanionEndedInTheMiddleOfAHandOffEndsTheWaitCall() throws Exception {
        game.onTheMainThreadFirst.set(() -> {
            game.candidates.remove(KEY);
            game.endedKeys.add(KEY);
            loop.companionEnded(KEY, DecisionLines.Ended.LEFT);
        });
        Future<Map<String, Object>> call = calls.submit(loop::waitForEvent);
        assertEquals(Map.of("session_ended", true), call.get(JOIN_SECONDS, TimeUnit.SECONDS));
    }

    @Test
    void aSecondWaitCallMadeInTheMiddleOfAHandOffReplacesTheFirst() throws Exception {
        AtomicReference<Map<String, Object>> second = new AtomicReference<>();
        game.onTheMainThreadFirst.set(() -> second.set(loop.waitForEvent()));
        Future<Map<String, Object>> first = calls.submit(loop::waitForEvent);
        assertEquals(Map.of("replaced", true), first.get(JOIN_SECONDS, TimeUnit.SECONDS));
    }

    // ---- a hand-off that cannot be answered ----

    @Test
    void getStatusIsRefusedAsBusyWhenWorkCannotBeHandedToTheMainThread() {
        game.schedulingFails = true;
        assertEquals(Map.of("refused", "server_busy"), loop.getStatus());
    }

    @Test
    void getStatusIsRefusedAsBusyWhenTheWorkHandedOverIsCancelled() {
        game.cancelsWork = true;
        assertEquals(Map.of("refused", "server_busy"), loop.getStatus());
    }

    @Test
    void aWaitCallThatCannotHandItsRefreshOverAnswersBusyWhenTheTimerRunsOut() throws Exception {
        game.schedulingFails = true;
        Future<Map<String, Object>> call = calls.submit(loop::waitForEvent);
        assertEquals(Map.of("refused", "server_busy"), call.get(JOIN_SECONDS, TimeUnit.SECONDS));
        assertEquals(1, loop.queued(KEY).size(), "the event did not stay first in the queue");
    }

    /** An interrupted wait call (the listener stopping) stops trying at once, and answers as when the timer runs out. */
    @Test
    void anInterruptedWaitCallStopsTryingAndAnswersAsWhenTheTimerRunsOut() throws Exception {
        Loop longWait = new Loop(game, 16, Duration.ofSeconds(30), HAND_OFF);
        longWait.companionMade(KEY, DecisionLines.Made.JOINED);
        longWait.raise(KEY, new EventDetail.Request(PersonText.byOwner("refresh me")));
        longWait.aiOrderRaisedVersion(KEY);
        game.interruptsTheCaller = true;
        Future<Map<String, Object>> call = calls.submit(longWait::waitForEvent);
        assertEquals(Map.of("refused", "server_busy"), call.get(JOIN_SECONDS, TimeUnit.SECONDS));
        assertEquals(1, longWait.queued(KEY).size(), "the event did not stay first in the queue");
    }
}
