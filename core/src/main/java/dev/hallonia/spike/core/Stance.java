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

    /** The furthest from its owner, straight across, that a companion still fights or works on an errand: one chunk. */
    public static final double LEASH = 16.0;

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

    /** A fight never pulls the companion further from its owner than this; past it, following wins. */
    public final boolean ownerWithinLeash(Position body) {
        Position at = owner.position();
        return at.world().equals(body.world())
                && HorizontalDistance.between(body.x(), body.z(), at.x(), at.z()) <= LEASH;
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
            walkToOwner(steering, noWay);
        }
    }

    /** The walk of following, whatever the order is, and it stays as it is: for when there is another reason to go. */
    public final void walkToOwner(Steering steering, NoWayNotice noWay) {
        steering.tick(owner.position());
        noWay.update(steering);
    }
}
