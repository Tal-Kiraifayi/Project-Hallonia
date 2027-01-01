package dev.hallonia.spike.paper.work;

import dev.hallonia.spike.core.Stance;
import dev.hallonia.spike.paper.world.FollowSteering;
import org.bukkit.Location;

/**
 * Where a companion may work on a gathering errand: near its owner. It looks for work within the search
 * range of its owner and drops the errand when its owner is further from it than the leash. The leash is
 * the distance at which the companion also drops a fight, so it never works where it would not defend itself.
 * When it finds no work in range it looks further, to tell its owner where the nearest is.
 */
public final class WorkArea {
    /** Work is looked for this close to the owner: one chunk. */
    public static final double SEARCH_RANGE = 16.0;
    /** How far from the owner it looks, with no work in range, for the nearest it could do: three chunks. */
    public static final double FAR_SIGHT = 48.0;
    /** The errand stops, and a fight is dropped, when the owner is further from the companion than this. */
    public static final double LEASH = Stance.LEASH;

    private WorkArea() {
    }

    public static boolean ownerIsFar(Worker worker) {
        Location owner = worker.owner().location();
        Location here = worker.body().getLocation();
        return owner.getWorld() != here.getWorld() || FollowSteering.horizontalDistance(owner, here) > LEASH;
    }
}
