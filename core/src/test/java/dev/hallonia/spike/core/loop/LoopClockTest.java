package dev.hallonia.spike.core.loop;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

/**
 * M10 (issue 126): every duration the loop counts, the wait timer, the hand-off limit and the retry interval (loop
 * contract, sections 1 and 6), runs on the one {@link LoopClock} the loop is given. The tests move a {@link
 * FakeLoopClock} and sleep nowhere: they wait for the clock's slices (it counts them), and a hand-off the main thread
 * never answers records the timeout it was asked to wait, so a call that bypassed the clock fails for certain.
 * No test here can hang: each has a real limit.
 */
@Timeout(value = 60, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
class LoopClockTest {
    private static final String KEY = "owner-a";
    private static final long REAL_SECONDS = 10;
    private static final Duration WATCHDOG = Duration.ofSeconds(REAL_SECONDS);
    /** The hand-off limit, and so the interval between two tries to refresh an event ({@link HandOff#LIMIT}). */
    private static final long RETRY_NANOS = HandOff.LIMIT.toNanos();

    private final FakeGame game = new FakeGame();
    private final FakeLoopClock clock = new FakeLoopClock();
    private final Loop loop = new Loop(game, LoopSettings.DEFAULTS, clock);
    private final ExecutorService calls = Executors.newCachedThreadPool(runnable -> {
        Thread thread = new Thread(runnable, "loop-clock-test-call");
        thread.setDaemon(true);
        return thread;
    });
    private ExecutorService mainThread;

    @AfterEach
    void stop() {
        calls.shutdownNow();
        if (mainThread != null) {
            mainThread.shutdownNow();
        }
    }

    private String companionHere() {
        game.candidates.add(KEY);
        return loop.companionMade(KEY, DecisionLines.Made.JOINED);
    }

    /** Waits until the clock has had {@code more} slices waited, with its time frozen. */
    private void slicesGoBy(long more) throws InterruptedException {
        clock.awaitSlices(clock.slices() + more);
    }

    /** Every timeout the hand-off asked of the main thread's future is a slice of the clock, never the whole limit. */
    private void assertTheClockWasUsed() {
        assertTrue(!game.waitedFor.isEmpty(), "the hand-off never waited");
        game.waitedFor.forEach(nanos -> assertTrue(nanos <= 1_000_000L, nanos + " ns bypassed the clock"));
    }

    @Test
    void aHandOffTheMainThreadNeverAnswersEndsWhenTheClockPassesItsLimit() throws Exception {
        game.mainThreadBusy = true;
        // Longer than the real watchdog, so a limit counted on the system's time would not end within it.
        Duration limit = Duration.ofSeconds(60);
        HandOff handOff = new HandOff(game, limit, clock);
        Future<Optional<Integer>> call = calls.submit(() -> handOff.run(() -> 1));
        clock.awaitSlices(3);
        assertTrue(!call.isDone(), "the hand-off ended with the time frozen");
        assertTheClockWasUsed();
        clock.advance(limit);
        assertEquals(Optional.empty(), call.get(REAL_SECONDS, TimeUnit.SECONDS));
    }

    @Test
    void aWaitCallWithNothingToDeliverEndsWhenTheClockPassesItsTimer() throws Exception {
        companionHere();
        Future<Map<String, Object>> call = calls.submit(loop::waitForEvent);
        clock.awaitSlices(3);
        assertTrue(!call.isDone(), "the wait ended with the time frozen");
        clock.advance(LoopSettings.DEFAULTS.waitLimit());
        assertEquals(Answers.nothingYet(Answers.HERE), call.get(REAL_SECONDS, TimeUnit.SECONDS));
    }

    /** The main thread takes the work up only after the 2-second limit: it must not then apply it. */
    @Test
    void anOrderTheMainThreadReachesAfterTheLimitIsNotApplied() throws Exception {
        mainThread = Executors.newSingleThreadExecutor();
        game.mainThread = mainThread;
        String companion = companionHere();
        loop.raise(KEY, new EventDetail.Request(PersonText.byOwner("words")));
        @SuppressWarnings("unchecked")
        String id = (String) ((Map<String, Object>) loop.waitForEvent().get("event")).get("event_id");
        CountDownLatch release = new CountDownLatch(1);
        CountDownLatch begun = new CountDownLatch(1);
        game.onTheMainThreadFirst.set(() -> {
            begun.countDown();
            try {
                release.await(REAL_SECONDS, TimeUnit.SECONDS);
            } catch (InterruptedException stopped) {
                Thread.currentThread().interrupt();
            }
        });
        Map<String, Object> inputs = new HashMap<>();
        inputs.put("event_id", id);
        inputs.put("word", "hold");
        long before = clock.slices();
        Future<Map<String, Object>> call = calls.submit(() -> loop.giveOrder(inputs));
        assertTrue(begun.await(REAL_SECONDS, TimeUnit.SECONDS), "the main thread never took the work up");
        clock.awaitSlices(before + 2);
        assertTrue(!call.isDone(), "the order was answered with the time frozen");
        clock.advance(HandOff.LIMIT);
        assertEquals(Map.of("refused", "server_busy"), call.get(REAL_SECONDS, TimeUnit.SECONDS));
        release.countDown();
        mainThread.submit(() -> { }).get(REAL_SECONDS, TimeUnit.SECONDS);
        assertEquals(List.of(), game.applied, "applied after the answer said server_busy");
        assertEquals(companion, id.substring(0, id.indexOf('-')), "the event is not the companion's");
        assertEquals("done", loop.giveOrder(inputs).get("outcome"));
    }

    // ---- the retry of a refresh the main thread refused at once ----

    /** A wait call whose first event needs a fresh snapshot, with the game refusing every submission at once. */
    private Future<Map<String, Object>> aWaitCallWhoseHandOffsAreRefused() throws InterruptedException {
        companionHere();
        loop.raise(KEY, new EventDetail.Request(PersonText.byOwner("made stale before the wait")));
        loop.aiOrderRaisedVersion(KEY);
        game.schedulingFails = true;
        Future<Map<String, Object>> call = calls.submit(loop::waitForEvent);
        clock.awaitSlices(1);
        return call;
    }

    private void endTheWait(Future<Map<String, Object>> call) throws Exception {
        clock.advance(LoopSettings.DEFAULTS.waitLimit());
        assertEquals(Map.of("refused", "server_busy"), call.get(REAL_SECONDS, TimeUnit.SECONDS));
    }

    @Test
    void withTheTimeFrozenAndNoSignalAFlaggedEventIsSubmittedOnceHoweverManySlicesGoBy() throws Exception {
        Future<Map<String, Object>> call = aWaitCallWhoseHandOffsAreRefused();
        slicesGoBy(20);
        assertEquals(1, game.handOffs.get(), "submitted again at the end of a slice, with no time passed");
        endTheWait(call);
    }

    @Test
    void justBelowTheRetryTimeItIsStillOneSubmissionAndAtItTwo() throws Exception {
        Future<Map<String, Object>> call = aWaitCallWhoseHandOffsAreRefused();
        clock.advanceNanos(RETRY_NANOS - 1L);
        slicesGoBy(5);
        assertEquals(1, game.handOffs.get(), "tried again before the retry time");
        clock.advanceNanos(1L);
        long at = clock.slices();
        clock.awaitSlices(at + 3);
        assertEquals(2, game.handOffs.get(), "not tried again at the retry time");
        endTheWait(call);
    }

    @Test
    void aChangeToTheQueueEndsTheWaitAtOnceForARetry() throws Exception {
        Future<Map<String, Object>> call = aWaitCallWhoseHandOffsAreRefused();
        slicesGoBy(3);
        assertEquals(1, game.handOffs.get());
        loop.raise(KEY, new EventDetail.Request(PersonText.byOwner("changes the queue")));
        clock.awaitSlices(clock.slices() + 3);
        assertEquals(2, game.handOffs.get(), "a change to the queue did not wake the call");
        endTheWait(call);
    }

    @Test
    void aNewerWaitCallReplacesTheWaiterAtOnce() throws Exception {
        Future<Map<String, Object>> older = aWaitCallWhoseHandOffsAreRefused();
        slicesGoBy(3);
        Future<Map<String, Object>> newer = calls.submit(loop::waitForEvent);
        assertEquals(Answers.replaced(), older.get(REAL_SECONDS, TimeUnit.SECONDS));
        endTheWait(newer);
    }

    @Test
    void anInterruptedWaiterAnswersAsWhenItsTimerRunsOut() throws Exception {
        companionHere();
        loop.raise(KEY, new EventDetail.Request(PersonText.byOwner("made stale before the wait")));
        loop.aiOrderRaisedVersion(KEY);
        game.schedulingFails = true;
        AtomicReference<Map<String, Object>> answer = new AtomicReference<>();
        Thread waiter = new Thread(() -> answer.set(loop.waitForEvent()), "loop-clock-test-waiter");
        waiter.setDaemon(true);
        waiter.start();
        clock.awaitSlices(2);
        waiter.interrupt();
        waiter.join(TimeUnit.SECONDS.toMillis(REAL_SECONDS));
        assertEquals(Map.of("refused", "server_busy"), answer.get());
    }

    // ---- a clock nobody moves, on which time passes only in the waits, as the headless checks' clock ----

    private Loop onAClockThatOnlyWaitsMove() {
        LoopSettings defaults = LoopSettings.DEFAULTS;
        return new Loop(game, 16, Duration.ofMillis(60), Duration.ofMillis(20), defaults.nudgeInterval(),
                defaults.goneAfter(), defaults.leaveAfter(), new SteppedLoopClock());
    }

    @Test
    void onAClockNobodyMovesAnEmptyWaitCallEndsOnItsTimer() {
        Loop stepped = onAClockThatOnlyWaitsMove();
        game.candidates.add(KEY);
        stepped.companionMade(KEY, DecisionLines.Made.JOINED);
        assertEquals(Answers.nothingYet(Answers.HERE),
                assertTimeoutPreemptively(WATCHDOG, stepped::waitForEvent, "the wait never ended"));
    }

    @Test
    void onAClockNobodyMovesAHandOffTheMainThreadNeverAnswersEndsAtItsLimit() {
        Loop stepped = onAClockThatOnlyWaitsMove();
        game.candidates.add(KEY);
        stepped.companionMade(KEY, DecisionLines.Made.JOINED);
        game.mainThreadBusy = true;
        assertEquals(Map.of("refused", "server_busy"),
                assertTimeoutPreemptively(WATCHDOG, stepped::getStatus, "the hand-off never ended"));
    }

    @Test
    void onAClockNobodyMovesAWaitCallWhoseHandOffsAreRefusedEndsOnItsTimer() {
        Loop stepped = onAClockThatOnlyWaitsMove();
        game.candidates.add(KEY);
        stepped.companionMade(KEY, DecisionLines.Made.JOINED);
        stepped.raise(KEY, new EventDetail.Request(PersonText.byOwner("made stale before the wait")));
        stepped.aiOrderRaisedVersion(KEY);
        game.schedulingFails = true;
        assertEquals(Map.of("refused", "server_busy"),
                assertTimeoutPreemptively(WATCHDOG, stepped::waitForEvent, "the retries never ended"));
    }
}
