package dev.hallonia.spike.core.loop;

/**
 * What the loop keeps for one companion while it exists: its id for this server run, its version (E-05) and its queue.
 * A {@code /companion fresh} companion of the same owner is a new one, with a new id and its version back at 0.
 */
final class TrackedCompanion {
    private final String key;
    private final String id;
    private final EventQueue queue;
    private long version;
    private long eventsMade;

    TrackedCompanion(String key, String id, int queueLength) {
        this.key = key;
        this.id = id;
        this.queue = new EventQueue(queueLength);
    }

    String key() {
        return key;
    }

    String id() {
        return id;
    }

    EventQueue queue() {
        return queue;
    }

    long version() {
        return version;
    }

    void raiseVersion() {
        version++;
    }

    /** {@code <companion id>-<event serial>}: unique in the server run and bound to this companion (contract, section 6). */
    String nextEventId() {
        eventsMade++;
        return id + "-" + eventsMade;
    }
}
