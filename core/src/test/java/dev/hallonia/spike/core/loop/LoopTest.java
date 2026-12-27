package dev.hallonia.spike.core.loop;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/**
 * The two tools of S0.2.1 and the loop's side of the queue rules (loop contract, sections 1 and 6), on a fake game. The
 * wait timer is cut to a fifth of a second and the main thread's limit to a tenth, so no test sleeps long.
 */
class LoopTest {
    private static final Duration WAIT = Duration.ofMillis(200);
    private static final Duration HAND_OFF = Duration.ofMillis(100);
    private static final String KEY = "owner-a";

    private final FakeGame game = new FakeGame();
    private final Loop loop = new Loop(game, 16, WAIT, HAND_OFF);
    private final Loop longWait = new Loop(game, 16, Duration.ofSeconds(30), HAND_OFF);
    private final ExecutorService calls = Executors.newCachedThreadPool();

    @AfterEach
    void stopCalls() {
        calls.shutdownNow();
    }

    private String companionHere(String key) {
        game.candidates.add(key);
        return loop.companionMade(key, DecisionLines.Made.JOINED);
    }

    private void request(String key, String words) {
        loop.raise(key, new EventDetail.Request(PersonText.byOwner(words)));
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> eventIn(Map<String, Object> answer) {
        return (Map<String, Object>) answer.get("event");
    }

    /** A wait call on its own thread, with a long timer, so only what the test does next can end it in time. */
    private Future<Map<String, Object>> waitInTheBackground() throws InterruptedException {
        Future<Map<String, Object>> call = calls.submit(longWait::waitForEvent);
        long giveUp = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (!longWait.hasOpenWait() && System.nanoTime() < giveUp) {
            Thread.sleep(1);
        }
        return call;
    }

    // ---- criterion 1: an event queued is returned, with its snapshot ----

    @Test
    void aQueuedEventIsReturnedWithItsSnapshotVersionAndTimeMade() {
        String id = companionHere(KEY);
        request(KEY, "stay here while I look around");
        Map<String, Object> event = eventIn(loop.waitForEvent());
        assertEquals(id + "-1", event.get("event_id"));
        assertEquals("request", event.get("kind"));
        assertEquals("2026-12-06T10:15:30.120Z", event.get("made_at"));
        assertEquals(0L, event.get("version"));
        assertEquals(Map.of("text", "stay here while I look around", "from", "owner", "cut", false), event.get("words"));
        assertEquals(1, FakeGame.foodOf(event));
    }

    @Test
    void madeAtAlwaysHasThreeDigitsOfMilliseconds() {
        game.now = Instant.parse("2026-12-06T10:15:30Z");
        companionHere(KEY);
        request(KEY, "hello");
        assertEquals("2026-12-06T10:15:30.000Z", eventIn(loop.waitForEvent()).get("made_at"));
    }

    @Test
    void anEventIsDeliveredOnceSoTheNextWaitHasNothing() {
        companionHere(KEY);
        request(KEY, "once");
        loop.waitForEvent();
        assertEquals(Map.of("nothing_yet", true, "companion", "here"), loop.waitForEvent());
    }

    @Test
    void anEventRaisedWhileTheCallWaitsIsReturnedAtOnce() throws Exception {
        game.candidates.add(KEY);
        longWait.companionMade(KEY, DecisionLines.Made.JOINED);
        Future<Map<String, Object>> call = waitInTheBackground();
        longWait.raise(KEY, new EventDetail.Request(PersonText.byOwner("come along")));
        assertEquals("request", eventIn(call.get(5, TimeUnit.SECONDS)).get("kind"));
    }

    // ---- criterion 2: nothing yet when the timer runs out, not an error ----

    @Test
    void withNothingQueuedTheCallAnswersNothingYetHereWhenTheTimerRunsOut() {
        companionHere(KEY);
        long started = System.nanoTime();
        assertEquals(Map.of("nothing_yet", true, "companion", "here"), loop.waitForEvent());
        assertTrue(System.nanoTime() - started >= WAIT.toNanos(), "answered before the wait timer ran out");
    }

    @Test
    void withNoCompanionTheCallWaitsTheFullTimerThenAnswersNothingYetNone() {
        long started = System.nanoTime();
        assertEquals(Map.of("nothing_yet", true, "companion", "none"), loop.waitForEvent());
        assertTrue(System.nanoTime() - started >= WAIT.toNanos(), "answered before the wait timer ran out");
    }

    @Test
    void withMoreThanOneCandidateTheCallIsRefusedOnlyWhenTheTimerRunsOut() {
        companionHere("owner-a");
        companionHere("owner-b");
        request("owner-a", "not delivered while two are candidates");
        long started = System.nanoTime();
        assertEquals(Map.of("refused", "more_than_one_companion"), loop.waitForEvent());
        assertTrue(System.nanoTime() - started >= WAIT.toNanos(), "refused before the wait timer ran out");
    }

    @Test
    void aCompanionWhoseOwnerIsNotACandidateIsNotWaitedFor() {
        loop.companionMade(KEY, DecisionLines.Made.JOINED);
        request(KEY, "not a candidate");
        assertEquals(Map.of("nothing_yet", true, "companion", "none"), loop.waitForEvent());
    }

    @Test
    void aWaitingCallIsGivenWhatIsQueuedOnceTheOwnerIsBack() throws Exception {
        longWait.companionMade(KEY, DecisionLines.Made.JOINED);
        longWait.raise(KEY, new EventDetail.Request(PersonText.byOwner("asked before the second login")));
        Future<Map<String, Object>> call = waitInTheBackground();
        game.candidates.add(KEY);
        longWait.companionIsBack();
        assertEquals("request", eventIn(call.get(5, TimeUnit.SECONDS)).get("kind"));
    }

    // ---- criterion 3 and section 6: the companion ends, a second call ----

    @Test
    void aWaitingCallAnswersSessionEndedWhenItsCompanionEnds() throws Exception {
        game.candidates.add(KEY);
        longWait.companionMade(KEY, DecisionLines.Made.JOINED);
        Future<Map<String, Object>> call = waitInTheBackground();
        game.candidates.remove(KEY);
        longWait.companionEnded(KEY, DecisionLines.Ended.LEFT);
        assertEquals(Map.of("session_ended", true), call.get(5, TimeUnit.SECONDS));
    }

    @Test
    void aWaitingCallAnswersSessionEndedWhenItsCompanionIsMadeFresh() throws Exception {
        game.candidates.add(KEY);
        longWait.companionMade(KEY, DecisionLines.Made.JOINED);
        Future<Map<String, Object>> call = waitInTheBackground();
        longWait.companionEnded(KEY, DecisionLines.Ended.LEFT);
        longWait.companionMade(KEY, DecisionLines.Made.JOINED);
        assertEquals(Map.of("session_ended", true), call.get(5, TimeUnit.SECONDS));
    }

    @Test
    void whenTheCompanionEndsItsQueuedEventsAreDropped() {
        companionHere(KEY);
        request(KEY, "one");
        loop.raise(KEY, new EventDetail.NoRowMatches("unknown_word"));
        assertEquals(2, loop.companionEnded(KEY, DecisionLines.Ended.LEFT).size());
        loop.companionMade(KEY, DecisionLines.Made.JOINED);
        assertEquals(List.of(), loop.queued(KEY));
    }

    @Test
    void aSecondWaitCallReplacesTheOpenOneAtOnce() throws Exception {
        game.candidates.add(KEY);
        longWait.companionMade(KEY, DecisionLines.Made.JOINED);
        Future<Map<String, Object>> first = waitInTheBackground();
        Future<Map<String, Object>> second = calls.submit(longWait::waitForEvent);
        assertEquals(Map.of("replaced", true), first.get(5, TimeUnit.SECONDS));
        longWait.raise(KEY, new EventDetail.Request(PersonText.byOwner("for the second call")));
        assertEquals("request", eventIn(second.get(5, TimeUnit.SECONDS)).get("kind"));
    }

    // ---- event ids and versions ----

    @Test
    void aFreshCompanionOfTheSameOwnerHasANewIdAndItsVersionBackAtZero() {
        String first = companionHere(KEY);
        loop.aiOrderRaisedVersion(KEY);
        String fresh = loop.companionMade(KEY, DecisionLines.Made.JOINED);
        assertNotEquals(first, fresh);
        assertEquals(0L, loop.version(KEY));
        request(KEY, "after fresh");
        assertEquals(fresh + "-1", eventIn(loop.waitForEvent()).get("event_id"));
    }

    @Test
    void anOrderFromTheAiRaisesTheVersionAndARequestIsDeliveredWithAFreshSnapshot() {
        companionHere(KEY);
        request(KEY, "while an order lands");
        game.now = Instant.parse("2026-12-06T10:16:00Z");
        loop.aiOrderRaisedVersion(KEY);
        Map<String, Object> event = eventIn(loop.waitForEvent());
        assertEquals(1L, event.get("version"));
        assertEquals(2, FakeGame.foodOf(event), "the snapshot was not taken again at delivery");
        assertEquals("2026-12-06T10:15:30.120Z", event.get("made_at"));
    }

    @Test
    void anOrderFromTheAiDropsAQueuedGoalFinishedAndTimer() {
        companionHere(KEY);
        loop.raise(KEY, new EventDetail.GoalFinished("gather wood", EventDetail.ReasonCode.PACK_FULL, "pack full", "3 logs"));
        loop.raise(KEY, new EventDetail.Timer());
        assertEquals(2, loop.aiOrderRaisedVersion(KEY).size());
        assertEquals(List.of(), loop.queued(KEY));
    }

    @Test
    void anOrderTheOwnerTypedRaisesTheVersionDropsARequestAndRefreshesANoRowMatches() {
        companionHere(KEY);
        request(KEY, "superseded by a typed order");
        loop.raise(KEY, new EventDetail.NoRowMatches("unknown_word"));
        List<QueuedEvent> dropped = loop.typedOrderRaisedVersion(KEY, TypedOrder.of("hold", Outcome.DONE));
        assertEquals(List.of(EventKind.REQUEST), dropped.stream().map(QueuedEvent::kind).toList());
        Map<String, Object> event = eventIn(loop.waitForEvent());
        assertEquals("no_row_matches", event.get("kind"));
        assertEquals(1L, event.get("version"));
        assertEquals(3, FakeGame.foodOf(event));
    }

    @Test
    void aRefreshedEventWhoseFirstTryIsNotAnsweredIsTriedAgainAndDeliveredRefreshed() {
        companionHere(KEY);
        request(KEY, "refresh me");
        loop.aiOrderRaisedVersion(KEY);
        game.unansweredTries.set(1);
        Map<String, Object> event = eventIn(loop.waitForEvent());
        assertEquals(2, game.handOffs.get());
        assertEquals(1L, event.get("version"));
        assertEquals(2, FakeGame.foodOf(event), "not the snapshot of the second try");
        assertEquals("2026-12-06T10:15:30.120Z", event.get("made_at"));
    }

    /**
     * The companion was chosen as a candidate, and then began to wait for a second login's owner before its snapshot
     * was taken (so the game answers none, and no longer lists it). The event stays first in the queue, the wait call
     * asks the main thread once and then waits for its timer without asking again, answers that no companion is
     * there, never that the session ended, and delivers the event, refreshed, once the companion is back.
     */
    @Test
    void aCompanionThatBeginsToWaitBetweenTheChoiceAndTheSnapshotKeepsItsEventAndTheCallDoesNotSpin() {
        companionHere(KEY);
        request(KEY, "refresh me");
        loop.aiOrderRaisedVersion(KEY);
        game.beforeEachSnapshot = () -> {
            game.candidates.remove(KEY);
            game.noSnapshotOf.add(KEY);
        };
        assertEquals(Map.of("nothing_yet", true, "companion", "none"), loop.waitForEvent());
        assertEquals(1, game.handOffs.get(), "the snapshot was asked for again and again");
        assertEquals(1, loop.queued(KEY).size(), "the event is not kept");
        assertEquals(Map.of("refused", "no_companion"), loop.getStatus());
        game.beforeEachSnapshot = null;
        game.noSnapshotOf.remove(KEY);
        game.candidates.add(KEY);
        Map<String, Object> event = eventIn(loop.waitForEvent());
        assertEquals("2026-12-06T10:15:30.120Z", event.get("made_at"));
        assertEquals(1L, event.get("version"));
        assertEquals(0, loop.queued(KEY).size(), "delivered once");
    }

    @Test
    void aRefreshedEventThatNeverGetsASnapshotStaysFirstAndTheCallIsRefusedAsBusyWhenTheTimerRunsOut() {
        companionHere(KEY);
        request(KEY, "refresh me");
        loop.aiOrderRaisedVersion(KEY);
        game.mainThreadBusy = true;
        long started = System.nanoTime();
        assertEquals(Map.of("refused", "server_busy"), loop.waitForEvent());
        assertTrue(System.nanoTime() - started >= WAIT.toNanos(), "refused before the wait timer ran out");
        assertEquals(1, loop.queued(KEY).size());
        game.mainThreadBusy = false;
        Map<String, Object> event = eventIn(loop.waitForEvent());
        assertEquals("2026-12-06T10:15:30.120Z", event.get("made_at"));
        assertEquals(1L, event.get("version"));
    }

    /**
     * Loop contract, section 6: a wait call is not tied to the event it retries. Its first try times out, the
     * owner's typed order drops that request meanwhile and a new event is made: the same call delivers the new head.
     */
    @Test
    void aWaitCallWhoseRefreshedHeadIsDroppedDeliversTheNewHead() {
        game.candidates.add(KEY);
        longWait.companionMade(KEY, DecisionLines.Made.JOINED);
        longWait.raise(KEY, new EventDetail.Request(PersonText.byOwner("dropped while it is refreshed")));
        longWait.aiOrderRaisedVersion(KEY);
        game.unansweredTries.set(1);
        game.whileTheNextHandOffWaits.set(() -> {
            longWait.typedOrderRaisedVersion(KEY, TypedOrder.of("hold", Outcome.DONE));
            longWait.raise(KEY, new EventDetail.NoRowMatches("unknown_word"));
        });
        Map<String, Object> event = eventIn(longWait.waitForEvent());
        assertEquals("no_row_matches", event.get("kind"));
        assertEquals(2L, event.get("version"));
        assertEquals(1, game.handOffs.get(), "the new head, not marked, should need no hand-off");
    }

    @Test
    void aWaitCallWhoseRefreshedHeadIsDroppedRefreshesTheNewHeadWhenThatIsMarkedToo() {
        game.candidates.add(KEY);
        longWait.companionMade(KEY, DecisionLines.Made.JOINED);
        longWait.raise(KEY, new EventDetail.Request(PersonText.byOwner("dropped while it is refreshed")));
        longWait.raise(KEY, new EventDetail.NoRowMatches("unknown_word"));
        longWait.aiOrderRaisedVersion(KEY);
        game.unansweredTries.set(1);
        game.whileTheNextHandOffWaits.set(
                () -> longWait.typedOrderRaisedVersion(KEY, TypedOrder.of("hold", Outcome.DONE)));
        Map<String, Object> event = eventIn(longWait.waitForEvent());
        assertEquals("no_row_matches", event.get("kind"));
        assertEquals(2L, event.get("version"));
        assertEquals(2, game.handOffs.get());
        assertEquals(3, FakeGame.foodOf(event), "not refreshed through the hand-off");
    }

    /**
     * Each refresh is made stale by a version rise before it lands, over and over. No new hand-off is
     * started once the wait timer has run out: the call ends by its timer, with server_busy and the event still first.
     */
    @Test
    void repeatedVersionRisesDuringOneWaitEndTheCallByItsTimer() throws Exception {
        companionHere(KEY);
        request(KEY, "made stale again and again");
        loop.aiOrderRaisedVersion(KEY);
        game.afterEveryHandOff = () -> loop.aiOrderRaisedVersion(KEY);
        long started = System.nanoTime();
        Future<Map<String, Object>> call = calls.submit(loop::waitForEvent);
        try {
            assertEquals(Map.of("refused", "server_busy"), call.get(3, TimeUnit.SECONDS));
        } finally {
            game.afterEveryHandOff = null;
        }
        long tookMillis = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started);
        assertTrue(tookMillis < WAIT.toMillis() + HAND_OFF.toMillis() + 500,
                "the call took " + tookMillis + " ms, past its timer and one hand-off");
        assertEquals(1, loop.queued(KEY).size(), "the event did not stay first in the queue");
    }

