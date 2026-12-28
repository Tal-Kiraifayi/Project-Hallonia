package dev.hallonia.spike.core.loop;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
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
 * The owner's ruling of 2026-12-25 for the AI app closed mid-play, "1, for up to 200sec then 2" (keep the last order,
 * then leave), with its count "At the last contact (Recommended)" (2026-12-26; issue 420). The companion the AI drove
 * leaves when the AI is gone by the contract's rule (section 4) and 200 seconds have passed since the app was
 * last heard from, at that limit and not before; the default gone-after time is 120, so the "gone" line comes first. The clock is
 * the fake game's, moved by the test, and the once-a-second questions are asked by the test in the plugin's order:
 * gone, then leave.
 */
class LoopLeaveTest {
    private static final String KEY = "owner-a";
    private static final String GONE_LINE = "Ranger's AI has gone. They keep their last order.";
    private static final String LEAVES = "leaves:" + KEY;
    private static final Duration GONE_AFTER = Duration.ofSeconds(120);
    private static final Duration LEAVE_AFTER = Duration.ofSeconds(200);
    private static final Instant T0 = Instant.parse("2026-12-26T10:15:30.120Z");
    /**
     * A wait timer no test reaches: the stepped clock is set to times far past a 30-second timer while a wait call is
     * open, and the call must stay open until the test ends it.
     */
    private static final Duration NO_TIMER = Duration.ofDays(365);

    private final FakeGame game = new FakeGame();
    /** The monotonic clock the count runs on, moved with the game's wall clock by {@link #at}; never by real time. */
    private final SteppedLoopClock monotonic = new SteppedLoopClock();
    /** A wait call with nothing queued ends at once. */
    private final Loop loop = loopWith(Duration.ofMillis(1), GONE_AFTER, LEAVE_AFTER);
    private final ExecutorService calls = Executors.newCachedThreadPool();

    private Loop loopWith(Duration waitLimit, Duration goneAfter, Duration leaveAfter) {
        return new Loop(game, 16, waitLimit, Duration.ofMillis(100), Duration.ofMinutes(5), goneAfter, leaveAfter,
                monotonic);
    }

    /** Both clocks to {@code time}: the wall clock the game reads and the monotonic one the count runs on. */
    private void at(Instant time) {
        game.now = time;
        monotonic.set(Duration.between(T0, time).toNanos());
    }

    @AfterEach
    void stopCalls() {
        calls.shutdownNow();
    }

    /**
     * Until a wait call is open at {@code to}, at most 5 seconds of real time; a call that has already ended (a fault
     * in it) is passed on at once, so that a fault cannot hang the suite.
     */
    private static void untilOpen(Loop to, Future<?> call) throws Exception {
        long giveUp = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (!to.hasOpenWait()) {
            if (call.isDone()) {
                call.get();
                throw new AssertionError("the wait call ended before one was seen open");
            }
            if (System.nanoTime() > giveUp) {
                throw new AssertionError("no wait call was open within 5 seconds");
            }
            Thread.sleep(5);
        }
    }

    private void companionHere() {
        game.candidates.add(KEY);
        loop.companionMade(KEY, DecisionLines.Made.JOINED);
    }

    private void waitCallAt(Instant time) {
        at(time);
        loop.waitForEvent();
    }

    /** Another message than a wait call arrives at {@code at}: a ping, a status call, anything the app sends. */
    private void heardAt(Instant time) {
        at(time);
        loop.heardFrom();
    }

    /** One run of the plugin's once-a-second task at {@code at}: whether gone, then whether to leave. */
    private Optional<String> secondAt(Instant time) {
        at(time);
        loop.askWhetherGone(time);
        return loop.askWhetherToLeave();
    }

    @Test
    void leavesTwoHundredSecondsAfterTheLastContactAndNotOneMillisecondBefore() {
        companionHere();
        waitCallAt(T0);
        assertEquals(Optional.empty(), secondAt(T0.plus(GONE_AFTER)));
        assertEquals(List.of(GONE_LINE), game.told, "gone first, at 120");
        assertEquals(Optional.empty(), secondAt(T0.plus(LEAVE_AFTER).minusMillis(1)));
        assertEquals(List.of(), game.leftPlay);
        assertEquals(Optional.of(KEY), secondAt(T0.plus(LEAVE_AFTER)));
        assertEquals(List.of(KEY), game.leftPlay);
    }

