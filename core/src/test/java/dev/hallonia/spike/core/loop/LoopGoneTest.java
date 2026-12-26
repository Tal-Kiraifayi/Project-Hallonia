package dev.hallonia.spike.core.loop;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.hallonia.spike.core.Presence;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/**
 * Story S0.2.4 of the Epic 0 design, "The AI goes away", in the core: "gone" by {@code stop} and by the clock (loop
 * contract, section 4, with N3's {@code ai-loop.gone-after-seconds}); the owner's line of open point f2, once for each
 * change from attached to gone; N7, what happens to events still queued; and attaching again. The clock is the fake
 * game's, moved by the test, and the once-a-second question is asked by the test: nothing here waits for minutes to
 * pass.
 *
 * <p>The owner's line is the design's, open point f2, in the form the owner confirmed on 2026-12-08 ("They/them
 * (Recommended)"): "Ranger's AI has gone. They keep their last order." The fake game names its companion Ranger.
 */
class LoopGoneTest {
    private static final String KEY = "owner-a";
    private static final String GONE_LINE = "Ranger's AI has gone. They keep their last order.";
    private static final Duration FIVE_MINUTES = Duration.ofMinutes(5);
    /** N3: 120 seconds, the setting's default. */
    private static final Duration GONE_AFTER = Duration.ofSeconds(120);
    private static final Duration HAND_OFF = Duration.ofMillis(100);
    private static final Instant T0 = Instant.parse("2026-12-06T10:15:30.120Z");
    private static final Map<String, Object> STOPPED = Map.of("stopped", true);

    private final FakeGame game = new FakeGame();
    /** A wait call with nothing queued ends at once. */
    private final Loop loop = new Loop(game, 16, Duration.ofMillis(1), HAND_OFF, FIVE_MINUTES, GONE_AFTER);
    private final ExecutorService calls = Executors.newCachedThreadPool();

    @AfterEach
    void stopCalls() {
        calls.shutdownNow();
    }

    private void companionHere() {
        game.candidates.add(KEY);
        loop.companionMade(KEY, DecisionLines.Made.JOINED);
    }

    /** A wait call arrives at the fake's time {@code at}: the first attaches the AI (contract, section 4). */
    private void waitCallAt(Instant at) {
        game.now = at;
        loop.waitForEvent();
    }

    /** Put on the queue directly: a request, a goal finished, a timer, and two no-row-matches. */
    private void queueOneOfEachKind() {
        loop.raise(KEY, new EventDetail.Request(PersonText.byOwner("come and look")));
        loop.raise(KEY, new EventDetail.GoalFinished("gather wood", EventDetail.ReasonCode.COUNT_REACHED,
                "they have the logs", "They picked up 8 logs."));
        loop.raise(KEY, new EventDetail.Timer());
        loop.raise(KEY, new EventDetail.NoRowMatches("new_order"), new Escalation.Asked.TheOwner("craft"));
        loop.raise(KEY, new EventDetail.NoRowMatches("made_for_the_test"));
    }

    // ---- gone by stop ----

    @Test
    void stopAnswersStoppedAndMarksTheAiGoneAtOnce() {
        companionHere();
        waitCallAt(T0);
        assertTrue(loop.drives(KEY));
        assertEquals(STOPPED, loop.stop());
        assertFalse(loop.isAttached());
        assertFalse(loop.drives(KEY));
    }

    // ---- gone by the clock ----

    @Test
    void goneByTheClockAtTheLimitAndNotOneSecondBefore() {
        companionHere();
        waitCallAt(T0);
        assertEquals(List.of(), loop.askWhetherGone(T0.plus(GONE_AFTER).minusSeconds(1)));
        assertEquals(List.of(), loop.askWhetherGone(T0.plus(GONE_AFTER).minusMillis(1)));
        assertTrue(loop.isAttached());
        List<WentAway> went = loop.askWhetherGone(T0.plus(GONE_AFTER));
        assertEquals(List.of(WentAway.Why.NO_CALL), went.stream().map(WentAway::why).toList());
        assertFalse(loop.isAttached());
    }

    /** Contract, section 4 (Proposed): the time is counted from the arrival of the last wait call. */
    @Test
    void theTimeIsCountedFromTheArrivalOfTheLastWaitCall() {
        companionHere();
        waitCallAt(T0);
        Instant later = T0.plusSeconds(100);
        waitCallAt(later);
        assertEquals(List.of(), loop.askWhetherGone(T0.plus(GONE_AFTER)));
        assertEquals(List.of(), loop.askWhetherGone(later.plus(GONE_AFTER).minusMillis(1)));
        assertEquals(1, loop.askWhetherGone(later.plus(GONE_AFTER)).size());
    }

