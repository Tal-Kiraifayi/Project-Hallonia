package dev.hallonia.spike.core.loop;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Future;
import java.util.concurrent.FutureTask;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

/** A game for the unit tests (xUnit: a fake): candidates set by the test, a clock it moves, a main thread it can stall. */
final class FakeGame implements LoopGame {
    final List<String> candidates = new CopyOnWriteArrayList<>();
    final AtomicInteger snapshotsTaken = new AtomicInteger();
    volatile Instant now = Instant.parse("2026-12-06T10:15:30.120Z");
    /** True: the main thread never gets round to work handed to it, so every hand-off runs out its limit. */
    volatile boolean mainThreadBusy;
    /** How many hand-offs, from now, the main thread lets run out before it answers again. */
    final AtomicInteger unansweredTries = new AtomicInteger();
    final AtomicInteger handOffs = new AtomicInteger();
    /** What the game does once, as the next hand-off is made: the loop has let its lock go by then. */
    final AtomicReference<Runnable> whileTheNextHandOffWaits = new AtomicReference<>();

    @Override
    public List<String> candidates() {
        return List.copyOf(candidates);
    }

    /** Each snapshot says how many were taken before it, as its food level, so a test can tell a fresh one. */
    @Override
    public Optional<Snapshot> snapshot(String companionKey) {
        return Optional.of(snapshotNumbered(snapshotsTaken.incrementAndGet()));
    }

    @Override
    public <T> Future<T> onMainThread(Callable<T> work) {
        handOffs.incrementAndGet();
        Runnable meanwhile = whileTheNextHandOffWaits.getAndSet(null);
        if (meanwhile != null) {
            meanwhile.run();
        }
        if (mainThreadBusy || unansweredTries.getAndUpdate(left -> Math.max(0, left - 1)) > 0) {
            return new CompletableFuture<>();
        }
        FutureTask<T> task = new FutureTask<>(work);
        task.run();
        return task;
    }

    @Override
    public Instant now() {
        return now;
    }

    static Snapshot snapshotNumbered(int number) {
        Snapshot.Companion companion = new Snapshot.Companion("Ranger", Snapshot.State.ALIVE,
                new Snapshot.Place("world", 10, 64, -3), 20.0, 20.0, number, Snapshot.HungerState.STEADY,
                Snapshot.Order.FOLLOW, null, null, List.of(), Map.of(), null, null);
        Snapshot.Owner owner = new Snapshot.Owner(new Snapshot.Place("world", 12, 64, -3), 2.0, false, false);
        return new Snapshot(companion, owner);
    }

    @SuppressWarnings("unchecked")
    static int foodOf(Map<String, Object> event) {
        Map<String, Object> snapshot = (Map<String, Object>) event.get("snapshot");
        return (Integer) ((Map<String, Object>) snapshot.get("companion")).get("food");
    }
}
