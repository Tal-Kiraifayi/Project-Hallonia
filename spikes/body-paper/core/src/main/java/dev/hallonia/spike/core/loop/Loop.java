package dev.hallonia.spike.core.loop;

import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.locks.Condition;
import java.util.concurrent.locks.ReentrantLock;

/**
 * The AI loop's core: the companions it knows, their versions and queues, and the two tools of S0.2.1. The game calls
 * the notices on its main server thread; the listener calls the tools on threads of its own, which never touch the game
 * (loop contract, section 6, "Threads"). One lock guards everything here; a wait call blocks on it with the wait timer
 * as its limit, and lets it go while the main server thread works for it.
 */
public final class Loop {
    private final LoopGame game;
    private final int queueLength;
    private final Duration waitLimit;
    private final HandOff handOff;
    private final Duration handOffLimit;
    private final ReentrantLock lock = new ReentrantLock();
    private final Condition changed = lock.newCondition();
    private final Map<String, TrackedCompanion> companions = new HashMap<>();
    private long companionsMade;
    private long latestWait;
    private int openWaits;

    public Loop(LoopGame game, int queueLength, Duration waitLimit, Duration handOffLimit) {
        this.game = game;
        this.queueLength = queueLength;
        this.waitLimit = waitLimit;
        this.handOff = new HandOff(game, handOffLimit);
        this.handOffLimit = handOffLimit;
    }

    public static Loop of(LoopGame game, LoopSettings settings) {
        return new Loop(game, settings.queueLength(), settings.waitLimit(), HandOff.LIMIT);
    }

    // ---- what the game tells the loop, on the main server thread ----

    /** A companion was made (its owner joined, or {@code /companion fresh}). Returns its id, new in this server run. */
    public String companionMade(String key) {
        lock.lock();
        try {
            Optional.ofNullable(companions.remove(key)).ifPresent(replaced -> replaced.queue().clear());
            companionsMade++;
            String id = String.valueOf(companionsMade);
            companions.put(key, new TrackedCompanion(key, id, queueLength));
            changed.signalAll();
            return id;
        } finally {
            lock.unlock();
        }
    }

    /** A companion ended: its queued events are dropped and returned, and an open wait call answers {@code session_ended}. */
    public List<QueuedEvent> companionEnded(String key) {
        lock.lock();
        try {
            TrackedCompanion ended = companions.remove(key);
            changed.signalAll();
            return ended == null ? List.of() : ended.queue().clear();
        } finally {
            lock.unlock();
        }
    }

    /**
     * Makes an event for this companion, with its version and a snapshot taken now, and puts it on its queue. Call on the
     * main server thread. Empty if the loop knows no such companion.
     */
    public Optional<QueueChange> raise(String key, EventDetail detail) {
        TrackedCompanion companion = tracked(key);
        if (companion == null) {
            return Optional.empty();
        }
        Optional<Snapshot> snapshot = game.snapshot(key);
        lock.lock();
        try {
            if (companions.get(key) != companion || snapshot.isEmpty()) {
                return Optional.empty();
            }
            QueuedEvent event = new QueuedEvent(companion.nextEventId(), detail, game.now(), companion.version(), snapshot.get());
            QueueChange change = companion.queue().offer(event);
            changed.signalAll();
            return Optional.of(change);
        } finally {
            lock.unlock();
        }
    }

    /** An order from the AI was applied and raised the version (S0.2.2 calls this). Returns the events it dropped. */
    public List<QueuedEvent> aiOrderRaisedVersion(String key) {
        return raiseVersion(key, true);
    }

    /** An order the owner typed was applied and raised the version (S0.2.2 calls this). Returns the events it dropped. */
    public List<QueuedEvent> typedOrderRaisedVersion(String key) {
        return raiseVersion(key, false);
    }

    private List<QueuedEvent> raiseVersion(String key, boolean byTheAi) {
        lock.lock();
        try {
            TrackedCompanion companion = companions.get(key);
            if (companion == null) {
                return List.of();
            }
            companion.raiseVersion();
            List<QueuedEvent> dropped = byTheAi ? companion.queue().afterAiOrder() : companion.queue().afterTypedOrder();
            changed.signalAll();
            return dropped;
        } finally {
            lock.unlock();
        }
    }