    /**
     * The wait timer's deadline is read from the loop's clock, not the wall's: a clock that jumps past a 30-second timer
     * after the wait call has read its start ends it at once, with no hand-off started and the event still first. The
     * test moves the clock and sleeps nowhere.
     */
    @Test
    void aWaitTimerThatTheClockHasPassedStartsNoHandOff() {
        AtomicLong reads = new AtomicLong();
        Duration timer = Duration.ofSeconds(30);
        // The first two readings (the contact, then the timer's start) are 0; every later one is past the deadline.
        Loop onFakeClock = new Loop(game, 16, timer, HAND_OFF, LoopSettings.DEFAULTS.nudgeInterval(),
                LoopSettings.DEFAULTS.goneAfter(), LoopSettings.DEFAULTS.leaveAfter(),
                () -> reads.getAndIncrement() < 2L ? 0L : timer.toNanos() + 1L);
        game.candidates.add(KEY);
        onFakeClock.companionMade(KEY, DecisionLines.Made.JOINED);
        onFakeClock.raise(KEY, new EventDetail.Request(PersonText.byOwner("made stale before the wait")));
        onFakeClock.aiOrderRaisedVersion(KEY);
        String headBefore = onFakeClock.queued(KEY).getFirst().id();
        assertEquals(Map.of("refused", "server_busy"), onFakeClock.waitForEvent());
        assertEquals(0, game.handOffs.get(), "a hand-off was started after the timer had run out");
        assertEquals(1, onFakeClock.queued(KEY).size(), "the event did not stay first in the queue");
        assertEquals(headBefore, onFakeClock.queued(KEY).getFirst().id(), "another event is first in the queue");
        assertTrue(reads.get() >= 2L, "the loop did not read the clock it was given");
    }

