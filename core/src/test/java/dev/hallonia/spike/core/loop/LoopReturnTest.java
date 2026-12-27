package dev.hallonia.spike.core.loop;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import dev.hallonia.spike.core.Presence;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;

/**
 * Slice 1b (the persistence design, section 6; the owner, 2026-12-26: "AI app or command (Recommended)"): a
 * companion put away because its AI app stayed away also comes back when the app talks again. A contact makes a
 * request only if one companion is put away at that moment; it names that owner and the number of that putting away;
 * the request is carried out on the main server thread at the next second and used up. The expected values are the
 * page's rules, not a run.
 */
class LoopReturnTest {
    private static final String KEY = "owner-a";
    private static final String OTHER = "owner-b";
    private static final Duration GONE_AFTER = Duration.ofSeconds(120);
    private static final Duration LEAVE_AFTER = Duration.ofSeconds(200);
    private static final Instant T0 = Instant.parse("2026-12-26T10:15:30.120Z");

    private final FakeGame game = new FakeGame();
    private final AtomicLong monotonic = new AtomicLong();
    private final Loop loop = new Loop(game, 16, Duration.ofMillis(1), Duration.ofMillis(100), Duration.ofMinutes(5),
            GONE_AFTER, LEAVE_AFTER, System::nanoTime, monotonic::get);

    private void at(Instant time) {
        game.now = time;
        monotonic.set(Duration.between(T0, time).toNanos());
    }

    private void companionHere(String key) {
        game.candidates.add(key);
        loop.companionMade(key, DecisionLines.Made.JOINED);
    }

