package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** What MarkLook asks of its executor, with real threads that hang until the test lets them go. */
class LookThreadsTest {
    private static final int ALL_IT_HOLDS = LookThreads.THREADS + LookThreads.WAITING;

    private final LookThreads threads = new LookThreads();
    private final CountDownLatch hanging = new CountDownLatch(LookThreads.THREADS);
    private final CountDownLatch letGo = new CountDownLatch(1);
    private final CountDownLatch done = new CountDownLatch(ALL_IT_HOLDS);
    private final AtomicBoolean interrupted = new AtomicBoolean();
    private final AtomicBoolean noDaemon = new AtomicBoolean();

    @AfterEach
    void nothingHangsOn() {
        letGo.countDown();
        threads.end();
    }

    private void hang() {
        hanging.countDown();
        try {
            letGo.await();
        } catch (InterruptedException notExpected) {
            interrupted.set(true);
        }
        if (!Thread.currentThread().isDaemon()) {
            noDaemon.set(true);
        }
        done.countDown();
    }

    private void isFull() throws InterruptedException {
        for (int each = 0; each < ALL_IT_HOLDS; each++) {
            threads.execute(this::hang);
        }
        assertTrue(hanging.await(10, TimeUnit.SECONDS), "not staged: not every thread hangs");
    }

    /** Fails on a queue with no bound, on a task dropped in silence, and on one that the caller's thread runs. */
    @Test
    void oneMoreThanItHoldsIsRefusedAndNeverRunsAndTheOthersRunOnce() throws InterruptedException {
        isFull();
        AtomicBoolean ran = new AtomicBoolean();
        assertThrows(RejectedExecutionException.class, () -> threads.execute(() -> ran.set(true)));
        letGo.countDown();
        assertTrue(done.await(10, TimeUnit.SECONDS), "a task it took never ran");
        threads.end();
        assertFalse(ran.get());
        assertFalse(noDaemon.get(), "a thread would keep the server from ending");
    }

    /** Fails on an end that waits for the reads that hang, or that interrupts them. */
    @Test
    void theEndWaitsForNobodyAndInterruptsNobody() throws InterruptedException {
        isFull();
        assertTimeoutPreemptively(Duration.ofSeconds(5), threads::end);
        assertThrows(RejectedExecutionException.class, () -> threads.execute(() -> { }));
        letGo.countDown();
        assertTrue(done.await(10, TimeUnit.SECONDS), "a task it took never ran");
        assertFalse(interrupted.get());
    }
}
