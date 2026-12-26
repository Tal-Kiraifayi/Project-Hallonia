package dev.hallonia.spike.core.loop;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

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
    private static final String LEAVE_LINE = "Ranger is leaving: their AI has not come back.";
    private static final String LEAVES = "leaves:" + KEY;
    private static final Duration GONE_AFTER = Duration.ofSeconds(120);
    private static final Duration LEAVE_AFTER = Duration.ofSeconds(200);
    private static final Instant T0 = Instant.parse("2026-12-26T10:15:30.120Z");

    private final FakeGame game = new FakeGame();
    /** A wait call with nothing queued ends at once. */
    private final Loop loop = new Loop(game, 16, Duration.ofMillis(1), Duration.ofMillis(100), Duration.ofMinutes(5),
            GONE_AFTER, LEAVE_AFTER);
    private final ExecutorService calls = Executors.newCachedThreadPool();

    @AfterEach
    void stopCalls() {
        calls.shutdownNow();
    }

    private void companionHere() {
        game.candidates.add(KEY);
        loop.companionMade(KEY, DecisionLines.Made.JOINED);
    }

    private void waitCallAt(Instant at) {
        game.now = at;
        loop.waitForEvent();
    }

    /** Another message than a wait call arrives at {@code at}: a ping, a status call, anything the app sends. */
    private void heardAt(Instant at) {
        game.now = at;
        loop.heardFrom();
    }

    /** One run of the plugin's once-a-second task at {@code at}: whether gone, then whether to leave. */
    private Optional<String> secondAt(Instant at) {
        game.now = at;
        loop.askWhetherGone(at);
        return loop.askWhetherToLeave(at);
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

    /** One line when it leaves, saying why, told before the game takes the companion out. */
    @Test
    void theOwnerGetsOneLineAfterTheGoneLineAndBeforeTheCompanionGoes() {
        companionHere();
        waitCallAt(T0);
        secondAt(T0.plus(GONE_AFTER));
        secondAt(T0.plus(LEAVE_AFTER));
        secondAt(T0.plus(LEAVE_AFTER).plusSeconds(1));
        secondAt(T0.plus(Duration.ofHours(1)));
        assertEquals(List.of(GONE_LINE, LEAVE_LINE), game.told);
        assertEquals(List.of(GONE_LINE, LEAVE_LINE, LEAVES), game.toldAndAsked);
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
        assertEquals(List.of(GONE_LINE, GONE_LINE, LEAVE_LINE), game.told);
    }

    /** The AI that is quiet but connected: a wait call that is open is contact, however long, and nothing leaves. */
    @Test
    void notWhileAWaitCallIsOpenHoweverLong() throws Exception {
        Loop longWait = new Loop(game, 16, Duration.ofSeconds(30), Duration.ofMillis(100), Duration.ofMinutes(5),
                GONE_AFTER, LEAVE_AFTER);
        game.candidates.add(KEY);
        longWait.companionMade(KEY, DecisionLines.Made.JOINED);
        game.now = T0;
        Future<?> open = calls.submit(longWait::waitForEvent);
        while (!longWait.hasOpenWait()) {
            Thread.sleep(5);
        }
        longWait.askWhetherGone(T0.plus(Duration.ofHours(10)));
        assertEquals(Optional.empty(), longWait.askWhetherToLeave(T0.plus(Duration.ofHours(10))));
        assertTrue(longWait.isAttached());
        assertEquals(List.of(), game.leftPlay);
        longWait.raise(KEY, new EventDetail.Request(PersonText.byOwner("that ends the call")));
        open.get(5, TimeUnit.SECONDS);
    }

    /** Both must hold: the time since the last contact alone does not make a companion leave while attached. */
    @Test
    void notWhileTheAiIsNotGoneEvenWhenTheTimeHasPassed() {
        Loop slowToGo = new Loop(game, 16, Duration.ofMillis(1), Duration.ofMillis(100), Duration.ofMinutes(5),
                Duration.ofSeconds(600), LEAVE_AFTER);
        game.candidates.add(KEY);
        slowToGo.companionMade(KEY, DecisionLines.Made.JOINED);
        game.now = T0;
        slowToGo.waitForEvent();
        game.now = T0.plus(LEAVE_AFTER).plusSeconds(100);
        slowToGo.askWhetherGone(game.now);
        assertEquals(Optional.empty(), slowToGo.askWhetherToLeave(game.now));
        assertTrue(slowToGo.isAttached());
        assertEquals(List.of(), game.leftPlay);
        Instant gone = T0.plusSeconds(600);
        game.now = gone;
        slowToGo.askWhetherGone(gone);
        assertEquals(Optional.of(KEY), slowToGo.askWhetherToLeave(gone), "gone, and over 200 since the contact");
        assertEquals(List.of(GONE_LINE, LEAVE_LINE, LEAVES), game.toldAndAsked);
    }

    /** {@code stop} is gone at once and a contact: the 200 seconds run from it. */
    @Test
    void aStopIsGoneAtOnceAndTheCountRunsFromIt() {
        companionHere();
        waitCallAt(T0);
        Instant stopped = T0.plusSeconds(30);
        game.now = stopped;
        loop.stop();
        assertEquals(Optional.empty(), secondAt(stopped.plusSeconds(1)));
        assertEquals(Optional.empty(), secondAt(stopped.plus(LEAVE_AFTER).minusMillis(1)));
        assertEquals(Optional.of(KEY), secondAt(stopped.plus(LEAVE_AFTER)));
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

    /** Once left, a contact does nothing by itself: no second leaving, and the AI may attach again. */
    @Test
    void afterTheyHaveLeftNothingHappensByItself() {
        companionHere();
        waitCallAt(T0);
        secondAt(T0.plus(GONE_AFTER));
        assertEquals(Optional.of(KEY), secondAt(T0.plus(LEAVE_AFTER)));
        loop.companionEnded(KEY, DecisionLines.Ended.LEFT);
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
        Loop fromSettings = Loop.of(game, sixty);
        game.candidates.add(KEY);
        fromSettings.companionMade(KEY, DecisionLines.Made.JOINED);
        fromSettings.raise(KEY, new EventDetail.Request(PersonText.byOwner("so the wait call ends at once")));
        game.now = T0;
        fromSettings.waitForEvent();
        fromSettings.askWhetherGone(T0.plusSeconds(59));
        assertEquals(Optional.empty(), fromSettings.askWhetherToLeave(T0.plusSeconds(59)));
        fromSettings.askWhetherGone(T0.plusSeconds(60));
        assertEquals(Optional.of(KEY), fromSettings.askWhetherToLeave(T0.plusSeconds(60)));
    }
}