    /** The loop tells no line as they leave: the game does, once they are put away. It is asked once. */
    @Test
    void theGameIsAskedOnceToPutThemAwayAndTheLoopTellsNoLineOfItsOwn() {
        companionHere();
        waitCallAt(T0);
        secondAt(T0.plus(GONE_AFTER));
        secondAt(T0.plus(LEAVE_AFTER));
        secondAt(T0.plus(LEAVE_AFTER).plusSeconds(1));
        secondAt(T0.plus(Duration.ofHours(1)));
        assertEquals(List.of(GONE_LINE), game.told);
        assertEquals(List.of(GONE_LINE, LEAVES), game.toldAndAsked);
    }

    /** The count is from the app's last contact, not from the "gone" line. */
    @Test
    void theCountStartsAtTheLastContactNotAtTheGoneLine() {
        companionHere();
        waitCallAt(T0);
        secondAt(T0.plus(GONE_AFTER).plusSeconds(30));
        assertEquals(List.of(), game.leftPlay, "30 seconds after the gone line is 150 from the contact");
        assertEquals(Optional.of(KEY), secondAt(T0.plus(LEAVE_AFTER)));
    }

    /** A contact while the count runs stops it: the 200 seconds are counted again from that contact. */
    @Test
    void aContactDuringTheCountMovesTheLeavingOn() {
        companionHere();
        waitCallAt(T0);
        secondAt(T0.plus(GONE_AFTER));
        Instant ping = T0.plusSeconds(150);
        heardAt(ping);
        assertEquals(Optional.empty(), secondAt(T0.plus(LEAVE_AFTER)));
        assertEquals(Optional.empty(), secondAt(ping.plus(LEAVE_AFTER).minusMillis(1)));
        assertEquals(Optional.of(KEY), secondAt(ping.plus(LEAVE_AFTER)));
    }

    /** A wait call attaches the AI again: no leaving while attached; the count starts afresh when it goes again. */
    @Test
    void aWaitCallAfterGoneAttachesAgainAndEndsTheCount() {
        companionHere();
        waitCallAt(T0);
        secondAt(T0.plus(GONE_AFTER));
        Instant back = T0.plusSeconds(150);
        waitCallAt(back);
        assertTrue(loop.isAttached());
        assertEquals(Optional.empty(), secondAt(T0.plus(LEAVE_AFTER)));
        assertEquals(Optional.empty(), secondAt(back.plus(GONE_AFTER).minusMillis(1)));
        assertTrue(loop.isAttached(), "not gone yet, so not leaving");
        assertEquals(Optional.empty(), secondAt(back.plus(GONE_AFTER)));
        assertFalse(loop.isAttached());
        assertEquals(Optional.empty(), secondAt(back.plus(LEAVE_AFTER).minusMillis(1)));
        assertEquals(Optional.of(KEY), secondAt(back.plus(LEAVE_AFTER)));
        assertEquals(List.of(GONE_LINE, GONE_LINE), game.told);
    }

    /** The AI that is quiet but connected: a wait call that is open is contact, however long, and nothing leaves. */
    @Test
    void notWhileAWaitCallIsOpenHoweverLong() throws Exception {
        Loop longWait = loopWith(NO_TIMER, GONE_AFTER, LEAVE_AFTER);
        game.candidates.add(KEY);
        longWait.companionMade(KEY, DecisionLines.Made.JOINED);
        at(T0);
        Future<?> open = calls.submit(longWait::waitForEvent);
        untilOpen(longWait, open);
        at(T0.plus(Duration.ofHours(10)));
        longWait.askWhetherGone(game.now);
        assertEquals(Optional.empty(), longWait.askWhetherToLeave());
        assertTrue(longWait.isAttached());
        assertEquals(List.of(), game.leftPlay);
        longWait.raise(KEY, new EventDetail.Request(PersonText.byOwner("that ends the call")));
        open.get(5, TimeUnit.SECONDS);
    }