    // ---- the tools, on the listener's threads ----

    /** {@code wait_for_event} (contract, sections 1 and 6). Blocks for at most the wait timer. */
    public Map<String, Object> waitForEvent() {
        lock.lock();
        try {
            long ticket = ++latestWait;
            openWaits++;
            changed.signalAll();
            try {
                return waitAs(ticket);
            } finally {
                openWaits--;
            }
        } finally {
            lock.unlock();
        }
    }

    /** {@code get_status}: the one candidate's snapshot now. Takes nothing off the queue. */
    public Map<String, Object> getStatus() {
        String key;
        lock.lock();
        try {
            List<TrackedCompanion> found = candidates();
            if (found.size() != 1) {
                return Answers.refused(found.isEmpty() ? Answers.NO_COMPANION : Answers.MORE_THAN_ONE_COMPANION);
            }
            key = found.getFirst().key();
        } finally {
            lock.unlock();
        }
        Optional<Optional<Snapshot>> taken = handOff.run(
                () -> tracked(key) == null ? Optional.<Snapshot>empty() : game.snapshot(key));
        return taken.map(snapshot -> snapshot.map(Answers::snapshot).orElse(Answers.refused(Answers.NO_COMPANION)))
                .orElse(Answers.refused(Answers.SERVER_BUSY));
    }

    /** True while a {@code wait_for_event} call is open. Section 4's "gone" (S0.2.4) asks this too. */
    public boolean hasOpenWait() {
        lock.lock();
        try {
            return openWaits > 0;
        } finally {
            lock.unlock();
        }
    }

    // ---- the wait, with the lock held ----

    private Map<String, Object> waitAs(long ticket) {
        long deadline = System.nanoTime() + waitLimit.toNanos();
        String waitingFor = null;
        while (true) {
            if (ticket != latestWait) {
                return Answers.replaced();
            }
            if (waitingFor != null && !exists(waitingFor)) {
                return Answers.sessionEnded();
            }
            List<TrackedCompanion> found = candidates();
            if (found.size() == 1) {
                TrackedCompanion companion = found.getFirst();
                waitingFor = companion.id();
                Optional<QueuedEvent> head = companion.queue().head();
                if (head.isPresent()) {
                    Optional<Map<String, Object>> answer = deliver(companion, head.get(), ticket, deadline);
                    if (answer.isPresent()) {
                        return answer.get();
                    }
                    continue;
                }
            }
            long left = deadline - System.nanoTime();
            if (left <= 0L) {
                return timerRanOut();
            }
            try {
                changed.awaitNanos(left);
            } catch (InterruptedException stopping) {
                // The listener is stopping with the server: whatever is answered here is not sent.
                Thread.currentThread().interrupt();
                return timerRanOut();
            }
        }
    }

    /**
     * Delivered once, taken off the queue as it goes. Only an event a version rise marked for refresh goes through the
     * hand-off; every other is delivered with the snapshot it was made with. Empty if the queue must be looked at again:
     * it changed meanwhile, or the main server thread has not answered and the wait timer still runs.
     */
    private Optional<Map<String, Object>> deliver(TrackedCompanion companion, QueuedEvent head, long ticket, long deadline) {
        if (!head.needsRefresh()) {
            companion.queue().remove(head);
            return Optional.of(Answers.event(head));
        }
        if (deadline - System.nanoTime() <= 0L) {
            // No new hand-off once the wait timer has run out, whatever made the last one stale, so a wait call takes at
            // most its timer and one hand-off. The answer is the busy path's at its timer (contract, section 6); the event
            // stays first in the queue.
            return Optional.of(Answers.refused(Answers.SERVER_BUSY));
        }
        long triedAt = System.nanoTime();
        Optional<Optional<QueuedEvent>> answered = refreshedOnTheMainThread(companion, head);
        if (ticket != latestWait) {
            return Optional.of(Answers.replaced());
        }
        if (!exists(companion.id())) {
            return Optional.empty();
        }
        if (answered.isEmpty()) {
            return whenTheMainThreadIsBusyAtDelivery(deadline, triedAt);
        }
        Optional<QueuedEvent> fresh = answered.get();
        if (fresh.isEmpty() || companion.queue().head().orElse(null) != head
                || fresh.get().version() != companion.version()) {
            return Optional.empty();
        }
        companion.queue().remove(head);
        return Optional.of(Answers.event(fresh.get()));
    }

