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
     * is dropped, and a new request or no-row-matches drops the oldest request. With no request queued either, the queue
     * holds only no-row-matches events: a no-row-matches is never dropped, and a request is not lost to events the owner
     * did not ask for (Epic 0 design, S0.2.2, criterion 15), so either is queued beyond the limit. At most one request is
     * ever beyond it: the next request to arrive drops the oldest request, by the rule before.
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
        events.add(event);
        return QueueChange.queuedDropping(event, List.of());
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
     * timer (N5: "when an order comes in between", whoever gave it); a no-row-matches is given a fresh snapshot, and so
     * is a returned event, which stays: the owner's own {@code /companion come} is a typed order, and the AI app is
     * still to be told of the return once.
     */
    List<QueuedEvent> afterTypedOrder() {
        List<QueuedEvent> dropped = dropAll(
                queued -> queued.kind() != EventKind.NO_ROW_MATCHES && queued.kind() != EventKind.RETURNED);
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