    /**
     * Contract, section 4: "gone" is no wait call open and none arrived for the gone time, counted from the arrival of
     * the last. A second wait call that takes the first one's place keeps one open: nothing is told at 300 seconds.
     */
    @Test
    void aSecondWaitCallThatTakesOverLeavesNoMomentWithNoneOpen() throws Exception {
        Loop longWait = loopWith(NO_TIMER, GONE_AFTER, LEAVE_AFTER);
        game.candidates.add(KEY);
        longWait.companionMade(KEY, DecisionLines.Made.JOINED);
        at(T0);
        Future<Map<String, Object>> first = calls.submit(longWait::waitForEvent);
        untilOpen(longWait, first);
        at(T0.plusSeconds(300));
        Future<Map<String, Object>> second = calls.submit(longWait::waitForEvent);
        assertEquals(Answers.replaced(), first.get(5, TimeUnit.SECONDS), "the first gives way to the newer call");
        assertTrue(longWait.hasOpenWait(), "the second is open");
        longWait.askWhetherGone(game.now);
        assertEquals(Optional.empty(), longWait.askWhetherToLeave());
        assertEquals(List.of(), game.told, "nothing told at 300 seconds");
        assertEquals(List.of(), game.leftPlay);
        assertTrue(longWait.isAttached());
        longWait.raise(KEY, new EventDetail.Request(PersonText.byOwner("that ends the call")));
        second.get(5, TimeUnit.SECONDS);
    }

    /**
     * The other side of the same rule: when the first call ends and no other is open, the last arrival was 300
     * seconds ago, so "gone" is told and the companion leaves in the same question, as the contract counts.
     */
    @Test
    void aWaitCallThatEndsWithNoOtherOpenLeavesTheCountToRunFromItsArrival() throws Exception {
        Loop longWait = loopWith(NO_TIMER, GONE_AFTER, LEAVE_AFTER);
        game.candidates.add(KEY);
        longWait.companionMade(KEY, DecisionLines.Made.JOINED);
        at(T0);
        Future<Map<String, Object>> first = calls.submit(longWait::waitForEvent);
        untilOpen(longWait, first);
        at(T0.plusSeconds(300));
        longWait.raise(KEY, new EventDetail.Request(PersonText.byOwner("that ends the call")));
        first.get(5, TimeUnit.SECONDS);
        assertFalse(longWait.hasOpenWait(), "no other wait call is open");
        longWait.askWhetherGone(game.now);
        assertEquals(Optional.of(KEY), longWait.askWhetherToLeave());
        assertEquals(List.of(GONE_LINE), game.told, "gone, 300 seconds after the last arrival");
        assertEquals(List.of(GONE_LINE, LEAVES), game.toldAndAsked);
        assertFalse(longWait.isAttached());
    }

    /** Both must hold: the time since the last contact alone does not make a companion leave while attached. */
    @Test
    void notWhileTheAiIsNotGoneEvenWhenTheTimeHasPassed() {
        Loop slowToGo = loopWith(Duration.ofMillis(1), Duration.ofSeconds(600), LEAVE_AFTER);
        game.candidates.add(KEY);
        slowToGo.companionMade(KEY, DecisionLines.Made.JOINED);
        at(T0);
        slowToGo.waitForEvent();
        at(T0.plus(LEAVE_AFTER).plusSeconds(100));
        slowToGo.askWhetherGone(game.now);
        assertEquals(Optional.empty(), slowToGo.askWhetherToLeave());
        assertTrue(slowToGo.isAttached());
        assertEquals(List.of(), game.leftPlay);
        Instant gone = T0.plusSeconds(600);
        at(gone);
        slowToGo.askWhetherGone(gone);
        assertEquals(Optional.of(KEY), slowToGo.askWhetherToLeave(), "gone, and over 200 since the contact");
        assertEquals(List.of(GONE_LINE, LEAVES), game.toldAndAsked);
    }

    /**
     * {@code stop} is a deliberate call: the companion keeps the last order as on main (N10), however long. Only silence
     * leads to leaving; an app that calls again after the stop and then falls silent is counted afresh.
     */
    @Test
    void aStopIsNotTheAppClosedAndTheCompanionKeepsTheLastOrder() {
        companionHere();
        waitCallAt(T0);
        Instant stopped = T0.plusSeconds(30);
        at(stopped);
        loop.stop();
        assertEquals(Optional.empty(), secondAt(stopped.plus(LEAVE_AFTER)));
        assertEquals(Optional.empty(), secondAt(stopped.plus(Duration.ofHours(10))));
        assertEquals(List.of(GONE_LINE), game.told);
        assertEquals(List.of(), game.leftPlay);
        Instant back = stopped.plus(Duration.ofHours(11));
        heardAt(back);
        assertEquals(Optional.empty(), secondAt(back.plusSeconds(500)), "a contact that is no wait call");
        Instant waited = back.plusSeconds(600);
        waitCallAt(waited);
        assertEquals(Optional.empty(), secondAt(waited.plus(GONE_AFTER)));
        assertEquals(Optional.of(KEY), secondAt(waited.plus(LEAVE_AFTER)));
        assertEquals(List.of(GONE_LINE, GONE_LINE), game.told);
    }

