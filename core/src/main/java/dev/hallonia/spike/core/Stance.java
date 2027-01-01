package dev.hallonia.spike.core;

import java.util.Locale;

/**
 * A companion's standing order, follow or hold, and the walking that carries it out: following their owner or holding
 * their post. It keeps no body: each call is given the body's steering.
 */
public class Stance {
    public enum Order {
        FOLLOW, HOLD;

        /** The word the owner gives it by, which the triage table knows it by. */
        public String word() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    private final Owner owner;
    private Order order = Order.FOLLOW;

    public Stance(Owner owner) {
        this.owner = owner;
    }

    public final Order order() {
        return order;
    }

    public final boolean isFollowing() {
        return order == Order.FOLLOW;
    }

    /** The order from now on, once the work in hand has been weighed against it and it was obeyed. */
    public final void obeyed(Order newOrder) {
        order = newOrder;
    }

    /**
     * Following, it walks however far its owner is, goes round what it cannot cross, and says once when it has
     * found no way or cannot keep up. It is never put beside its owner while it follows (owner, 2026-12-05, on
     * following: "Ranger should not be teleporting to me").
     */
    public final void followOrHold(Steering steering, NoWayNotice noWay) {
        if (order == Order.HOLD) {
            steering.stop();
        } else {
            steering.tick(owner.position());
            noWay.update(steering);
        }
    }
}
