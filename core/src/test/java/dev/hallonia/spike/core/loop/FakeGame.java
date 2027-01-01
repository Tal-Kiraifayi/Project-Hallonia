package dev.hallonia.spike.core.loop;

import dev.hallonia.spike.core.KnownError;
import dev.hallonia.spike.core.Presence;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.FutureTask;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;

/**
 * A game for the unit tests (xUnit: a fake): candidates set by the test, a clock it moves, a main thread it can stall.
 * By default work handed to the main thread runs at once on the caller's thread. With {@link #mainThread} set, it runs
 * on that executor's one thread instead, as on a server, so a test can have the "main thread" act while a wait call is
 * in the middle of a hand-off.
 */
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
    /** Companions the game has ended: asked for a snapshot of one, it fails, as a game that lost track would. */
    final Set<String> endedKeys = ConcurrentHashMap.newKeySet();
    /** When set, the one thread main-thread work runs on. */
    volatile ExecutorService mainThread;
    /** What the game does just after each piece of work handed over is done, for as long as it is set. */
    volatile Runnable afterEveryHandOff;
    /** What the main thread does once, before the next piece of work handed to it. */
    final AtomicReference<Runnable> onTheMainThreadFirst = new AtomicReference<>();
    /** True: handing work over fails, as the scheduler does once the plugin is disabled. */
    volatile boolean schedulingFails;
    /** True: the work handed over is cancelled before it runs. */
    volatile boolean cancelsWork;
    /** True: handing work over interrupts the thread that hands it, as the listener stopping would. */
    volatile boolean interruptsTheCaller;
    /** Each timeout, in nanoseconds, that a caller asked of a hand-off the main thread never answers. */
    final List<Long> waitedFor = new CopyOnWriteArrayList<>();

    /**
     * A future the main thread never completes: a timed get records its timeout and then waits that long (or less, if
     * it is cancelled), so a caller that bypasses the loop's clock shows in {@link #waitedFor}.
     */
    private static final class TimedFuture<T> extends CompletableFuture<T> {
        private final List<Long> waitedFor;

        TimedFuture(List<Long> waitedFor) {
            this.waitedFor = waitedFor;
        }

        @Override
        public T get(long timeout, java.util.concurrent.TimeUnit unit)
                throws InterruptedException, java.util.concurrent.ExecutionException,
                java.util.concurrent.TimeoutException {
            waitedFor.add(unit.toNanos(timeout));
            return super.get(timeout, unit);
        }
    }

    /** Each order the game was asked to apply, in the order asked. */
    final List<Applied> applied = new CopyOnWriteArrayList<>();
    /** What the game's entry point answers for each word; by default, a passing order with no effect and no line. */
    volatile Function<OrderWord, OrderResult> entryPoint = FakeGame::passing;
    /** The lines told to an owner that are not an order's own, in the order told. */
    final List<String> told = new CopyOnWriteArrayList<>();
    /** Companions the game knows no longer, though the loop still does: a snapshot of one is empty. */
    final Set<String> noSnapshotOf = ConcurrentHashMap.newKeySet();
    /** What the game does just before each snapshot it takes, for as long as it is set. */
    volatile Runnable beforeEachSnapshot;
    /** True: work handed over runs, but not on the main server thread, as a broken hand-off would run it. */
    volatile boolean handOffRunsOffTheMainThread;
    /** True on a thread while it runs work handed over: that is this fake's main server thread. */
    private final ThreadLocal<Boolean> runningHandedWork = ThreadLocal.withInitial(() -> false);

    /** An order the game applied: the companion, word and arguments, and the thread it was applied on. */
    record Applied(String key, OrderWord word, Map<String, Object> arguments, String thread) {
    }

    static OrderResult passing(OrderWord word) {
        Outcome outcome = switch (word) {
            case FOLLOW, HOLD -> Outcome.DONE;
            case GATHER -> Outcome.STARTED;
            case RESUME -> Outcome.RESUMED;
            case NO_CHANGE -> Outcome.NO_CHANGE;
        };
        return new OrderResult(outcome, List.of(), List.of());
    }

    @Override
    public OrderResult applyOrder(String companionKey, OrderWord word, Map<String, Object> arguments) {
        applied.add(new Applied(companionKey, word, arguments, Thread.currentThread().getName()));
        return entryPoint.apply(word);
    }

    @Override
    public String tellOwner(String companionKey, OwnerLine line) {
        String text = line.text("Ranger");
        told.add(text);
        toldAndAsked.add(text);
        return text;
    }

    /** The companions the loop asked the game to take out, in the order asked. */
    final List<String> leftPlay = new CopyOnWriteArrayList<>();

    /** False: the game has nobody to put away, as when they left in that moment. */
    volatile boolean hasSomebodyToPutAway = true;
    /** What happens while the game puts a companion away, after it was asked; the loop has let its lock go by then. */
    volatile Runnable whileTheyLeave = () -> { };

    @Override
    public boolean leave(String companionKey) {
        leftPlay.add(companionKey);
        toldAndAsked.add("leaves:" + companionKey);
        whileTheyLeave.run();
        return hasSomebodyToPutAway;
    }

    /** The returns the loop asked for, as owner and number of the putting away, in the order asked. */
    final List<String> broughtBack = new CopyOnWriteArrayList<>();
    /** What the game answers to a request for a return. */
    volatile boolean bringsBack = true;
    /** The presence every snapshot shows. */
    volatile Presence snapshotPresence = Presence.HERE;
    /** How far from its owner every snapshot shows the companion; null: in another world. */
    volatile Double snapshotBlocksAway = 2.0;

    @Override
    public boolean bringBack(String companionKey, long number) {
        broughtBack.add(companionKey + "#" + number);
        return bringsBack;
    }

    /** What row 14 asked of an owner with no AI to ask, in the order asked. */
    final List<Escalation.Asked.TheOwner> askedOwner = new CopyOnWriteArrayList<>();
    /** Both of the above, in the one order the owner met them: each told line, and each asking as its record. */
    final List<Object> toldAndAsked = new CopyOnWriteArrayList<>();

    @Override
    public void askOwner(String companionKey, Escalation.Asked.TheOwner asked) {
        askedOwner.add(asked);
        toldAndAsked.add(asked);
    }

    @Override
    public List<String> candidates() {
        return List.copyOf(candidates);
    }

    /** The known error that keeps every companion's body out of the world; null: none. */
    volatile KnownError error;

    @Override
    public Optional<KnownError> errorOf(String companionKey) {
        return Optional.ofNullable(error);
    }

    /** Each snapshot says how many were taken before it, as its food level, so a test can tell a fresh one. */
    @Override
    public Optional<Snapshot> snapshot(String companionKey) {
        if (endedKeys.contains(companionKey)) {
            throw new IllegalStateException("asked for a snapshot of an ended companion");
        }
        Runnable before = beforeEachSnapshot;
        if (before != null) {
            before.run();
        }
        if (noSnapshotOf.contains(companionKey)) {
            return Optional.empty();
        }
        return Optional.of(snapshotNumbered(snapshotsTaken.incrementAndGet(), snapshotPresence, snapshotBlocksAway));
    }

    @Override
    public <T> Future<T> onMainThread(Callable<T> work) {
        handOffs.incrementAndGet();
        if (schedulingFails) {
            throw new IllegalStateException("the plugin is disabled");
        }
        if (interruptsTheCaller) {
            Thread.currentThread().interrupt();
            return new CompletableFuture<>();
        }
        if (cancelsWork) {
            CompletableFuture<T> cancelled = new CompletableFuture<>();
            cancelled.cancel(false);
            return cancelled;
        }
        Callable<T> asTheMainThread = () -> {
            runningHandedWork.set(true);
            try {
                return work.call();
            } finally {
                runningHandedWork.set(false);
            }
        };
        Runnable meanwhile = whileTheNextHandOffWaits.getAndSet(null);
        if (meanwhile != null) {
            meanwhile.run();
        }
        if (mainThreadBusy || unansweredTries.getAndUpdate(left -> Math.max(0, left - 1)) > 0) {
            return new TimedFuture<>(waitedFor);
        }
        if (mainThread != null) {
            return mainThread.submit(() -> {
                Runnable first = onTheMainThreadFirst.getAndSet(null);
                if (first != null) {
                    first.run();
                }
                return asTheMainThread.call();
            });
        }
        FutureTask<T> task = new FutureTask<>(asTheMainThread);
        task.run();
        Runnable after = afterEveryHandOff;
        if (after != null) {
            after.run();
        }
        return task;
    }

    @Override
    public boolean isMainServerThread() {
        return runningHandedWork.get() && !handOffRunsOffTheMainThread;
    }

    @Override
    public Instant now() {
        return now;
    }

    /** Every line of the decision log handed on, in the order handed on (S0.2.5). */
    final List<LogLine> logged = new CopyOnWriteArrayList<>();

    /** What the game does as a line of the log is handed on, with the loop's lock held, for as long as it is set. */
    volatile Runnable asALineIsLogged = () -> { };

    @Override
    public void log(LogLine line) {
        logged.add(line);
        asALineIsLogged.run();
    }

    static Snapshot snapshotNumbered(int number) {
        return snapshotNumbered(number, Presence.HERE);
    }

    static Snapshot snapshotNumbered(int number, Presence presence) {
        return snapshotNumbered(number, presence, 2.0);
    }

    static Snapshot snapshotNumbered(int number, Presence presence, Double blocksAway) {
        Snapshot.Companion companion = new Snapshot.Companion("Ranger", presence,
                new Snapshot.Place("world", 10, 64, -3), 20.0, 20.0, number, Snapshot.HungerState.STEADY,
                Snapshot.Order.FOLLOW, null, null, List.of(), Map.of(), null, null);
        Snapshot.Owner owner = new Snapshot.Owner(new Snapshot.Place("world", 12, 64, -3), blocksAway, false, false);
        return new Snapshot(companion, owner);
    }

    @SuppressWarnings("unchecked")
    static int foodOf(Map<String, Object> event) {
        Map<String, Object> snapshot = (Map<String, Object>) event.get("snapshot");
        return (Integer) ((Map<String, Object>) snapshot.get("companion")).get("food");
    }
}