    /**
     * A stop that comes once the AI is gone by silence ends the count that silence began: the companion keeps the last
     * order (N10). The app that waits again after that and falls silent is counted afresh.
     */
    @Test
    void aStopAfterTheAiHasGoneBySilenceEndsTheCountToo() {
        companionHere();
        waitCallAt(T0);
        assertEquals(Optional.empty(), secondAt(T0.plus(GONE_AFTER)));
        Instant stopped = T0.plusSeconds(150);
        at(stopped);
        assertEquals(Answers.stopped(), loop.stop());
        assertEquals(Optional.empty(), secondAt(stopped.plus(LEAVE_AFTER)), "200 seconds after the stop");
        assertEquals(Optional.empty(), secondAt(stopped.plus(Duration.ofHours(10))));
        assertEquals(List.of(), game.leftPlay);
        assertEquals(List.of(GONE_LINE), game.told, "gone once");
        Instant waited = stopped.plus(Duration.ofHours(11));
        waitCallAt(waited);
        assertEquals(Optional.empty(), secondAt(waited.plus(GONE_AFTER)));
        assertEquals(Optional.of(KEY), secondAt(waited.plus(LEAVE_AFTER)));
    }

    /** The AI drove them from its first wait call, also when the owner goes for a second login within that second. */
    @Test
    void aSecondLoginBeforeTheFirstLookAfterTheAttachDoesNotHideWhomTheAiDrove() {
        companionHere();
        waitCallAt(T0);
        game.candidates.remove(KEY);
        assertEquals(Optional.empty(), secondAt(T0.plus(GONE_AFTER)));
        assertFalse(loop.isAttached());
        game.candidates.add(KEY);
        assertEquals(Optional.empty(), secondAt(T0.plusSeconds(160)));
        assertEquals(Optional.of(KEY), secondAt(T0.plus(LEAVE_AFTER)));
    }

    /** As above, for a companion made once the AI had attached: the event delivered for them says whom it drives. */
    @Test
    void aSecondLoginBeforeTheFirstLookAfterADeliveryDoesNotHideWhomTheAiDrove() {
        waitCallAt(T0);
        companionHere();
        loop.raise(KEY, new EventDetail.Request(PersonText.byOwner("hold")));
        at(T0);
        assertTrue(loop.waitForEvent().containsKey("event"), "the event was not delivered");
        game.candidates.remove(KEY);
        assertEquals(Optional.empty(), secondAt(T0.plus(GONE_AFTER)));
        assertFalse(loop.isAttached());
        game.candidates.add(KEY);
        assertEquals(Optional.empty(), secondAt(T0.plusSeconds(160)));
        assertEquals(Optional.of(KEY), secondAt(T0.plus(LEAVE_AFTER)));
    }

    /** One {@code come} is one version: the return raises it, and the line of the typed word says that version. */
    @Test
    void theTypedComeThatBroughtThemBackIsLoggedWithTheVersionTheReturnRaisedAndRaisesNoOther() {
        companionHere();
        waitCallAt(T0);
        secondAt(T0.plus(GONE_AFTER));
        assertEquals(Optional.of(KEY), secondAt(T0.plus(LEAVE_AFTER)));
        loop.companionCameBack(KEY);
        assertEquals(1L, loop.version(KEY));
        loop.raise(KEY, new EventDetail.Request(PersonText.byOwner("asked once they are back")));
        int queued = loop.queued(KEY).size();
        loop.typedReturn(KEY, TypedOrder.of("come", Outcome.DONE));
        LogLine line = game.logged.getLast();
        assertEquals(LogLine.Kind.ORDER_TYPED, line.kind());
        assertEquals(Map.of("word", "come", "outcome", "done", "version", 1L), line.fields());
        assertEquals(1L, loop.version(KEY), "raised a second time");
        assertEquals(queued, loop.queued(KEY).size(), "a queued event was dropped");
        loop.typedReturn("nobody", TypedOrder.of("come", Outcome.DONE));
        assertEquals(line, game.logged.getLast(), "a line for a companion the loop does not know");
    }