    @Test
    void notGoneWhileAWaitCallIsOpenHoweverLong() throws Exception {
        Loop longWait = new Loop(game, 16, Duration.ofSeconds(30), HAND_OFF, FIVE_MINUTES, GONE_AFTER);
        game.candidates.add(KEY);
        longWait.companionMade(KEY, DecisionLines.Made.JOINED);
        game.now = T0;
        Future<Map<String, Object>> open = calls.submit(longWait::waitForEvent);
        untilAWaitIsOpen(longWait);
        assertEquals(List.of(), longWait.askWhetherGone(T0.plus(Duration.ofHours(10))));
        assertTrue(longWait.isAttached());
        longWait.raise(KEY, new EventDetail.Request(PersonText.byOwner("that ends the call")));
        assertTrue(open.get(5, TimeUnit.SECONDS).containsKey("event"));
        assertEquals(1, longWait.askWhetherGone(T0.plus(Duration.ofHours(10))).size(),
                "counted from the call's arrival");
    }

    /** The limit is the setting's: {@code gone-after-seconds} 60, the least it takes. */
    @Test
    void theLimitIsTheSettingsGoneAfterSeconds() {
        LoopSettings sixty = LoopSettings.read(Map.of("gone-after-seconds", 60, "wait-seconds", 5), line -> { });
        Loop fromSettings = Loop.of(game, sixty);
        game.candidates.add(KEY);
        fromSettings.companionMade(KEY, DecisionLines.Made.JOINED);
        fromSettings.raise(KEY, new EventDetail.Request(PersonText.byOwner("so the wait call ends at once")));
        game.now = T0;
        fromSettings.waitForEvent();
        assertEquals(List.of(), fromSettings.askWhetherGone(T0.plusSeconds(59)));
        assertEquals(1, fromSettings.askWhetherGone(T0.plusSeconds(60)).size());
    }

    @Test
    void neverGoneByTheClockWhenNoAiEverAttached() {
        companionHere();
        assertEquals(List.of(), loop.askWhetherGone(T0.plus(Duration.ofHours(10))));
    }

    // ---- the owner's line, open point f2 ----

    @Test
    void goneByStopTheOwnerIsToldTheLineOnce() {
        companionHere();
        waitCallAt(T0);
        loop.stop();
        loop.askWhetherGone(T0.plusSeconds(1));
        assertEquals(List.of(GONE_LINE), game.told);
        loop.askWhetherGone(T0.plusSeconds(2));
        loop.askWhetherGone(T0.plus(Duration.ofHours(1)));
        assertEquals(List.of(GONE_LINE), game.told);
    }

    @Test
    void goneByTheClockTheOwnerIsToldTheLineOnce() {
        companionHere();
        waitCallAt(T0);
        loop.askWhetherGone(T0.plus(GONE_AFTER));
        loop.askWhetherGone(T0.plus(GONE_AFTER).plusSeconds(1));
        loop.askWhetherGone(T0.plus(Duration.ofHours(1)));
        assertEquals(List.of(GONE_LINE), game.told);
    }

    /**
     * Open point f: if no AI was ever attached, nothing; {@code stop} then answers the same and nothing else happens.
     */
    @Test
    void withNoAiEverAttachedNoLineAndStopAnswersStoppedAndChangesNothing() {
        companionHere();
        loop.raise(KEY, new EventDetail.Request(PersonText.byOwner("queued directly, before any AI")));
        assertEquals(STOPPED, loop.stop());
        assertEquals(List.of(), loop.askWhetherGone(T0.plus(Duration.ofHours(10))));
        assertEquals(List.of(), game.told);
        assertEquals(List.of(), game.askedOwner);
        assertEquals(1, loop.queued(KEY).size());
        assertFalse(loop.isAttached());
    }

    @Test
    void stopWhenAlreadyGoneAnswersStoppedAndNothingElseHappens() {
        companionHere();
        waitCallAt(T0);
        loop.stop();
        loop.askWhetherGone(T0.plusSeconds(1));
        loop.raise(KEY, new EventDetail.Request(PersonText.byOwner("queued directly, while gone")));
        assertEquals(STOPPED, loop.stop());
        assertEquals(List.of(), loop.askWhetherGone(T0.plusSeconds(2)));
        assertEquals(List.of(GONE_LINE), game.told);
        assertEquals(1, loop.queued(KEY).size());
    }

    /** "Only if that owner is online": a companion exists only while its owner is online. */
    @Test
    void noLineWhenTheOwnerHasLeftByTheTimeTheChangeIsCarriedOut() {
        companionHere();
        waitCallAt(T0);
        loop.stop();
        game.candidates.remove(KEY);
        loop.companionEnded(KEY, DecisionLines.Ended.LEFT);
        assertEquals(1, loop.askWhetherGone(T0.plusSeconds(1)).size());
        assertEquals(List.of(), game.told);
    }

