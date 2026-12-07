package dev.hallonia.spike.core.loop;

import java.util.List;

/**
 * What putting an event on the queue did: the event that was made, whether it was queued, and which events were dropped
 * to make room (each an {@code event_made} and an {@code event_dropped} line once the decision log exists, S0.2.5). A
 * timer merged into one already queued is neither queued nor dropped.
 */
public record QueueChange(QueuedEvent event, boolean queued, List<QueuedEvent> dropped) {
    /**
     * True if the event was made and dropped at once, as it arrived at a full queue: its {@code event_made} line then comes
     * before its {@code event_dropped} line (contract, section 5; S0.2.5, criterion 8). A timer merged into one already
     * queued is neither.
     */
    public boolean droppedAsItArrived() {
        return !queued && dropped.contains(event);
    }

    static QueueChange queuedDropping(QueuedEvent event, List<QueuedEvent> dropped) {
        return new QueueChange(event, true, List.copyOf(dropped));
    }

    static QueueChange notQueued(QueuedEvent event, List<QueuedEvent> dropped) {
        return new QueueChange(event, false, List.copyOf(dropped));
    }
}
