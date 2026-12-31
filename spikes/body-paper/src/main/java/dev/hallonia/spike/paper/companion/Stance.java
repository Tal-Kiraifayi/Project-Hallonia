package dev.hallonia.spike.paper.companion;

import dev.hallonia.spike.paper.owner.Owner;
import dev.hallonia.spike.paper.work.WorkArea;
import dev.hallonia.spike.paper.world.FollowSteering;
import java.util.Locale;
import org.bukkit.Location;
import org.bukkit.entity.Mannequin;

/**
 * A companion's standing order, follow or hold, and the walking that carries it out: following their owner or holding
 * their post, being put beside their owner, and the leash a fight keeps to. It keeps no body: each call is given the
 * body and its steering.
 */
public final class Stance {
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

    public Order order() {
        return order;
    }

    public boolean isFollowing() {
        return order == Order.FOLLOW;
    }

    /** The order from now on, once the work in hand has been weighed against it and it was obeyed. */
    public void obeyed(Order newOrder) {
        order = newOrder;
    }

    /**
     * Following, it walks however far its owner is, goes round what it cannot cross, and says once when it has
     * found no way or cannot keep up. It is never put beside its owner while it follows (owner, 2026-12-05, on
     * following: "Ranger should not be teleporting to me").
     */
    public void followOrHold(Mannequin body, FollowSteering steering, NoWayNotice noWay) {
        if (order == Order.HOLD) {
            steering.stop();
        } else {
            steering.tick(owner.location());
            noWay.update(steering, body.getLocation());
        }
    }

    /**
     * Brought to a standing place beside its owner; with none, or a body that cannot be moved, it stays. True if moved.
     */
    public boolean moveTo(Location place, FollowSteering steering) {
        return place != null && steering.putAt(place);
    }

    /** A fight never pulls the companion further from its owner than this; past it, following wins. */
    public boolean ownerWithinLeash(Mannequin body) {
        Location at = owner.location();
        return at.getWorld() == body.getWorld()
                && FollowSteering.horizontalDistance(body.getLocation(), at) <= WorkArea.LEASH;
    }

    /**
     * True while the owner is in the body's world, however far. For the walk to a bed at night only: the leash yields
     * to it, and the way-finding's own budget bounds the walk (owner, 2026-12-26, a free bed within 30 blocks of
     * theirs).
     */
    public boolean ownerInTheWorld(Mannequin body) {
        return owner.location().getWorld() == body.getWorld();
    }
}
