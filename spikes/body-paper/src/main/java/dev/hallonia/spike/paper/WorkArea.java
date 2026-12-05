package dev.hallonia.spike.paper;

import org.bukkit.Location;

/**
 * Where a companion may work on a gathering errand: near its owner. It looks for work within the search
 * range of its owner and drops the errand when its owner is further from it than the leash. The leash is
 * the distance at which the companion also drops a fight, so it never works where it would not defend itself.
 */
final class WorkArea {
    /** Work is looked for this close to the owner. */
    static final double SEARCH_RANGE = 12.0;
    /** The errand stops, and a fight is dropped, when the owner is further from the companion than this. */
    static final double LEASH = 16.0;

    private WorkArea() {
    }

    static boolean ownerIsFar(Worker worker) {
        Location owner = worker.owner().location();
        Location here = worker.body().getLocation();
        return owner.getWorld() != here.getWorld() || FollowSteering.horizontalDistance(owner, here) > LEASH;
    }
}
