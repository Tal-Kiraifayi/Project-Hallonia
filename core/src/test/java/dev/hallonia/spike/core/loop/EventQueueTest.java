package dev.hallonia.spike.core.loop;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

/** One test per case of the loop contract's section 6, the queue's rules, with the expected values read from it. */
class EventQueueTest {
    private int made;

    private QueuedEvent event(EventDetail detail) {
        made++;
        return new QueuedEvent("1-" + made, detail, Instant.EPOCH.plusMillis(made), 0, FakeGame.snapshotNumbered(made));
    }

    private QueuedEvent request() {
        return event(new EventDetail.Request(PersonText.byOwner("words " + made)));
    }

    private QueuedEvent goalFinished() {
        return event(new EventDetail.GoalFinished("gather wood", EventDetail.ReasonCode.COUNT_REACHED, "count reached", "8 logs"));
    }

    private QueuedEvent timer() {
        return event(new EventDetail.Timer());
    }

    private QueuedEvent noRowMatches() {
        return event(new EventDetail.NoRowMatches("unknown_word", new Escalation.Asked.Nobody()));
    }

    private static List<String> ids(EventQueue queue) {
        return queue.events().stream().map(QueuedEvent::id).toList();
    }

    @Test
    void eventsAreDeliveredFirstInFirstOut() {
        EventQueue queue = new EventQueue(16);
        QueuedEvent first = request();
        QueuedEvent second = goalFinished();
        queue.offer(first);
        queue.offer(second);
        assertEquals(first, queue.head().orElseThrow());
        queue.remove(first);
        assertEquals(second, queue.head().orElseThrow());
    }

    @Test
    void anEventIsDeliveredOnceAndThenGone() {
        EventQueue queue = new EventQueue(16);
        QueuedEvent only = request();
        queue.offer(only);
        queue.remove(only);
        assertTrue(queue.head().isEmpty());
    }

    @Test
    void theQueueHoldsItsLongestLengthOfEvents() {
        EventQueue queue = new EventQueue(16);
        for (int i = 0; i < 16; i++) {
            assertTrue(queue.offer(request()).queued());
        }
        QueueChange seventeenth = queue.offer(request());
        assertEquals(1, seventeenth.dropped().size());
        assertEquals(16, queue.events().size());
    }

    @Test
    void whenFullTheOldestGoalFinishedOrTimerIsDroppedFirst() {
        EventQueue queue = new EventQueue(3);
        QueuedEvent req = request();
        QueuedEvent goal = goalFinished();
        QueuedEvent tick = timer();
        queue.offer(req);
        queue.offer(goal);
        queue.offer(tick);
        QueuedEvent newest = request();
        QueueChange change = queue.offer(newest);
        assertTrue(change.queued());
        assertEquals(List.of(goal), change.dropped());
        assertEquals(List.of(req.id(), tick.id(), newest.id()), ids(queue));
    }

    @Test
    void whenFullOfRequestsANewGoalFinishedIsDropped() {
        EventQueue queue = new EventQueue(2);
        queue.offer(request());
        queue.offer(noRowMatches());
        QueuedEvent goal = goalFinished();
        QueueChange change = queue.offer(goal);
        assertFalse(change.queued());
        assertEquals(List.of(goal), change.dropped());
        assertEquals(2, queue.events().size());
    }

    @Test
    void whenFullOfRequestsANewTimerIsDropped() {
        EventQueue queue = new EventQueue(1);
        queue.offer(request());
        QueuedEvent tick = timer();
        QueueChange change = queue.offer(tick);
        assertFalse(change.queued());
        assertEquals(List.of(tick), change.dropped());
    }

    @Test
    void whenFullOfRequestsANewRequestDropsTheOldestRequest() {
        EventQueue queue = new EventQueue(3);
        QueuedEvent oldest = request();
        QueuedEvent row14 = noRowMatches();
        QueuedEvent younger = request();
        queue.offer(oldest);
        queue.offer(row14);
        queue.offer(younger);
        QueuedEvent newest = request();
        QueueChange change = queue.offer(newest);
        assertTrue(change.queued());
        assertEquals(List.of(oldest), change.dropped());
        assertEquals(List.of(row14.id(), younger.id(), newest.id()), ids(queue));
    }

    @Test
    void whenFullOfRequestsANewNoRowMatchesDropsTheOldestRequest() {
        EventQueue queue = new EventQueue(2);
        QueuedEvent oldest = request();
        queue.offer(oldest);
        queue.offer(request());
        QueueChange change = queue.offer(noRowMatches());
        assertTrue(change.queued());
        assertEquals(List.of(oldest), change.dropped());
    }

    @Test
    void aNoRowMatchesIsQueuedBeyondTheLimitWhenNothingElseIsQueued() {
        EventQueue queue = new EventQueue(2);
        queue.offer(noRowMatches());
        queue.offer(noRowMatches());
        QueueChange change = queue.offer(noRowMatches());
        assertTrue(change.queued());
        assertEquals(List.of(), change.dropped());
        assertEquals(3, queue.events().size());
    }