    /** The leave time below the gone time: "gone" comes later, and only then does the companion leave. */
    @Test
    void whenLeaveAfterIsBelowGoneAfterNothingLeavesBeforeGone() {
        Loop quick = loopWith(Duration.ofMillis(1), Duration.ofSeconds(120), Duration.ofSeconds(60));
        game.candidates.add(KEY);
        quick.companionMade(KEY, DecisionLines.Made.JOINED);
        at(T0);
        quick.waitForEvent();
        at(T0.plusSeconds(119));
        quick.askWhetherGone(game.now);
        assertEquals(Optional.empty(), quick.askWhetherToLeave(), "60 passed but the AI is not gone");
        assertEquals(List.of(), game.toldAndAsked);
        at(T0.plusSeconds(120));
        quick.askWhetherGone(game.now);
        assertEquals(Optional.of(KEY), quick.askWhetherToLeave());
        assertEquals(List.of(GONE_LINE, LEAVES), game.toldAndAsked);
    }

    /** Two companions of one owner, both gone with the AI: it drove neither as the one candidate, so none leaves. */
    @Test
    void twoCompanionsGoneTogetherLeaveNeitherBecauseTheAiDroveNoneOfThem() {
        game.candidates.add(KEY);
        game.candidates.add("owner-b");
        loop.companionMade(KEY, DecisionLines.Made.JOINED);
        loop.companionMade("owner-b", DecisionLines.Made.JOINED);
        waitCallAt(T0);
        assertEquals(Optional.empty(), secondAt(T0.plus(GONE_AFTER)));
        assertEquals(Optional.empty(), secondAt(T0.plus(Duration.ofHours(1))));
        assertEquals(List.of(), game.leftPlay);
        assertEquals(List.of(), game.told);
    }

    /** A companion no AI ever drove, as the demo's own commands make one, never leaves by this. */
    @Test
    void aCompanionNoAiEverDroveNeverLeaves() {
        companionHere();
        assertEquals(Optional.empty(), secondAt(T0));
        assertEquals(Optional.empty(), secondAt(T0.plus(Duration.ofHours(10))));
        loop.stop();
        assertEquals(Optional.empty(), secondAt(T0.plus(Duration.ofHours(20))));
        assertEquals(List.of(), game.told);
        assertEquals(List.of(), game.leftPlay);
    }

    /** A message heard with no wait call ever: the AI never attached, so there is nothing to leave. */
    @Test
    void aContactThatNeverAttachedTheAiLeavesNothing() {
        companionHere();
        heardAt(T0);
        assertEquals(Optional.empty(), secondAt(T0.plus(Duration.ofHours(10))));
        assertEquals(List.of(), game.leftPlay);
    }

    /** A companion made after the AI went gone is not the one it drove: a fresh one stays. */
    @Test
    void aFreshCompanionMadeAfterTheAiWentIsNotTheOneItDrove() {
        companionHere();
        waitCallAt(T0);
        secondAt(T0.plus(GONE_AFTER));
        loop.companionMade(KEY, DecisionLines.Made.FRESH);
        assertEquals(Optional.empty(), secondAt(T0.plus(Duration.ofHours(1))));
        assertEquals(List.of(), game.leftPlay);
        assertEquals(List.of(GONE_LINE), game.told);
    }

    @Test
    void aCompanionThatEndedMeanwhileIsNotLeftAgain() {
        companionHere();
        waitCallAt(T0);
        secondAt(T0.plus(GONE_AFTER));
        loop.companionEnded(KEY, DecisionLines.Ended.LEFT);
        assertEquals(Optional.empty(), secondAt(T0.plus(Duration.ofHours(1))));
        assertEquals(List.of(), game.leftPlay);
    }