    /**
     * The event with the companion's current version and a snapshot taken now, both read on the main server thread in
     * one go. The lock is let go meanwhile, so the main thread is never kept waiting on a wait call, and may end the
     * companion meanwhile: then no snapshot is asked for, and the inner answer is empty. The outer answer is
     * empty when the main thread did not answer.
     */
    private Optional<Optional<QueuedEvent>> refreshedOnTheMainThread(TrackedCompanion companion, QueuedEvent head) {
        lock.unlock();
        try {
            return handOff.run(() -> tracked(companion.key()) != companion
                    ? Optional.<QueuedEvent>empty()
                    : game.snapshot(companion.key()).map(snapshot -> head.refreshed(versionOf(companion), snapshot)));
        } finally {
            lock.lock();
        }
    }

    /**
     * An event marked for a fresh snapshot, and the main server thread did not answer one try within 2 seconds. The event
     * stays first in the queue and keeps its {@code made_at}. While the wait timer runs, it is tried again; only once the
     * timer has run out with no snapshot does the call answer {@code server_busy}, as {@code more_than_one_companion} is
     * held to the timer, so a busy server never makes a fast loop. The next wait call tries again. So a wait call can
     * take its timer plus one try (47 seconds at the defaults). Loop contract, section 6 (Proposed); kept in this one method.
     *
     * <p>Tries are at most one a hand-off limit apart, so a main thread that refuses work at once (the plugin disabled)
     * is not asked in a fast loop; a change to the queue meanwhile wakes the call early. An interrupted call (the
     * listener stopping) stops trying and answers as when the timer runs out.
     */
    private Optional<Map<String, Object>> whenTheMainThreadIsBusyAtDelivery(long deadline, long triedAt) {
        if (deadline - System.nanoTime() <= 0L || Thread.currentThread().isInterrupted()) {
            return Optional.of(Answers.refused(Answers.SERVER_BUSY));
        }
        long untilTheNextTry = Math.min(handOffLimit.toNanos() - (System.nanoTime() - triedAt), deadline - System.nanoTime());
        if (untilTheNextTry > 0L) {
            try {
                changed.awaitNanos(untilTheNextTry);
            } catch (InterruptedException stopping) {
                Thread.currentThread().interrupt();
                return Optional.of(Answers.refused(Answers.SERVER_BUSY));
            }
        }
        return Optional.empty();
    }

    /** Contract, section 1: refused with more than one candidate, but only when the timer runs out, so no fast loop. */
    private Map<String, Object> timerRanOut() {
        List<TrackedCompanion> found = candidates();
        return switch (found.size()) {
            case 0 -> Answers.nothingYet(Answers.NONE);
            case 1 -> Answers.nothingYet(Answers.HERE);
            default -> Answers.refused(Answers.MORE_THAN_ONE_COMPANION);
        };
    }

    private List<TrackedCompanion> candidates() {
        return game.candidates().stream().map(companions::get).filter(Objects::nonNull).toList();
    }

    private boolean exists(String id) {
        return companions.values().stream().anyMatch(companion -> companion.id().equals(id));
    }

    private TrackedCompanion tracked(String key) {
        lock.lock();
        try {
            return companions.get(key);
        } finally {
            lock.unlock();
        }
    }

    private long versionOf(TrackedCompanion companion) {
        lock.lock();
        try {
            return companion.version();
        } finally {
            lock.unlock();
        }
    }

    // ---- for the unit tests ----

    List<QueuedEvent> queued(String key) {
        lock.lock();
        try {
            TrackedCompanion companion = companions.get(key);
            return companion == null ? List.of() : companion.queue().events();
        } finally {
            lock.unlock();
        }
    }

    long version(String key) {
        lock.lock();
        try {
            return companions.get(key).version();
        } finally {
            lock.unlock();
        }
    }
}