    @Test
    void noLineWhenNoCompanionIsThereAsTheAiGoes() {
        companionHere();
        waitCallAt(T0);
        game.candidates.remove(KEY);
        loop.companionEnded(KEY, DecisionLines.Ended.LEFT);
        loop.askWhetherGone(T0.plus(GONE_AFTER));
        assertFalse(loop.isAttached());
        assertEquals(List.of(), game.told);
    }

    /**
     * The AI drives the one candidate only (contract, section 1; {@link Loop#drives}). With two, it drives neither, so
     * neither owner is told that their companion's AI has gone.
     */
    @Test
    void noLineWhenTheAiDroveNoCompanionAsItWent() {
        companionHere();
        waitCallAt(T0);
        game.candidates.add("owner-b");
        loop.companionMade("owner-b", DecisionLines.Made.JOINED);
        loop.stop();
        loop.askWhetherGone(T0.plusSeconds(1));
        assertEquals(List.of(), game.told);
    }

    /** The companion made fresh after the AI went: its owner is still online, and is told. */
    @Test
    void theOwnerIsToldThoughTheirCompanionWasMadeFreshMeanwhile() {
        companionHere();
        waitCallAt(T0);
        loop.stop();
        loop.companionMade(KEY, DecisionLines.Made.JOINED);
        loop.askWhetherGone(T0.plusSeconds(1));
        assertEquals(List.of(GONE_LINE), game.told);
    }

    // ---- a wait call open when stop comes ----

    @Test
    void aWaitCallOpenWhenStopComesAnswersAsItsTimerSaysAndDoesNotAttachAgain() throws Exception {
        Duration wait = Duration.ofMillis(300);
        Loop timed = new Loop(game, 16, wait, HAND_OFF, FIVE_MINUTES, GONE_AFTER);
        game.candidates.add(KEY);
        timed.companionMade(KEY, DecisionLines.Made.JOINED);
        game.now = T0;
        long started = System.nanoTime();
        Future<Map<String, Object>> open = calls.submit(timed::waitForEvent);
        untilAWaitIsOpen(timed);
        assertEquals(STOPPED, timed.stop());
        assertEquals(Map.of("nothing_yet", true, "companion", "here"), open.get(5, TimeUnit.SECONDS));
        assertTrue(System.nanoTime() - started >= wait.toNanos(), "answered before its timer ran out");
        assertFalse(timed.isAttached());
        timed.askWhetherGone(T0.plusSeconds(1));
        assertEquals(List.of(GONE_LINE), game.told);
    }

    // ---- N7: events still queued when the AI goes ----

    @Test
    void n7EveryQueuedEventIsDroppedAndANoRowMatchesGoesToTheOwnerAsRow14DoesWithNoAi() {
        companionHere();
        waitCallAt(T0);
        queueOneOfEachKind();
        List<String> queuedIds = loop.queued(KEY).stream().map(QueuedEvent::id).toList();
        loop.stop();
        assertEquals(List.of(), loop.queued(KEY));
        List<WentAway> went = loop.askWhetherGone(T0.plusSeconds(1));
        assertEquals(1, went.size());
        assertEquals(WentAway.Why.STOP, went.getFirst().why());
        assertEquals(Optional.of(KEY), went.getFirst().companion());
        assertEquals(queuedIds.subList(0, 3), went.getFirst().dropped().stream().map(QueuedEvent::id).toList());
        assertEquals(List.of(new Escalation.Asked.TheOwner("craft")), game.askedOwner);
        assertEquals(List.of(GONE_LINE), game.told);
    }

    /** The gone line first, then the kept no-row-matches, as the owner meets them in chat. */
    @Test
    void n7TheGoneLineComesBeforeTheKeptNoRowMatches() {
        companionHere();
        waitCallAt(T0);
        queueOneOfEachKind();
        loop.stop();
        loop.askWhetherGone(T0.plusSeconds(1));
        assertEquals(List.of(GONE_LINE, new Escalation.Asked.TheOwner("craft")), game.toldAndAsked);
    }

    /**
     * Contract, section 6: row 14 is escalated, never dropped. A no-row-matches the game made for the AI, which went as
     * it was made (stop on the listener's thread between the route's question and the queue), goes where row 14 sends
     * it with no AI. Staged by stopping as the event's snapshot is taken.
     */
    @Test
    void aNoRowMatchesMadeForTheAiAsTheAiGoesGoesToTheOwnerInstead() {
        companionHere();
        waitCallAt(T0);
        game.beforeEachSnapshot = loop::stop;
        loop.raiseIfDriven(KEY, new EventDetail.NoRowMatches("new_order"), new Escalation.Asked.TheOwner("craft"));
        game.beforeEachSnapshot = null;
        assertEquals(List.of(), loop.queued(KEY));
        assertEquals(List.of(new Escalation.Asked.TheOwner("craft")), game.askedOwner);
    }