    /** Marked in the step that decides it: a wait call that comes in while the game puts them away gets nobody. */
    @Test
    void aWaitCallWhileTheyLeaveFindsNoCompanionAndCountsAsContact() {
        companionHere();
        waitCallAt(T0);
        secondAt(T0.plus(GONE_AFTER));
        List<Object> answered = new ArrayList<>();
        game.whileTheyLeave = () -> {
            answered.add(loop.waitForEvent());
            answered.add(loop.isAttached());
            answered.add(loop.drives(KEY));
        };
        assertEquals(Optional.of(KEY), secondAt(T0.plus(LEAVE_AFTER)));
        assertEquals(List.of(Answers.nothingYet(Answers.NONE), true, false), answered);
        assertEquals(List.of(KEY), game.leftPlay, "it asked for nothing");
        assertEquals(Optional.empty(), secondAt(T0.plus(Duration.ofHours(1))), "gone again, driving nobody");
    }

    /** Put away they are known and no candidate; brought back they are one again, and the version is one higher. */
    @Test
    void theyAreNoCandidateWhilePutAwayAndOneAgainOnceBack() {
        companionHere();
        waitCallAt(T0);
        secondAt(T0.plus(GONE_AFTER));
        secondAt(T0.plus(LEAVE_AFTER));
        loop.companionPutAway(KEY, 1);
        Instant later = T0.plusSeconds(300);
        at(later);
        assertEquals(Answers.nothingYet(Answers.NONE), loop.waitForEvent(), "put away");
        at(later);
        assertFalse(loop.drives(KEY), "drives them put away");
        loop.companionCameBack(KEY);
        assertEquals("returned", eventOf(loop.waitForEvent()).get("kind"), "brought back: told once, first");
        at(later);
        assertEquals(Answers.nothingYet(Answers.HERE), loop.waitForEvent(), "and no more");
        assertTrue(loop.drives(KEY), "drives them once back");
        assertEquals(Optional.empty(), secondAt(later.plus(GONE_AFTER)));
        assertEquals(Optional.of(KEY), secondAt(later.plus(LEAVE_AFTER)), "and they may leave again");
    }