    /**
     * Epic 0 design, S0.2.2, criterion 15; loop contract, section 6, "When full": a request arriving at a full queue that
     * holds only no-row-matches events is queued beyond the limit, as a no-row-matches is.
     */
    @Test
    void aRequestAtAFullQueueOfNoRowMatchesIsQueuedBeyondTheLimit() {
        EventQueue queue = new EventQueue(2);
        QueuedEvent first = noRowMatches();
        QueuedEvent second = noRowMatches();
        queue.offer(first);
        queue.offer(second);
        QueuedEvent req = request();
        QueueChange change = queue.offer(req);
        assertTrue(change.queued());
        assertEquals(List.of(), change.dropped());
        assertEquals(List.of(first.id(), second.id(), req.id()), ids(queue));
    }

    /** Criterion 15: at most one request is ever beyond the limit; the next one drops the oldest request, by the rule. */
    @Test
    void atMostOneRequestIsEverBeyondTheLimit() {
        EventQueue queue = new EventQueue(2);
        queue.offer(noRowMatches());
        queue.offer(noRowMatches());
        QueuedEvent beyond = request();
        queue.offer(beyond);
        QueuedEvent next = request();
        QueueChange change = queue.offer(next);
        assertTrue(change.queued());
        assertEquals(List.of(beyond), change.dropped());
        assertEquals(3, queue.events().size());
        assertEquals(1, queue.events().stream().filter(queued -> queued.kind() == EventKind.REQUEST).count());
    }

    /**
     * The queue's answer lets the caller tell an event made and dropped at once from one queued (S0.2.5 writes the
     * {@code event_made} line before the {@code event_dropped} line for the first), and from a timer merged.
     */
    @Test
    void theAnswerTellsMadeAndDroppedAtOnceFromQueuedAndFromMerged() {
        EventQueue full = new EventQueue(1);
        full.offer(request());
        QueuedEvent goal = goalFinished();
        QueueChange droppedAtOnce = full.offer(goal);
        assertFalse(droppedAtOnce.queued());
        assertTrue(droppedAtOnce.droppedAsItArrived());
        QueueChange queued = new EventQueue(1).offer(request());
        assertTrue(queued.queued());
        assertFalse(queued.droppedAsItArrived());
        EventQueue timers = new EventQueue(4);
        timers.offer(timer());
        QueueChange merged = timers.offer(timer());
        assertFalse(merged.queued());
        assertFalse(merged.droppedAsItArrived());
    }

    @Test
    void timersMergeSoAtMostOneIsQueued() {
        EventQueue queue = new EventQueue(16);
        QueuedEvent first = timer();
        queue.offer(first);
        QueueChange change = queue.offer(timer());
        assertFalse(change.queued());
        assertEquals(List.of(), change.dropped());
        assertEquals(List.of(first.id()), ids(queue));
    }

    @Test
    void requestsGoalsFinishedAndNoRowMatchesAreNeverMerged() {
        EventQueue queue = new EventQueue(16);
        queue.offer(request());
        queue.offer(request());
        queue.offer(goalFinished());
        queue.offer(goalFinished());
        queue.offer(noRowMatches());
        queue.offer(noRowMatches());
        assertEquals(6, queue.events().size());
    }

    @Test
    void afterAnAiOrderGoalsFinishedAndTimersAreDroppedAndTheRestRefreshed() {
        EventQueue queue = new EventQueue(16);
        QueuedEvent req = request();
        QueuedEvent goal = goalFinished();
        QueuedEvent tick = timer();
        QueuedEvent row14 = noRowMatches();
        List.of(req, goal, tick, row14).forEach(queue::offer);
        assertEquals(List.of(goal, tick), queue.afterAiOrder());
        assertEquals(List.of(req.id(), row14.id()), ids(queue));
        assertTrue(req.needsRefresh());
        assertTrue(row14.needsRefresh());
    }

    @Test
    void afterATypedOrderARequestIsDroppedAndANoRowMatchesRefreshed() {
        EventQueue queue = new EventQueue(16);
        QueuedEvent req = request();
        QueuedEvent row14 = noRowMatches();
        queue.offer(req);
        queue.offer(row14);
        assertEquals(List.of(req), queue.afterTypedOrder());
        assertEquals(List.of(row14.id()), ids(queue));
        assertTrue(row14.needsRefresh());
    }

    /** N5 says "when an order comes in between", whoever gave it; section 6 names the AI's. Flagged in the report. */
    @Test
    void afterATypedOrderGoalsFinishedAndTimersAreDroppedToo() {
        EventQueue queue = new EventQueue(16);
        QueuedEvent goal = goalFinished();
        QueuedEvent tick = timer();
        queue.offer(goal);
        queue.offer(tick);
        assertEquals(List.of(goal, tick), queue.afterTypedOrder());
        assertTrue(queue.head().isEmpty());
    }

    @Test
    void whenTheCompanionEndsEverythingQueuedIsDroppedANoRowMatchesIncluded() {
        EventQueue queue = new EventQueue(16);
        QueuedEvent req = request();
        QueuedEvent row14 = noRowMatches();
        queue.offer(req);
        queue.offer(row14);
        assertEquals(List.of(req, row14), queue.clear());
        assertTrue(queue.head().isEmpty());
    }
}
