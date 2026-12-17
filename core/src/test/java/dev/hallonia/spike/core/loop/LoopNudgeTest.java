package dev.hallonia.spike.core.loop;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.hallonia.spike.core.CompanionEvents;
import dev.hallonia.spike.core.CompanionEvents.Event;
import dev.hallonia.spike.core.CompanionEvents.State;
import dev.hallonia.spike.core.CompanionEvents.Waiting;
import dev.hallonia.spike.core.Triage.JobInHand;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/**
 * E-06 row 13's clock: the interval of open point e ({@code ai-loop.nudge-minutes}, 5 by default). It starts when the AI
 * attaches and starts again at each event delivered (loop contract, section 8) and each timer made (the Epic 0 design,
 * S0.2.3); it is asked about one companion, the one the calls act on. The clock is the fake game's, moved by the test:
 * nothing here waits for minutes to pass. The wait timer is cut to a millisecond, so a wait call with nothing queued ends
 * at once.
 */
class LoopNudgeTest {
    private static final String KEY = "owner-a";
    private static final Duration FIVE_MINUTES = Duration.ofMinutes(5);
    private static final Instant T0 = Instant.parse("2026-12-06T10:15:30.120Z");

    private final FakeGame game = new FakeGame();
    private final Loop loop = new Loop(game, 16, Duration.ofMillis(1), Duration.ofMillis(100), FIVE_MINUTES);

    private void companionHere() {
        game.candidates.add(KEY);
        loop.companionMade(KEY, DecisionLines.Made.JOINED);
    }