    /** The AI drove them, went gone, and they left; the game then says they are put away by this number. */
    private void putAway(String key, long number) {
        at(T0);
        loop.waitForEvent();
        at(T0.plus(GONE_AFTER));
        loop.askWhetherGone(game.now);
        at(T0.plus(LEAVE_AFTER));
        assertEquals(Optional.of(key), loop.askWhetherToLeave());
        loop.companionPutAway(key, number);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> eventOf(Map<String, Object> answer) {
        return (Map<String, Object>) answer.get("event");
    }

    @Test
    void aWaitCallWhileOneIsPutAwayAsksForItsReturnByOwnerAndNumber() {
        companionHere(KEY);
        putAway(KEY, 7);
        at(T0.plusSeconds(300));
        loop.heardFrom();
        loop.waitForEvent();
        assertEquals(List.of(), game.broughtBack, "carried out on the main thread's second, not in the call");
        loop.askWhetherToReturn();
        assertEquals(List.of(KEY + "#7"), game.broughtBack);
    }

    /**
     * {@code /companion fresh} while put away ends it and makes a new one that is here: the request a contact just made
     * stays and is carried out by its old number, which the session no longer has (see CompanionSessionPortsTest), and
     * a contact after it asks for nothing: the fresh one is here, not put away.
     */
    @Test
    void aFreshCompanionAfterARequestIsHereAndTheRequestBringsNobodyBack() {
        companionHere(KEY);
        putAway(KEY, 4);
        loop.heardFrom();
        loop.companionEnded(KEY, DecisionLines.Ended.FRESH);
        loop.companionMade(KEY, DecisionLines.Made.FRESH);
        loop.askWhetherToReturn();
        assertEquals(List.of(KEY + "#4"), game.broughtBack, "the request, by the number of the putting away that ended");
        loop.heardFrom();
        loop.askWhetherToReturn();
        assertEquals(List.of(KEY + "#4"), game.broughtBack, "a contact after it: the fresh one is not put away");
    }

    /** The wait call that follows its arrival moves the time on but asks for nothing: the state may have changed. */
    @Test
    void aWaitToolRunningAfterItsArrivalAsksForNothingAfterARenumbering() {
        companionHere(KEY);
        putAway(KEY, 1);
        loop.heardFrom();
        loop.companionPutAway(KEY, 2);
        loop.waitForEvent();
        loop.askWhetherToReturn();
        assertEquals(List.of(KEY + "#1"), game.broughtBack, "only the arrival's request, of the old number");
    }

    @Test
    void aWaitToolRunningAfterAnArrivalWhileLeavingAsksForNothingOnceTheyArePutAway() {
        companionHere(KEY);
        at(T0);
        loop.waitForEvent();
        at(T0.plus(GONE_AFTER));
        loop.askWhetherGone(game.now);
        at(T0.plus(LEAVE_AFTER));
        assertEquals(Optional.of(KEY), loop.askWhetherToLeave());
        loop.heardFrom();
        loop.companionPutAway(KEY, 1);
        loop.waitForEvent();
        loop.askWhetherToReturn();
        assertEquals(List.of(), game.broughtBack, "no message came after they were put away");
    }

    @Test
    void anyOtherMessageIsContactToo() {
        companionHere(KEY);
        putAway(KEY, 2);
        loop.heardFrom();
        loop.askWhetherToReturn();
        assertEquals(List.of(KEY + "#2"), game.broughtBack);
    }

    @Test
    void aRequestIsUsedUpByTheSecondThatCarriesItOutAndManyContactsMakeOne() {
        companionHere(KEY);
        putAway(KEY, 2);
        loop.heardFrom();
        loop.heardFrom();
        loop.waitForEvent();
        loop.askWhetherToReturn();
        loop.askWhetherToReturn();
        assertEquals(List.of(KEY + "#2"), game.broughtBack);
    }

    /** A live body in another world is alive, not beside its owner. */
    @Test
    void besideItsOwnerNeedsTheOwnerWithinSixteenBlocks() {
        companionHere(KEY);
        putAway(KEY, 1);
        game.snapshotBlocksAway = null;
        loop.companionCameBack(KEY);
        assertEquals(false, eventOf(loop.waitForEvent()).get("beside_owner"), "owner in another world");
        loop.companionPutAway(KEY, 2);
        game.snapshotBlocksAway = 40.0;
        loop.companionCameBack(KEY);
        assertEquals(false, eventOf(loop.waitForEvent()).get("beside_owner"), "40 blocks away");
        loop.companionPutAway(KEY, 3);
        game.snapshotBlocksAway = 16.0;
        loop.companionCameBack(KEY);
        assertEquals(true, eventOf(loop.waitForEvent()).get("beside_owner"), "16 horizontal blocks away");
    }

    /** The transition does not depend on the snapshot: one that throws leaves them back and the
     * notice due: the test itself gets nothing yet on its first wait, then one delivery, not one event_made (N7). */
    @Test
    void aSnapshotThatThrowsAtTheReturnLeavesThemBackAndTheNoticeDue() {
        companionHere(KEY);
        putAway(KEY, 1);
        java.util.concurrent.atomic.AtomicInteger throwing = new java.util.concurrent.atomic.AtomicInteger(1);
        game.beforeEachSnapshot = () -> {
            if (throwing.getAndDecrement() > 0) {
                throw new IllegalStateException("the owner's location could not be read");
            }
        };
        loop.companionCameBack(KEY);
        assertEquals(Answers.nothingYet(Answers.HERE), loop.waitForEvent(), "no notice yet, they are a candidate");
        loop.askWhetherToReturn();
        Map<String, Object> event = eventOf(loop.waitForEvent());
        assertEquals("returned", event.get("kind"));
        assertEquals(1L, event.get("version"), "one version");
        loop.askWhetherToReturn();
        assertEquals(Answers.nothingYet(Answers.HERE), loop.waitForEvent(), "told once");
    }

    /** An AI that goes away before it hears of the return does not lose the notice: it is due again (N7). */
    @Test
    void aStopBeforeTheFirstWaitDoesNotLoseTheNotice() {
        companionHere(KEY);
        putAway(KEY, 1);
        at(T0.plusSeconds(300));
        loop.waitForEvent();
        loop.companionCameBack(KEY);
        loop.stop();
        loop.askWhetherToReturn();
        assertEquals("returned", eventOf(loop.waitForEvent()).get("kind"));
        assertEquals(Answers.nothingYet(Answers.HERE), loop.waitForEvent(), "once");
    }

    /** A {@code stop} is deliberate: it ends the count and asks for no return, put away or not. */
    @Test
    void aStopWhilePutAwayMakesNoRequest() {
        companionHere(KEY);
        putAway(KEY, 3);
        loop.stop();
        loop.askWhetherToReturn();
        assertEquals(List.of(), game.broughtBack);
        loop.heardFrom();
        loop.askWhetherToReturn();
        assertEquals(List.of(KEY + "#3"), game.broughtBack, "the next message does");
    }

    /** The contact's return raises the version once, as a come's does, and the telling is queued once. */
    @Test
    void aReturnByContactRaisesTheVersionOnceAndQueuesOneTelling() {
        companionHere(KEY);
        putAway(KEY, 1);
        loop.companionCameBack(KEY);
        loop.typedReturn(KEY, new TypedOrder("come", Map.of(), Outcome.DONE));
        assertEquals(1, loop.queued(KEY).size());
        assertEquals(1L, loop.queued(KEY).getFirst().version(), "one come, one version");
    }

    @Test
    void aContactWithNobodyPutAwayAsksForNothing() {
        companionHere(KEY);
        loop.heardFrom();
        loop.waitForEvent();
        loop.askWhetherToReturn();
        assertEquals(List.of(), game.broughtBack);
    }

    /** The step that decides the leave marks them; a call after it counts as contact and asks for nothing. */
    @Test
    void aContactWhileTheyAreStillLeavingAsksForNothingAndTheNextOneDoes() {
        companionHere(KEY);
        at(T0);
        loop.waitForEvent();
        at(T0.plus(GONE_AFTER));
        loop.askWhetherGone(game.now);
        game.whileTheyLeave = () -> {
            loop.waitForEvent();
            loop.heardFrom();
        };
        at(T0.plus(LEAVE_AFTER));
        loop.askWhetherToLeave();
        loop.askWhetherToReturn();
        assertEquals(List.of(), game.broughtBack, "leaving: nothing asked");
        loop.companionPutAway(KEY, 1);
        loop.heardFrom();
        loop.askWhetherToReturn();
        assertEquals(List.of(KEY + "#1"), game.broughtBack, "put away: the next one asks");
    }

    /** The loop's own guard: a game that always brings back is asked for nothing by a contact while they leave. */
    @Test
    void aContactWhileLeavingMakesNoRequestEvenForAGameThatAlwaysBringsBack() {
        companionHere(KEY);
        at(T0);
        loop.waitForEvent();
        at(T0.plus(GONE_AFTER));
        loop.askWhetherGone(game.now);
        at(T0.plus(LEAVE_AFTER));
        assertEquals(Optional.of(KEY), loop.askWhetherToLeave());
        game.bringsBack = true;
        loop.heardFrom();
        loop.waitForEvent();
        loop.askWhetherToReturn();
        assertEquals(List.of(), game.broughtBack);
    }

    @Test
    void withSeveralPutAwayAContactBringsBackNone() {
        companionHere(KEY);
        companionHere(OTHER);
        loop.companionPutAway(KEY, 1);
        loop.companionPutAway(OTHER, 2);
        loop.heardFrom();
        loop.waitForEvent();
        loop.askWhetherToReturn();
        assertEquals(List.of(), game.broughtBack);
    }

    /** One of two comes back by its owner's own word: the other is then the one put away, and a contact asks for it. */
    @Test
    void ifOneOfTwoIsBackAContactAsksForTheOtherOne() {
        companionHere(KEY);
        companionHere(OTHER);
        loop.companionPutAway(KEY, 1);
        loop.companionPutAway(OTHER, 2);
        loop.companionCameBack(KEY);
        loop.heardFrom();
        loop.askWhetherToReturn();
        assertEquals(List.of(OTHER + "#2"), game.broughtBack);
    }

    /** A contact from before a leave brings back no later one: the request keeps its number, the session says no. */
    @Test
    void aRequestKeepsTheNumberItWasMadeUnderAndIsDroppedWhenItIsReturnedInBetween() {
        companionHere(KEY);
        loop.companionPutAway(KEY, 1);
        loop.heardFrom();
        loop.companionCameBack(KEY);
        loop.companionPutAway(KEY, 2);
        loop.askWhetherToReturn();
        assertEquals(List.of(), game.broughtBack, "the first one's request went with its return");
    }

    @Test
    void aRequestLeftByAnEndedCompanionNamesTheOldNumberNotTheNewOnes() {
        companionHere(KEY);
        loop.companionPutAway(KEY, 1);
        loop.heardFrom();
        loop.companionEnded(KEY, DecisionLines.Ended.LEFT);
        companionHere(KEY);
        loop.companionPutAway(KEY, 5);
        loop.askWhetherToReturn();
        assertEquals(List.of(KEY + "#1"), game.broughtBack, "the game finds no putting away 1, and does nothing");
    }

    @Test
    void theReturnTellsTheAiAppOnceOnItsFirstWaitCallAfterwards() {
        companionHere(KEY);
        putAway(KEY, 1);
        loop.companionCameBack(KEY);
        Map<String, Object> event = eventOf(loop.waitForEvent());
        assertEquals("returned", event.get("kind"));
        assertEquals("ai_app_silent", event.get("left_because"));
        assertEquals(true, event.get("jobs_dropped"));
        assertEquals(true, event.get("beside_owner"));
        assertEquals(1L, event.get("version"), "the version the return raised");
        assertEquals(Answers.nothingYet(Answers.HERE), loop.waitForEvent(), "once");
    }

    /** "Beside its owner" only if a body stands there: a dead one, or one with no ground, is read as what it is. */
    @Test
    void besideItsOwnerIsSaidOnlyIfABodyStandsThere() {
        companionHere(KEY);
        putAway(KEY, 1);
        game.snapshotPresence = Presence.NOT_ARRIVED;
        loop.companionCameBack(KEY);
        Map<String, Object> event = eventOf(loop.waitForEvent());
        assertEquals(false, event.get("beside_owner"));
        @SuppressWarnings("unchecked")
        Map<String, Object> companion = (Map<String, Object>) ((Map<String, Object>) event.get("snapshot"))
                .get("companion");
        assertEquals("arriving", companion.get("state"));
    }

    /** The log does not contradict what was sent: made leaves beside_owner out, sent has it as the AI was told. */
    @Test
    void theLogShowsBesideOwnerOnlyAsSent() {
        companionHere(KEY);
        putAway(KEY, 1);
        game.snapshotPresence = Presence.NOT_ARRIVED;
        loop.companionCameBack(KEY);
        game.snapshotPresence = Presence.HERE;
        Map<String, Object> told = eventOf(loop.waitForEvent());
        LogLine made = game.logged.stream().filter(l -> l.kind() == LogLine.Kind.EVENT_MADE).findFirst().orElseThrow();
        LogLine sent = game.logged.stream().filter(l -> l.kind() == LogLine.Kind.EVENT_SENT).findFirst().orElseThrow();
        assertFalse(made.fields().containsKey("beside_owner"));
        assertEquals(told.get("beside_owner"), sent.fields().get("beside_owner"));
        assertEquals(true, sent.fields().get("beside_owner"));
    }

    /** The body is made by the companion's own tick after the return: the event takes its snapshot when it is sent. */
    @Test
    void theSnapshotIsTakenWhenTheEventIsSentNotWhenItIsMade() {
        companionHere(KEY);
        putAway(KEY, 1);
        game.snapshotPresence = Presence.NOT_ARRIVED;
        loop.companionCameBack(KEY);
        game.snapshotPresence = Presence.HERE;
        assertEquals(true, eventOf(loop.waitForEvent()).get("beside_owner"));
    }

    /** A word the owner types after the return, a hold, raises the version once more; the telling stays. */
    @Test
    void anOrderTheOwnerTypedAfterTheReturnDoesNotTakeTheTellingAway() {
        companionHere(KEY);
        putAway(KEY, 1);
        loop.companionCameBack(KEY);
        loop.typedOrderRaisedVersion(KEY, new TypedOrder("hold", Map.of(), Outcome.DONE));
        Map<String, Object> event = eventOf(loop.waitForEvent());
        assertEquals("returned", event.get("kind"));
        assertEquals(2L, event.get("version"), "the version and the snapshot are current as it is sent");
    }

    @Test
    void theTellingIsDeliveredOnceWhoeverAskedForTheReturn() {
        companionHere(KEY);
        putAway(KEY, 1);
        loop.heardFrom();
        loop.askWhetherToReturn();
        loop.companionCameBack(KEY);
        assertEquals(1, loop.queued(KEY).size(), "one telling, not one for the request and one for the return");
    }

    /** The same game line: the telling is a game-made event, tier 0. */
    @Test
    void theTellingIsLoggedAsMadeByTheGame() {
        companionHere(KEY);
        putAway(KEY, 1);
        loop.companionCameBack(KEY);
        LogLine made = game.logged.stream().filter(line -> line.kind() == LogLine.Kind.EVENT_MADE).findFirst()
                .orElseThrow();
        assertEquals(LogLine.Tier.GAME, made.tier());
        assertEquals("returned", made.fields().get("kind"));
    }
}
