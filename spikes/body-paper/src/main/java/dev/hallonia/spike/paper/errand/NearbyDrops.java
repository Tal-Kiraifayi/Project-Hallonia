package dev.hallonia.spike.paper.errand;

import dev.hallonia.spike.core.AskedOnce;
import dev.hallonia.spike.paper.work.Worker;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import org.bukkit.Location;
import org.bukkit.entity.Item;

/**
 * What lies near a gathering errand's spot for the companion to walk to and take, less the drops it has
 * given up on in this errand and those its owner may not take ({@link AskedOnce}). Each errand says how far from its
 * spot it looks. Once the job asks about no more items ({@link Pickup#asksNoMore}) none is one to walk to.
 */
public final class NearbyDrops {
    private final double radius;
    private final Set<UUID> givenUp = new HashSet<>();
    private final AskedOnce asked;
    private final BooleanSupplier asksNoMore;

    NearbyDrops(double radius) {
        this(radius, new AskedOnce());
    }

    NearbyDrops(double radius, AskedOnce asked) {
        this(radius, asked, () -> false);
    }

    /** {@code asksNoMore} says that no item is asked about any more, so that none lying there is walked to. */
    public NearbyDrops(double radius, AskedOnce asked, BooleanSupplier asksNoMore) {
        this.radius = radius;
        this.asked = asked;
        this.asksNoMore = asksNoMore;
    }

    public boolean asksNoMore() {
        return asksNoMore.getAsBoolean();
    }

    public double radius() {
        return radius;
    }

    /** As {@link Pickup#lyingNear}: nearest to the companion first. */
    public List<Item> lyingNear(Worker worker, Location spot) {
        return asksNoMore() ? List.of() : Pickup.lyingNear(worker, spot, radius, ignored());
    }

    /** As {@link Pickup#walkableNear}: the same, whether or not the pack has room for them. */
    public List<Item> walkableNear(Worker worker, Location spot) {
        return asksNoMore() ? List.of() : Pickup.walkableNear(worker, spot, radius, ignored());
    }

    /** A drop given up on is not looked at again in this errand. */
    public void giveUp(Item drop) {
        givenUp.add(drop.getUniqueId());
    }

    public boolean isGivenUp(Item drop) {
        return givenUp.contains(drop.getUniqueId()) || asked.isRefused(drop.getUniqueId());
    }

    private Set<UUID> ignored() {
        Set<UUID> ignored = new HashSet<>(givenUp);
        ignored.addAll(asked.refused());
        return ignored;
    }
}
