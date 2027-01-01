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
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;

/**
 * Contract N16 in the loop (owner decision of 2027-01-01, "Yes, 300 calls (Recommended)": "Same limit for every AI app.
 * A long evening needs a restart of the AI; the number is a setting."). Past the limit every call but {@code stop}
 * answers {@code session_ended} once the wait timer has run out, nothing is applied, and the AI is gone as by its own
 * {@code stop}: the companion stays and keeps the last order (N10), and the owner is told once (W2).
 */
class LoopCallLimitTest {
    private static final String KEY = "owner-a";
    private static final String GONE_LINE = "Ranger's AI has gone. They keep their last order.";
    private static final int LIMIT = 50;
    private static final Duration WAIT = Duration.ofSeconds(45);
    private static final Duration GONE_AFTER = Duration.ofSeconds(120);
    private static final Map<String, Object> ENDED = Map.of("session_ended", true);
    private static final Map<String, Object> NOTHING_YET = Map.of("nothing_yet", true, "companion", "here");

    private final FakeGame game = new FakeGame();
    /** Each wait moves it on by as long as it waits, so a held call takes its 45 seconds here and no real time. */
    private final WaitedClock clock = new WaitedClock();
    private final Loop loop = new Loop(game, 16, WAIT, Duration.ofMillis(100), Duration.ofMinutes(5), GONE_AFTER,
            Duration.ofSeconds(200), LIMIT, clock);

    /** A wait slice passes at once, and the clock with it. */
    private static final class WaitedClock implements LoopClock {
        private long nanos;

        @Override
        public synchronized long nanos() {
            return nanos;
        }

        @Override
        public synchronized long waitSlice(long remainingNanos) {
            nanos += Math.max(0L, remainingNanos);
            return 1L;
        }

        synchronized void advance(Duration by) {
            nanos += by.toNanos();
        }
    }

    private void companionHere() {
        game.candidates.add(KEY);
        loop.companionMade(KEY, DecisionLines.Made.JOINED);
    }

    private void waitCalls(int count) {
        for (int call = 1; call <= count; call++) {
            assertEquals(NOTHING_YET, loop.waitForEvent(), "wait call " + call);
        }
    }

    /** The call's answer, and that it was held for the wait timer, neither less nor more. */
    private void expectHeldAndEnded(Supplier<Map<String, Object>> call) {
        long from = clock.nanos();
        assertEquals(ENDED, call.get());
        assertEquals(WAIT, Duration.ofNanos(clock.nanos() - from), "how long the call was held");
    }

    private Map<String, Object> order(String eventId) {
        return loop.giveOrder(Map.of("event_id", eventId, "word", "hold"));
    }

    private List<Object> whyGone() {
        return game.logged.stream().map(LogLine::toMap).filter(line -> "gone".equals(line.get("line")))
                .map(line -> line.get("why")).toList();
    }

    @Test
    void theLastCallOfTheLimitIsServedAndTheNextIsEnded() {
        companionHere();
        waitCalls(LIMIT);
        assertTrue(loop.isAttached(), "gone at the limit, not past it");
        expectHeldAndEnded(loop::waitForEvent);
        assertFalse(loop.isAttached());
        assertEquals(List.of("call_limit"), whyGone());
    }

    @Test
    void everyToolCallCounts() {
        companionHere();
        waitCalls(1);
        for (int call = 2; call <= LIMIT; call += 2) {
            assertTrue(loop.getStatus().containsKey("snapshot"), "get_status, call " + call);
            if (call < LIMIT) {
                assertEquals("refused_unknown_event", order("no such event").get("outcome"), "give_order");
            }
        }
        expectHeldAndEnded(loop::waitForEvent);
    }

    @Test
    void aLoopThatDoesNotListenIsHeldEachTimeWhateverItCallsAndNeverAttachesAgain() {
        companionHere();
        waitCalls(LIMIT);
        game.logged.clear();
        for (int round = 0; round < 10; round++) {
            expectHeldAndEnded(loop::waitForEvent);
            expectHeldAndEnded(loop::getStatus);
            expectHeldAndEnded(() -> order("1-1"));
        }
        assertFalse(loop.isAttached());
        assertEquals(1, game.logged.size(), "one line for it all: " + game.logged);
        assertEquals(List.of("call_limit"), whyGone());
    }

    @Test
    void pastTheLimitNoEventIsDeliveredAndNoOrderApplied() {
        companionHere();
        waitCalls(LIMIT - 1);
        loop.request(KEY, "come over here", Presence.HERE);
        Map<?, ?> event = (Map<?, ?>) loop.waitForEvent().get("event");
        loop.raise(KEY, new EventDetail.Timer());
        assertEquals(ENDED, order((String) event.get("event_id")));
        assertEquals(List.of(), game.applied);
        assertEquals(List.of(), loop.queued(KEY), "what was queued is dropped as by a stop (N7)");
        assertEquals(AskRule.Answer.NO_AI_ATTACHED, loop.request(KEY, "hello", Presence.HERE));
    }

