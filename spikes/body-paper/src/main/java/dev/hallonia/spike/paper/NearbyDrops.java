package dev.hallonia.spike.paper;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.bukkit.Location;
import org.bukkit.entity.Item;

/**
 * What lies near a gathering errand's spot for the companion to walk to and take, less the drops it has
 * given up on in this errand. Each errand says how far from its spot it looks.
 */
final class NearbyDrops {
    private final double radius;
    private final Set<UUID> givenUp = new HashSet<>();

    NearbyDrops(double radius) {
        this.radius = radius;
    }

    double radius() {
        return radius;
    }

    /** As {@link Pickup#lyingNear}: nearest to the companion first. */
    List<Item> lyingNear(Worker worker, Location spot) {
        return Pickup.lyingNear(worker, spot, radius, givenUp);
    }

    /** As {@link Pickup#walkableNear}: the same, whether or not the pack has room for them. */
    List<Item> walkableNear(Worker worker, Location spot) {
        return Pickup.walkableNear(worker, spot, radius, givenUp);
    }

    /** A drop given up on is not looked at again in this errand. */
    void giveUp(Item drop) {
        givenUp.add(drop.getUniqueId());
    }

    boolean isGivenUp(Item drop) {
        return givenUp.contains(drop.getUniqueId());
    }
}