    /** The first wait call attaches the AI (contract, section 4), at the fake's time now. */
    private void attachAt(Instant at) {
        game.now = at;
        loop.waitForEvent();
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> eventIn(Map<String, Object> answer) {
        return (Map<String, Object>) answer.get("event");
    }

    @Test
    void withNoAiEverAttachedNoTimerIsDueHoweverLongItIs() {
        companionHere();
        assertEquals(Optional.empty(), loop.nudgeDue(T0.plus(Duration.ofHours(10))));
    }

    @Test
    void attachedTheTimerIsDueWhenTheIntervalHasRunOutAndNotBefore() {
        companionHere();
        attachAt(T0);
        assertEquals(Optional.empty(), loop.nudgeDue(T0.plus(FIVE_MINUTES).minusMillis(1)));
        assertEquals(Optional.of(KEY), loop.nudgeDue(T0.plus(FIVE_MINUTES)));
    }

    /** Contract, section 8: any event delivered to the AI starts the interval again. */
    @Test
    void anEventDeliveredStartsTheIntervalAgain() {
        companionHere();
        attachAt(T0);
        Instant delivered = T0.plus(Duration.ofMinutes(3));
        game.now = delivered;
        loop.raise(KEY, new EventDetail.Request(PersonText.byOwner("come here")));
        assertEquals("request", eventIn(loop.waitForEvent()).get("kind"));
        assertEquals(Optional.empty(), loop.nudgeDue(T0.plus(FIVE_MINUTES)));
        assertEquals(Optional.empty(), loop.nudgeDue(delivered.plus(FIVE_MINUTES).minusMillis(1)));
        assertEquals(Optional.of(KEY), loop.nudgeDue(delivered.plus(FIVE_MINUTES)));
    }

    /** The Epic 0 design, S0.2.3: a timer made starts the interval again, so an undelivered one is not made every second. */
    @Test
    void aTimerMadeStartsTheIntervalAgain() {
        companionHere();
        attachAt(T0);
        Instant made = T0.plus(FIVE_MINUTES);
        game.now = made;
        loop.raise(KEY, new EventDetail.Timer());
        assertEquals(Optional.empty(), loop.nudgeDue(made.plus(FIVE_MINUTES).minusMillis(1)));
        assertEquals(Optional.of(KEY), loop.nudgeDue(made.plus(FIVE_MINUTES)));
    }

    /** A second timer merges into the queued one (contract, section 6); it still counts as made. */
    @Test
    void aTimerMergedIntoAQueuedOneStartsTheIntervalAgainToo() {
        companionHere();
        attachAt(T0);
        loop.raise(KEY, new EventDetail.Timer());
        Instant merged = T0.plus(Duration.ofMinutes(7));
        game.now = merged;
        loop.raise(KEY, new EventDetail.Timer());
        assertEquals(1, loop.queued(KEY).size());
        assertEquals(Optional.empty(), loop.nudgeDue(merged.plus(FIVE_MINUTES).minusMillis(1)));
        assertEquals(Optional.of(KEY), loop.nudgeDue(merged.plus(FIVE_MINUTES)));
    }

    /**
     * With no single candidate no timer is made and the interval is not started again; the first second there is one
     * candidate again, the interval having run out, a timer is made for it (the Epic 0 design, S0.2.3).
     */
    @Test
    void withTwoCandidatesNothingIsMadeAndWhenOneLeavesTheNextAskMakesATimer() {
        companionHere();
        attachAt(T0);
        game.candidates.add("owner-b");
        loop.companionMade("owner-b", DecisionLines.Made.JOINED);
        Instant ranOut = T0.plus(FIVE_MINUTES);
        assertEquals(Optional.empty(), loop.nudgeDue(ranOut));
        assertEquals(java.util.List.of(), loop.queued(KEY));
        game.candidates.remove("owner-b");
        loop.companionEnded("owner-b", DecisionLines.Ended.LEFT);
        Instant nextSecond = ranOut.plusSeconds(1);
        assertEquals(Optional.of(KEY), loop.nudgeDue(nextSecond));
        game.now = nextSecond;
        loop.raise(KEY, new EventDetail.Timer());
        assertEquals(EventKind.TIMER, loop.queued(KEY).getFirst().kind());
    }

    /**
     * A timer is made when it is raised, whether it is queued, merged into a queued one, or dropped as it arrives at a full
     * queue (contract, section 6, "When full"; its event_made line is written all the same, section 5): each starts the
     * interval again, so a full queue does not make one every second.
     */
    @Test
    void aTimerDroppedAsItArrivesAtAFullQueueStartsTheIntervalAgainToo() {
        Loop full = new Loop(game, 1, Duration.ofMillis(1), Duration.ofMillis(100), FIVE_MINUTES);
        game.candidates.add(KEY);
        full.companionMade(KEY, DecisionLines.Made.JOINED);
        game.now = T0;
        full.waitForEvent();
        full.raise(KEY, new EventDetail.Request(PersonText.byOwner("hold the door")));
        Instant made = T0.plus(FIVE_MINUTES);
        game.now = made;
        full.raise(KEY, new EventDetail.Timer());
        assertEquals(java.util.List.of(EventKind.REQUEST), full.queued(KEY).stream().map(QueuedEvent::kind).toList());
        assertEquals(Optional.empty(), full.nudgeDue(made.plus(FIVE_MINUTES).minusMillis(1)));
        assertEquals(Optional.of(KEY), full.nudgeDue(made.plus(FIVE_MINUTES)));
    }

    /**
     * With no snapshot of the companion nothing is made (contract, section 6: an event carries a snapshot), so the
     * interval does not start again and the next second asks again.
     */
    @Test
    void withNoSnapshotNothingIsMadeAndTheNextSecondAsksAgain() {
        companionHere();
        attachAt(T0);
        Instant ranOut = T0.plus(FIVE_MINUTES);
        game.now = ranOut;
        game.noSnapshotOf.add(KEY);
        assertTrue(loop.raise(KEY, new EventDetail.Timer()).isEmpty());
        assertEquals(java.util.List.of(), loop.queued(KEY));
        assertEquals(Optional.of(KEY), loop.nudgeDue(ranOut.plusSeconds(1)));
    }

    /** One interval, for the companion the calls act on; with no single candidate no timer is made for anyone. */
    @Test
    void withMoreThanOneCandidateOrNoneNoTimerIsDue() {
        companionHere();
        attachAt(T0);
        game.candidates.add("owner-b");
        loop.companionMade("owner-b", DecisionLines.Made.JOINED);
        assertEquals(Optional.empty(), loop.nudgeDue(T0.plus(Duration.ofHours(1))));
        game.candidates.clear();
        assertEquals(Optional.empty(), loop.nudgeDue(T0.plus(Duration.ofHours(1))));
    }

    /** The interval is the setting's: {@code nudge-minutes} 1 is 60 seconds. */
    @Test
    void theIntervalIsTheSettingsNudgeMinutes() {
        LoopSettings oneMinute = LoopSettings.read(Map.of("nudge-minutes", 1, "wait-seconds", 5), line -> { });
        Loop fromSettings = Loop.of(game, oneMinute);
        game.candidates.add(KEY);
        fromSettings.companionMade(KEY, DecisionLines.Made.JOINED);
        fromSettings.raise(KEY, new EventDetail.Request(PersonText.byOwner("hello")));
        game.now = T0;
        fromSettings.waitForEvent();
        assertEquals(Optional.empty(), fromSettings.nudgeDue(T0.plusSeconds(59)));
        assertEquals(Optional.of(KEY), fromSettings.nudgeDue(T0.plusSeconds(60)));
    }

    /**
     * S0.2.3, criterion 2: after the interval with no event delivered, the AI gets the event "timer". The clock says it is
     * due; the table answers row 13 for the companion's state; the routing gives the AI a timer; the wait call returns it.
     */
    @Test
    void afterTheIntervalWithNoEventDeliveredTheWaitingAiGetsATimer() {
        companionHere();
        attachAt(T0);
        game.now = T0.plus(FIVE_MINUTES);
        String due = loop.nudgeDue(game.now).orElseThrow();
        CompanionEvents.Decision answer = CompanionEvents.decide(Event.TIME_PASSED,
                new State(JobInHand.TIDY, true, false, Waiting.ONE_NEAR_OWNER));
        Escalation.Asked asked = Escalation.whoIsAsked(answer, Escalation.Raised.of(Event.TIME_PASSED), loop.drives(due));
        assertTrue(asked instanceof Escalation.Asked.TheAi, asked.toString());
        loop.raise(due, ((Escalation.Asked.TheAi) asked).event());
        Map<String, Object> event = eventIn(loop.waitForEvent());
        assertEquals("timer", event.get("kind"));
        assertEquals("2026-12-06T10:20:30.120Z", event.get("made_at"));
    }

    /**
     * S0.2.3, criterion 3: a no-row-matches event is escalated, never dropped. Contract, section 6, "When full": with the
     * queue holding nothing else, the next one is queued beyond the limit, and both are delivered.
     */
    @Test
    void aNoRowMatchesEscalatedToAFullQueueIsKeptAndDelivered() {
        Loop small = new Loop(game, 1, Duration.ofMillis(1), Duration.ofMillis(100), FIVE_MINUTES);
        game.candidates.add(KEY);
        small.companionMade(KEY, DecisionLines.Made.JOINED);
        small.raise(KEY, new EventDetail.NoRowMatches("owner_far", new Escalation.Asked.Nobody()));
        small.raise(KEY, new EventDetail.NoRowMatches("made_for_the_test", new Escalation.Asked.Nobody()));
        assertEquals("owner_far", eventIn(small.waitForEvent()).get("what"));
        Map<String, Object> event = eventIn(small.waitForEvent());
        assertEquals("no_row_matches", event.get("kind"));
        assertEquals("made_for_the_test", event.get("what"));
    }
}