    @Test
    void theOwnerIsToldOnceAndTheCompanionStays() {
        companionHere();
        waitCalls(LIMIT);
        loop.waitForEvent();
        loop.waitForEvent();
        for (int second = 0; second < 600; second++) {
            clock.advance(Duration.ofSeconds(1));
            game.now = game.now.plusSeconds(1);
            loop.askWhetherGone(game.now);
            assertEquals(Optional.empty(), loop.askWhetherToLeave());
        }
        assertEquals(List.of(GONE_LINE), game.told);
        assertEquals(List.of(), game.leftPlay);
    }

    @Test
    void aStopPastTheLimitAnswersAtOnceAndTheNextAttachCountsAnew() {
        companionHere();
        waitCalls(LIMIT);
        loop.waitForEvent();
        long from = clock.nanos();
        assertEquals(Map.of("stopped", true), loop.stop());
        assertEquals(from, clock.nanos(), "a stop is never held");
        waitCalls(LIMIT);
        expectHeldAndEnded(loop::waitForEvent);
    }

    @Test
    void aStopBeforeTheLimitAndANewAttachCountAnew() {
        companionHere();
        waitCalls(LIMIT - 1);
        loop.stop();
        waitCalls(LIMIT);
        expectHeldAndEnded(loop::waitForEvent);
    }

    @Test
    void anAttachAfterGoneByTheClockCountsAnewThoughOtherCallsCameMeanwhile() {
        companionHere();
        waitCalls(LIMIT - 2);
        game.now = game.now.plus(GONE_AFTER);
        loop.askWhetherGone(game.now);
        assertFalse(loop.isAttached());
        loop.getStatus();
        waitCalls(LIMIT);
        expectHeldAndEnded(loop::waitForEvent);
    }

    @Test
    void twoMinutesWithNoToolCallEndTheEndingAndAnEarlierCallDoesNot() {
        companionHere();
        waitCalls(LIMIT);
        expectHeldAndEnded(loop::waitForEvent);
        // Counted from the call's arrival, as N3 counts: 45 of the 120 seconds have passed as it is answered.
        clock.advance(Duration.ofSeconds(74));
        expectHeldAndEnded(loop::waitForEvent);
        clock.advance(Duration.ofSeconds(75));
        waitCalls(LIMIT);
        assertTrue(loop.isAttached());
    }

    /** A ping is no tool call: an app that only keeps its connection up does not lock its owner out. */
    @Test
    void otherMessagesNeitherCountNorBreakTheSilence() {
        companionHere();
        for (int ping = 0; ping < 2 * LIMIT; ping++) {
            loop.heardFrom();
        }
        waitCalls(LIMIT);
        expectHeldAndEnded(loop::waitForEvent);
        for (int second = 45; second < 120; second += 5) {
            clock.advance(Duration.ofSeconds(5));
            loop.heardFrom();
        }
        waitCalls(1);
    }

    @Test
    void theNumberIsTheSettingsFilesOwn() {
        LoopSettings settings = LoopSettings.read(Map.of("calls-per-loop", LIMIT), line -> { });
        Loop fromSettings = Loop.of(game, settings, clock);
        game.candidates.add(KEY);
        fromSettings.companionMade(KEY, DecisionLines.Made.JOINED);
        for (int call = 1; call <= LIMIT; call++) {
            assertEquals(NOTHING_YET, fromSettings.waitForEvent(), "wait call " + call);
        }
        assertEquals(ENDED, fromSettings.waitForEvent());
    }

    /** With the real clock of a wait: a held call lets the lock go, so the game and a stop are never kept waiting. */
    @Test
    void aHeldCallKeepsNobodyWaiting() throws Exception {
        FakeLoopClock frozen = new FakeLoopClock();
        Loop held = new Loop(game, 16, WAIT, Duration.ofMillis(100), Duration.ofMinutes(5), GONE_AFTER,
                Duration.ofSeconds(200), 1, frozen);
        game.candidates.add(KEY);
        held.companionMade(KEY, DecisionLines.Made.JOINED);
        held.getStatus();
        CompletableFuture<Map<String, Object>> call = CompletableFuture.supplyAsync(held::waitForEvent);
        frozen.awaitSlices(3);
        assertEquals(Map.of("stopped", true), CompletableFuture.supplyAsync(held::stop).get(5, TimeUnit.SECONDS));
        held.askWhetherGone(Instant.now());
        assertFalse(call.isDone(), "answered before its time");
        frozen.advance(WAIT);
        assertEquals(ENDED, call.get(5, TimeUnit.SECONDS));
    }
}