    /** An order decided before they left is refused as stale once they are back. */
    @Test
    void anOrderFromBeforeTheyLeftIsStaleOnceTheyAreBack() {
        companionHere();
        loop.raise(KEY, new EventDetail.Request(PersonText.byOwner("hold")));
        at(T0);
        @SuppressWarnings("unchecked")
        String eventId = (String) ((Map<String, Object>) loop.waitForEvent().get("event")).get("event_id");
        secondAt(T0.plus(GONE_AFTER));
        assertEquals(Optional.of(KEY), secondAt(T0.plus(LEAVE_AFTER)));
        loop.companionPutAway(KEY, 1);
        loop.companionCameBack(KEY);
        Map<String, Object> answer = loop.giveOrder(Map.of("event_id", eventId, "word", "hold"));
        assertEquals("refused_stale", answer.get("outcome"), answer.toString());
        assertEquals(1L, answer.get("version"), answer.toString());
        assertEquals(List.of(), game.applied);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> eventOf(Map<String, Object> answer) {
        return (Map<String, Object>) answer.get("event");
    }

    /** The version first: whatever runs inside the return finds them no candidate until the version is raised. */
    @Test
    void theVersionIsRaisedBeforeTheyAreACandidateAgain() {
        companionHere();
        waitCallAt(T0);
        secondAt(T0.plus(GONE_AFTER));
        secondAt(T0.plus(LEAVE_AFTER));
        loop.waitForEvent();
        loop.raise(KEY, new EventDetail.Request(PersonText.byOwner("dropped by the return")));
        List<String> seen = new ArrayList<>();
        game.asALineIsLogged = () -> seen.add("queued " + loop.queued(KEY).size() + ", drives " + loop.drives(KEY));
        loop.companionCameBack(KEY);
        assertEquals(List.of("queued 0, drives true", "queued 1, drives true"), seen,
                "the transition is made first, whatever a log does: the drop is logged with them a candidate already");
        assertTrue(loop.drives(KEY));
    }

    /** One who is not away is not brought back: their version stays, and an order for them stays good. */
    @Test
    void bringingBackOneWhoIsHereOrAwayNoMoreChangesNothing() {
        companionHere();
        loop.companionCameBack(KEY);
        loop.companionPutAway(KEY, 1);
        loop.companionCameBack(KEY);
        loop.companionCameBack(KEY);
        loop.companionCameBack("nobody");
        loop.companionPutAway("nobody", 1);
        TypedOrder typed = new TypedOrder("hold", Map.of(), Outcome.DONE);
        loop.typedOrderRaisedVersion(KEY, typed);
        assertEquals(2L, game.logged.getLast().fields().get("version"), "one for the return, one for the order");
    }

    /** Their owner's second login has not joined yet: the leave is put off, and asked anew once it has. */
    @Test
    void aLeaveDueWhileTheOwnerIsGoneForASecondLoginIsPutOff() {
        companionHere();
        waitCallAt(T0);
        secondAt(T0.plus(GONE_AFTER));
        game.candidates.remove(KEY);
        assertEquals(Optional.empty(), secondAt(T0.plus(LEAVE_AFTER)));
        assertEquals(Optional.empty(), secondAt(T0.plus(LEAVE_AFTER).plusSeconds(30)));
        assertEquals(List.of(), game.leftPlay);
        Instant ping = T0.plus(LEAVE_AFTER).plusSeconds(40);
        heardAt(ping);
        game.candidates.add(KEY);
        assertEquals(Optional.empty(), secondAt(ping.plusSeconds(1)), "read anew: heard from a second ago");
        assertEquals(Optional.of(KEY), secondAt(ping.plus(LEAVE_AFTER)));
    }

    /** The AI goes gone while their owner's second login has not joined: it drove them before, so they leave after. */
    @Test
    void aCompanionWhoseAiWentDuringASecondLoginsWaitLeavesOnceTheOwnerIsBack() {
        companionHere();
        waitCallAt(T0);
        secondAt(T0.plusSeconds(1));
        game.candidates.remove(KEY);
        assertEquals(Optional.empty(), secondAt(T0.plus(GONE_AFTER)));
        assertEquals(Optional.empty(), secondAt(T0.plus(LEAVE_AFTER)));
        assertEquals(List.of(), game.leftPlay);
        game.candidates.add(KEY);
        assertEquals(Optional.of(KEY), secondAt(T0.plus(LEAVE_AFTER).plusSeconds(1)));
    }

    /** The game has nobody to put away: the companion has ended, and the log says so. */
    @Test
    void ifTheGameHasNobodyToPutAwayTheyHaveEnded() {
        companionHere();
        waitCallAt(T0);
        secondAt(T0.plus(GONE_AFTER));
        game.hasSomebodyToPutAway = false;
        secondAt(T0.plus(LEAVE_AFTER));
        assertEquals(LogLine.Kind.COMPANION_ENDED, game.logged.getLast().kind());
        loop.companionCameBack(KEY);
        assertEquals(Optional.empty(), loop.raise(KEY, new EventDetail.Timer()), "known no more");
    }

    /** Once left, a contact does nothing by itself: no second leaving, and the AI may attach again. */
    @Test
    void afterTheyHaveLeftNothingHappensByItself() {
        companionHere();
        waitCallAt(T0);
        secondAt(T0.plus(GONE_AFTER));
        assertEquals(Optional.of(KEY), secondAt(T0.plus(LEAVE_AFTER)));
        loop.companionPutAway(KEY, 1);
        heardAt(T0.plusSeconds(300));
        assertEquals(Optional.empty(), secondAt(T0.plus(Duration.ofHours(1))));
        waitCallAt(T0.plusSeconds(400));
        assertTrue(loop.isAttached());
        assertEquals(Optional.empty(), secondAt(T0.plus(Duration.ofHours(2))));
        assertEquals(List.of(KEY), game.leftPlay);
    }

    /** The time is the setting's, beside gone-after-seconds: {@code leave-after-seconds} 60, the least it takes. */
    @Test
    void theTimeIsTheSettingsLeaveAfterSeconds() {
        LoopSettings sixty = LoopSettings.read(Map.of("gone-after-seconds", 60, "leave-after-seconds", 60,
                "wait-seconds", 5), line -> { });
        Loop fromSettings = Loop.of(game, sixty, monotonic);
        game.candidates.add(KEY);
        fromSettings.companionMade(KEY, DecisionLines.Made.JOINED);
        fromSettings.raise(KEY, new EventDetail.Request(PersonText.byOwner("so the wait call ends at once")));
        at(T0);
        fromSettings.waitForEvent();
        at(T0.plusSeconds(59));
        fromSettings.askWhetherGone(game.now);
        assertEquals(Optional.empty(), fromSettings.askWhetherToLeave());
        at(T0.plusSeconds(60));
        fromSettings.askWhetherGone(game.now);
        assertEquals(Optional.of(KEY), fromSettings.askWhetherToLeave());
    }
}
