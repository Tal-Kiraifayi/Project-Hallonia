package dev.hallonia.spike.core.loop;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;

/**
 * One companion's queued events, by every rule of the loop contract's section 6: first in, first out; a longest length,
 * with what goes when it is full; timers merged; each event delivered once; and what an order that raises the version
 * does to what still waits. Not safe across threads by itself: {@link Loop} guards it.
 */
final class EventQueue {
    private final int longest;
    private final List<QueuedEvent> events = new ArrayList<>();

    EventQueue(int longest) {
        this.longest = longest;
    }

    /** Events are queued in the order they are made, which is the order of {@code made_at}. */
    QueueChange offer(QueuedEvent event) {
        if (event.kind() == EventKind.TIMER && firstOf(EventKind.TIMER).isPresent()) {
            return QueueChange.notQueued(event, List.of());
        }
        if (events.size() < longest) {
            events.add(event);
            return QueueChange.queuedDropping(event, List.of());
        }
        return offerWhenFull(event);
    }

    /**
     * Contract, section 6, "When full": the oldest goal-finished or timer goes first. With none left, a new one of those
     * is dropped, and a new request or no-row-matches drops the oldest request. A no-row-matches is never dropped: with
     * nothing but those queued, it is queued beyond the limit.
     */
    private QueueChange offerWhenFull(QueuedEvent event) {
        Optional<QueuedEvent> remakeable = first(queued -> queued.kind().isMadeAgainByTheGame());
        if (remakeable.isPresent()) {
            return replace(remakeable.get(), event);
        }
        if (event.kind().isMadeAgainByTheGame()) {
            return QueueChange.notQueued(event, List.of(event));
        }
        Optional<QueuedEvent> oldestRequest = firstOf(EventKind.REQUEST);
        if (oldestRequest.isPresent()) {
            return replace(oldestRequest.get(), event);
        }
        if (event.kind() == EventKind.NO_ROW_MATCHES) {
            events.add(event);
            return QueueChange.queuedDropping(event, List.of());
        }
        return requestAtAQueueOfNoRowMatches(event);
    }

    /**
     * OPEN, asked of the TPM: a request arriving at a full queue that holds only no-row-matches events. The contract's
     * rule is "a new request ... drops the oldest request"; read literally, the oldest request there is the new one, so
     * it is dropped. Kept in this one method so that a ruling is a change here only.
     */
    private QueueChange requestAtAQueueOfNoRowMatches(QueuedEvent request) {
        return QueueChange.notQueued(request, List.of(request));
    }

    private QueueChange replace(QueuedEvent dropped, QueuedEvent added) {
        events.remove(dropped);
        events.add(added);
        return QueueChange.queuedDropping(added, List.of(dropped));
    }

    Optional<QueuedEvent> head() {
        return events.isEmpty() ? Optional.empty() : Optional.of(events.getFirst());
    }

    /** Delivered once: the event is taken off the queue as it is delivered (contract, section 6). */
    void remove(QueuedEvent event) {
        events.remove(event);
    }

    /**
     * An order from the AI raised the version: a queued goal-finished or timer is dropped (N5), a request or a
     * no-row-matches is given a fresh snapshot when it is delivered.
     */
    List<QueuedEvent> afterAiOrder() {
        List<QueuedEvent> dropped = dropAll(queued -> queued.kind().isMadeAgainByTheGame());
        events.forEach(QueuedEvent::markForRefresh);
        return dropped;
    }

    /**
     * An order the owner typed raised the version: a queued request is dropped (N11), and so are a goal-finished and a
     * timer (N5: "when an order comes in between", whoever gave it); a no-row-matches is given a fresh snapshot.
     */
    List<QueuedEvent> afterTypedOrder() {
        List<QueuedEvent> dropped = dropAll(queued -> queued.kind() != EventKind.NO_ROW_MATCHES);
        events.forEach(QueuedEvent::markForRefresh);
        return dropped;
    }

    /** The companion ended: everything queued goes, a no-row-matches included (contract, section 6). */
    List<QueuedEvent> clear() {
        return dropAll(queued -> true);
    }

    List<QueuedEvent> events() {
        return List.copyOf(events);
    }

    private List<QueuedEvent> dropAll(Predicate<QueuedEvent> going) {
        List<QueuedEvent> dropped = events.stream().filter(going).toList();
        events.removeAll(dropped);
        return dropped;
    }

    private Optional<QueuedEvent> first(Predicate<QueuedEvent> wanted) {
        return events.stream().filter(wanted).findFirst();
    }

    private Optional<QueuedEvent> firstOf(EventKind kind) {
        return first(queued -> queued.kind() == kind);
    }
}
