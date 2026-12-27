package dev.hallonia.spike.core.loop;

import static org.junit.jupiter.api.Assertions.assertEquals;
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
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/**
 * M10 (issue 126): every duration the loop counts, the wait timer and the hand-off limit (loop contract, sections 1 and
 * 6), runs on the one {@link LoopClock} the loop is given. Each test moves a {@link FakeLoopClock} and waits for
 * nothing in real time: the call under test ends only because the clock was moved past its limit.
 */
class LoopClockTest {
    private static final String KEY = "owner-a";
    private static final long REAL_SECONDS = 10;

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

    /** Moves the clock a second at a time until the call has ended, so only the clock can end it. */
    private <T> T endedByTheClock(Future<T> call) throws Exception {
        long giveUp = System.nanoTime() + TimeUnit.SECONDS.toNanos(REAL_SECONDS);
        while (!call.isDone() && System.nanoTime() < giveUp) {
            clock.advance(Duration.ofSeconds(1));
            Thread.sleep(1);
        }
        return call.get(1, TimeUnit.SECONDS);
    }

    private String companionHere() {
        game.candidates.add(KEY);
        return loop.companionMade(KEY, DecisionLines.Made.JOINED);
    }

    @Test
    void aHandOffTheMainThreadNeverAnswersEndsWhenTheClockPassesItsLimit() throws Exception {
        game.mainThreadBusy = true;
        HandOff handOff = new HandOff(game, HandOff.LIMIT, clock);
        Future<Optional<Integer>> call = calls.submit(() -> handOff.run(() -> 1));
        assertEquals(Optional.empty(), endedByTheClock(call));
    }

    @Test
    void aWaitCallWithNothingToDeliverEndsWhenTheClockPassesItsTimer() throws Exception {
        companionHere();
        Future<Map<String, Object>> call = calls.submit(loop::waitForEvent);
        assertEquals(Answers.nothingYet(Answers.HERE), endedByTheClock(call));
        assertTrue(clock.nanos() >= LoopSettings.DEFAULTS.waitLimit().toNanos(), "ended before its timer by the clock");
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
        game.onTheMainThreadFirst.set(() -> {
            try {
                release.await(REAL_SECONDS, TimeUnit.SECONDS);
            } catch (InterruptedException stopped) {
                Thread.currentThread().interrupt();
            }
        });
        Map<String, Object> inputs = new HashMap<>();
        inputs.put("event_id", id);
        inputs.put("word", "hold");
        Future<Map<String, Object>> call = calls.submit(() -> loop.giveOrder(inputs));
        assertEquals(Map.of("refused", "server_busy"), endedByTheClock(call));
        release.countDown();
        mainThread.submit(() -> { }).get(REAL_SECONDS, TimeUnit.SECONDS);
        assertEquals(List.of(), game.applied, "applied after the answer said server_busy");
        assertEquals(companion, id.substring(0, id.indexOf('-')), "the event is not the companion's");
        Map<String, Object> again = loop.giveOrder(inputs);
        assertEquals("done", again.get("outcome"));
    }
}