    @Test
    void anEventNotMarkedForRefreshIsDeliveredWithNoHandOff() {
        companionHere(KEY);
        request(KEY, "as made");
        game.mainThreadBusy = true;
        Map<String, Object> event = eventIn(loop.waitForEvent());
        assertEquals(0, game.handOffs.get());
        assertEquals(1, FakeGame.foodOf(event));
    }

    // ---- get_status ----

    @Test
    void getStatusAnswersTheOneCandidatesSnapshotTakenNowAndTakesNothingOffTheQueue() {
        companionHere(KEY);
        request(KEY, "still queued");
        Map<String, Object> answer = loop.getStatus();
        assertEquals(Map.of("snapshot", FakeGame.snapshotNumbered(2).toMap()), answer);
        assertEquals(1, loop.queued(KEY).size());
    }

    @Test
    void getStatusWithNoCompanionIsRefused() {
        assertEquals(Map.of("refused", "no_companion"), loop.getStatus());
    }

    @Test
    void getStatusWithMoreThanOneCandidateIsRefused() {
        companionHere("owner-a");
        companionHere("owner-b");
        assertEquals(Map.of("refused", "more_than_one_companion"), loop.getStatus());
    }

    @Test
    void getStatusIsRefusedAsBusyWhenTheMainThreadDoesNotAnswerWithinTheLimit() {
        companionHere(KEY);
        game.mainThreadBusy = true;
        long started = System.nanoTime();
        assertEquals(Map.of("refused", "server_busy"), loop.getStatus());
        assertTrue(System.nanoTime() - started >= HAND_OFF.toNanos(), "refused before the limit");
    }

    @Test
    void noWaitIsOpenWhenNoCallIsInProgress() {
        assertFalse(loop.hasOpenWait());
    }

    @Test
    void anEventForACompanionTheLoopDoesNotKnowIsNotRaised() {
        assertTrue(loop.raise("nobody", new EventDetail.Timer()).isEmpty());
    }
}
