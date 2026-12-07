package dev.hallonia.spike.core.loop;

import java.util.List;

/**
 * What putting an event on the queue did: the event that was made, whether it was queued, and which events were dropped
 * to make room (each an {@code event_made} and an {@code event_dropped} line once the decision log exists, S0.2.5). A
 * timer merged into one already queued is neither queued nor dropped.
 */
public record QueueChange(QueuedEvent event, boolean queued, List<QueuedEvent> dropped) {
    static QueueChange queuedDropping(QueuedEvent event, List<QueuedEvent> dropped) {
        return new QueueChange(event, true, List.copyOf(dropped));
    }

    static QueueChange notQueued(QueuedEvent event, List<QueuedEvent> dropped) {
        return new QueueChange(event, false, List.copyOf(dropped));
    }
}
