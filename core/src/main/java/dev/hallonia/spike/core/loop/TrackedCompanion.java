package dev.hallonia.spike.core.loop;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/**
 * What the loop keeps for one companion while it exists: its id for this server run, its version (E-05), its queue and
 * the events delivered to it.
 * A {@code /companion fresh} companion of the same owner is a new one, with a new id and its version back at 0.
 */
final class TrackedCompanion {
    /** An event a wait call returned: the version it was delivered with, its kind, and whether an order came for it. */
    static final class Delivered {
        private final long version;
        private final EventKind kind;
        private boolean answered;

        private Delivered(long version, EventKind kind) {
            this.version = version;
            this.kind = kind;
        }

        long version() {
            return version;
        }

        EventKind kind() {
            return kind;
        }

        /** True once an order for it was received: open point d counts every one, a refused one included. */
        boolean answered() {
            return answered;
        }

        void markAnswered() {
            answered = true;
        }
    }

    private final String key;
    private final String id;
    private final EventQueue queue;
    private final TypedOrderPace typedOrders = new TypedOrderPace();
    private final TypedOrderPace refusedOrders = new TypedOrderPace();
    private final Map<String, Delivered> delivered = new HashMap<>();
    /** The id of the event delivered last, or null. */
    private String lastDelivered;
    private long version;
    private long eventsMade;
    /** Where they are in a leave by themselves; not here, they are no candidate. */
    private Leave leave = Leave.HERE;
    /** The number of the putting away they are put away by, while {@link #leave} is {@link Leave#PUT_AWAY}. */
    private long putAwayNumber;
    private boolean noticeDue;

    /**
     * {@code LEAVING} from the moment the loop has them leave by themselves, until the game says they are put away
     * ({@code PUT_AWAY}); {@code HERE} again once they come back. Only a companion put away can be brought back.
     */
    enum Leave { HERE, LEAVING, PUT_AWAY }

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

    TypedOrderPace typedOrders() {
        return typedOrders;
    }

    /** Of the owner's orders refused as the backlog has no room, counted apart from those taken on. */
    TypedOrderPace refusedOrders() {
        return refusedOrders;
    }

    long version() {
        return version;
    }

    void raiseVersion() {
        version++;
    }

    /** True while they are leaving or put away: no candidate. */
    boolean isAway() {
        return leave != Leave.HERE;
    }

    boolean isPutAway() {
        return leave == Leave.PUT_AWAY;
    }

    long putAwayNumber() {
        return putAwayNumber;
    }

    void setLeaving() {
        leave = Leave.LEAVING;
    }

    /** @param number the session's number of that putting away: a return names it, and it is used up by one return */
    void setPutAway(long number) {
        leave = Leave.PUT_AWAY;
        putAwayNumber = number;
    }

    /** True from a return until its {@code returned} event is queued: kept apart from the queue, so no drop loses it */
    boolean noticeDue() {
        return noticeDue;
    }

    void setNoticeDue(boolean due) {
        noticeDue = due;
    }

    void setHere() {
        leave = Leave.HERE;
    }

    /** A wait call returned this event, as it was then: the AI may answer it with one order (contract, section 6). */
    void noteDelivered(QueuedEvent event) {
        delivered.put(event.id(), new Delivered(event.version(), event.kind()));
        lastDelivered = event.id();
    }

    /** Whether this is the event delivered last and no order came for it yet: the one the AI has in hand. */
    boolean hasInHand(String eventId) {
        return delivered(eventId).filter(event -> !event.answered()).isPresent() && eventId.equals(lastDelivered);
    }

    /**
     * The event delivered to this companion under this id, or empty: {@code refused_unknown_event}. A companion keeps
     * what it was delivered while it exists: at a request every 2 to 3 minutes, a few dozen ids an hour.
     */
    Optional<Delivered> delivered(String eventId) {
        return Optional.ofNullable(eventId == null ? null : delivered.get(eventId));
    }

    /** {@code <companion id>-<event serial>}: unique in the server run and bound to this companion (contract, section 6). */
    String nextEventId() {
        eventsMade++;
        return id + "-" + eventsMade;
    }
}
