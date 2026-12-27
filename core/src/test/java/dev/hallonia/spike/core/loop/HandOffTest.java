package dev.hallonia.spike.core.loop;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/**
 * Two written rules of {@link HandOff#runUnlessLate} (loop contract, section 6), tested on the hand-off itself: work that
 * the main thread has begun is finished and reported, and an interrupt of the caller meanwhile is kept for it; and an
 * empty answer ({@code server_busy}) always means nothing was applied. The timeout, lateness, reads and the wait are
 * tested in {@code LoopOrderTest} and {@code LoopThreadsTest}.
 */
class HandOffTest {
    private static final long WAIT_SECONDS = 5;
    private static final Duration SHORT_LIMIT = Duration.ofMillis(10);
    private static final int WORK_RESULT = 42;

    private final ExecutorService mainThread = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "hand-off-test-main-thread");
        thread.setDaemon(true);
        return thread;
    });

    @AfterEach
    void endTheMainThread() {
        mainThread.shutdownNow();
    }

    @Test
    void workTheMainThreadHasBegunIsFinishedAndReportedAndAnInterruptMeanwhileIsKeptForTheCaller() throws Exception {
        CountDownLatch release = new CountDownLatch(1);
        AtomicInteger timesRun = new AtomicInteger();
        SecondThreadGame game = new SecondThreadGame(mainThread);
        HandOff handOff = new HandOff(game, SHORT_LIMIT);
        Callable<Integer> mutation = () -> {
            timesRun.incrementAndGet();
            game.workBegun.countDown();
            if (!release.await(WAIT_SECONDS, TimeUnit.SECONDS)) {
                throw new IllegalStateException("the test never released the work");
            }
            return WORK_RESULT;
        };

        AtomicReference<Optional<Integer>> answer = new AtomicReference<>();
        AtomicBoolean interruptKept = new AtomicBoolean();
        AtomicReference<Throwable> callerFailure = new AtomicReference<>();
        CountDownLatch returned = new CountDownLatch(1);
        Thread caller = new Thread(() -> {
            try {
                answer.set(handOff.runUnlessLate(mutation));
                interruptKept.set(Thread.currentThread().isInterrupted());
            } catch (Throwable failed) {
                callerFailure.set(failed);
            } finally {
                returned.countDown();
            }
        }, "hand-off-test-caller");
        caller.setDaemon(true);
        try {
            caller.start();
            assertTrue(game.workBegun.await(WAIT_SECONDS, TimeUnit.SECONDS), "the main thread never began the work");
            assertTrue(game.limitRanOut.await(WAIT_SECONDS, TimeUnit.SECONDS), "the caller's limit never ran out");
            assertTrue(game.waitingWithNoLimit.await(WAIT_SECONDS, TimeUnit.SECONDS),
                    "the caller never waited for the begun work");
            caller.interrupt();
            assertTrue(game.waitInterrupted.await(WAIT_SECONDS, TimeUnit.SECONDS),
                    "the interrupt never reached the caller's wait");
        } finally {
            release.countDown();
        }
        assertTrue(returned.await(WAIT_SECONDS, TimeUnit.SECONDS), "the caller never returned");

        assertNull(callerFailure.get());
        assertEquals(Optional.of(WORK_RESULT), answer.get());
        assertEquals(1, timesRun.get());
        assertTrue(interruptKept.get(), "the caller's interrupt was lost");
    }

    @Test
    void anEmptyAnswerMeansNothingWasAppliedWhenTheMainThreadWillNotTakeTheWork() {
        FakeGame game = new FakeGame();
        game.schedulingFails = true;
        AtomicInteger effects = new AtomicInteger();

        Optional<Integer> answer = new HandOff(game, SHORT_LIMIT).runUnlessLate(effect(effects));

        assertEquals(Optional.empty(), answer);
        assertEquals(0, effects.get());
        assertEquals(1, game.handOffs.get());
    }

    @Test
    void anEmptyAnswerMeansNothingWasAppliedWhenTheWorkWasCancelledBeforeItBegan() {
        FakeGame game = new FakeGame();
        game.cancelsWork = true;
        AtomicInteger effects = new AtomicInteger();

        Optional<Integer> answer = new HandOff(game, SHORT_LIMIT).runUnlessLate(effect(effects));

        assertEquals(Optional.empty(), answer);
        assertEquals(0, effects.get());
        assertEquals(1, game.handOffs.get());
    }

    @Test
    void anEmptyAnswerMeansNothingWasAppliedWhenTheCallerWasInterruptedBeforeTheWorkWasDispatched() {
        FakeGame game = new FakeGame();
        game.interruptsTheCaller = true;
        AtomicInteger effects = new AtomicInteger();

        try {
            Optional<Integer> answer = new HandOff(game, SHORT_LIMIT).runUnlessLate(effect(effects));

            assertEquals(Optional.empty(), answer);
            assertEquals(0, effects.get());
            assertEquals(1, game.handOffs.get());
        } finally {
            Thread.interrupted();
        }
    }

    private static Callable<Integer> effect(AtomicInteger effects) {
        return effects::incrementAndGet;
    }

    /**
     * A game whose main thread is a thread of its own, and which says what the caller's wait for the work is doing, so a
     * test orders the two threads by signals and never by time. The caller's limited wait starts counting only once the
     * work has begun, so a slow start of the main thread cannot let the limit run out first. The work is released only
     * after the caller's unlimited wait has been interrupted while the work was still going, so the interrupt can only
     * have reached the caller as an {@link InterruptedException} from that wait.
     */
    private static final class SecondThreadGame implements LoopGame {
        final CountDownLatch workBegun = new CountDownLatch(1);
        final CountDownLatch limitRanOut = new CountDownLatch(1);
        final CountDownLatch waitingWithNoLimit = new CountDownLatch(1);
        final CountDownLatch waitInterrupted = new CountDownLatch(1);
        private final ExecutorService mainThread;

        SecondThreadGame(ExecutorService mainThread) {
            this.mainThread = mainThread;
        }

        @Override
        public <T> Future<T> onMainThread(Callable<T> work) {
            FutureTask<T> task = new FutureTask<>(work) {
                @Override
                public T get(long timeout, TimeUnit unit) throws InterruptedException, ExecutionException, TimeoutException {
                    if (!workBegun.await(WAIT_SECONDS, TimeUnit.SECONDS)) {
                        throw new IllegalStateException("the main thread never began the work");
                    }
                    try {
                        return super.get(timeout, unit);
                    } catch (TimeoutException late) {
                        limitRanOut.countDown();
                        throw late;
                    }
                }

                @Override
                public T get() throws InterruptedException, ExecutionException {
                    waitingWithNoLimit.countDown();
                    try {
                        return super.get();
                    } catch (InterruptedException interrupted) {
                        waitInterrupted.countDown();
                        throw interrupted;
                    }
                }
            };
            mainThread.execute(task);
            return task;
        }

        @Override
        public List<String> candidates() {
            throw new UnsupportedOperationException();
        }

        @Override
        public Optional<Snapshot> snapshot(String companionKey) {
            throw new UnsupportedOperationException();
        }

        @Override
        public OrderResult applyOrder(String companionKey, OrderWord word, Map<String, Object> arguments) {
            throw new UnsupportedOperationException();
        }

        @Override
        public String tellOwner(String companionKey, OwnerLine line) {
            throw new UnsupportedOperationException();
        }

        @Override
        public boolean leave(String companionKey) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void askOwner(String companionKey, Escalation.Asked.TheOwner asked) {
            throw new UnsupportedOperationException();
        }

        @Override
        public boolean isMainServerThread() {
            return false;
        }

        @Override
        public Instant now() {
            throw new UnsupportedOperationException();
        }

        @Override
        public void log(LogLine line) {
            throw new UnsupportedOperationException();
        }
    }
}
