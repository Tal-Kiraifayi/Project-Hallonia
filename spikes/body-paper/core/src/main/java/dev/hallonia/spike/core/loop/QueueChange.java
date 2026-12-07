package dev.hallonia.spike.core.loop;

import java.util.List;

/**
 * What putting an event on the queue did: whether it was queued, and which events were dropped to make room (each an
 * {@code event_dropped} line once the decision log exists, S0.2.5). A timer merged into one already queued is neither.
 */
public record QueueChange(boolean queued, List<QueuedEvent> dropped) {
    static QueueChange queuedDropping(List<QueuedEvent> dropped) {
        return new QueueChange(true, List.copyOf(dropped));
    }

    static QueueChange notQueued(List<QueuedEvent> dropped) {
        return new QueueChange(false, List.copyOf(dropped));
    }
}