    /** The same case through the entry point the game uses, for what {@code whoIsAsked} said: its owner fallback is kept. */
    @Test
    void aTheAiAnswerMadeForTheAiAsTheAiGoesKeepsItsOwnerFallback() {
        companionHere();
        waitCallAt(T0);
        game.beforeEachSnapshot = loop::stop;
        loop.raiseIfDriven(KEY, new Escalation.Asked.TheAi(new EventDetail.NoRowMatches("new_order"),
                new Escalation.Asked.TheOwner("craft")));
        game.beforeEachSnapshot = null;
        assertEquals(List.of(), loop.queued(KEY));
        assertEquals(List.of(new Escalation.Asked.TheOwner("craft")), game.askedOwner);
    }

    @Test
    void n7AppliesToGoneByTheClockToo() {
        companionHere();
        waitCallAt(T0);
        queueOneOfEachKind();
        List<WentAway> went = loop.askWhetherGone(T0.plus(GONE_AFTER));
        assertEquals(WentAway.Why.NO_CALL, went.getFirst().why());
        assertEquals(3, went.getFirst().dropped().size());
        assertEquals(List.of(), loop.queued(KEY));
        assertEquals(List.of(new Escalation.Asked.TheOwner("craft")), game.askedOwner);
    }

    /** Contract, section 6: what a no-row-matches asked about ends with its companion, so nobody is asked. */
    @Test
    void n7ANoRowMatchesWhoseCompanionEndedMeanwhileGoesToNobody() {
        companionHere();
        waitCallAt(T0);
        queueOneOfEachKind();
        loop.stop();
        loop.companionMade(KEY, DecisionLines.Made.JOINED);
        loop.askWhetherGone(T0.plusSeconds(1));
        assertEquals(List.of(), game.askedOwner);
    }

    /**
     * An event the game makes for the AI as the AI goes, on the listener's thread, is not queued: whether an AI drives
     * the companion is judged under the lock that queues the event. Staged by stopping as the event's snapshot is
     * taken.
     */
    @Test
    void anEventMadeForTheAiAsTheAiGoesIsNotQueued() {
        companionHere();
        waitCallAt(T0);
        game.beforeEachSnapshot = loop::stop;
        assertEquals(Optional.empty(), loop.raiseIfDriven(KEY, new EventDetail.Timer()));
        waitCallAt(T0.plusSeconds(1));
        assertEquals(AskRule.Answer.NOT_RAISED, loop.request(KEY, "come here", Presence.HERE));
        game.beforeEachSnapshot = null;
        assertEquals(List.of(), loop.queued(KEY));
    }

    // ---- attaching again ----

    @Test
    void theNextWaitCallAttachesAgainTheNudgeStartsAgainAndNothingQueuedBeforeSurvives() {
        companionHere();
        waitCallAt(T0);
        queueOneOfEachKind();
        loop.stop();
        loop.askWhetherGone(T0.plusSeconds(1));
        Instant back = T0.plus(Duration.ofMinutes(4));
        waitCallAt(back);
        assertTrue(loop.isAttached());
        assertTrue(loop.drives(KEY));
        assertEquals(Optional.empty(), loop.nudgeDue(T0.plus(FIVE_MINUTES)));
        assertEquals(Optional.empty(), loop.nudgeDue(back.plus(FIVE_MINUTES).minusMillis(1)));
        assertEquals(Optional.of(KEY), loop.nudgeDue(back.plus(FIVE_MINUTES)));
        assertEquals(List.of(), loop.queued(KEY));
        loop.raise(KEY, new EventDetail.Request(PersonText.byOwner("a new one")));
        @SuppressWarnings("unchecked")
        Map<String, Object> first = (Map<String, Object>) loop.waitForEvent().get("event");
        assertEquals(Map.of("text", "a new one", "from", "owner", "cut", false), first.get("words"));
        assertEquals(List.of(GONE_LINE), game.told, "attaching again says nothing to the owner");
    }

    @Test
    void theLineIsToldOnceForEachChangeFromAttachedToGone() {
        companionHere();
        waitCallAt(T0);
        loop.stop();
        loop.askWhetherGone(T0.plusSeconds(1));
        Instant back = T0.plusSeconds(10);
        waitCallAt(back);
        loop.askWhetherGone(back.plus(GONE_AFTER));
        assertEquals(List.of(GONE_LINE, GONE_LINE), game.told);
    }

    private static void untilAWaitIsOpen(Loop on) throws InterruptedException {
        long giveUp = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (!on.hasOpenWait() && System.nanoTime() < giveUp) {
            Thread.sleep(1);
        }
        assertTrue(on.hasOpenWait(), "no wait call was open within 5 seconds");
    }
}
