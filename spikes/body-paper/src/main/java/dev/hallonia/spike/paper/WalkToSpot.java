package dev.hallonia.spike.paper;

import org.bukkit.Location;

/**
 * Walking to a spot to stand at, for gathering work that is not one block: the foot of a tree, a crop's
 * plot. It reports in {@link Approach}'s states and allows the same walking time, but its rule for being
 * there differs in substance, so it is not an {@link Approach}: it is there once the steering has stopped
 * at the stand distance (an approach is there as soon as a block is in reach), it never answers GONE (the
 * errand checks its own target), and on NO_WAY it leaves the steering as it is.
 */
final class WalkToSpot {
    /** One tick of walking towards a spot. Returns false if the spot is too far to walk to. */
    interface Stride {
        boolean towards(Worker worker, Location spot, double standDistance);
    }

    /** The plain stride: the steering closes in on the spot. */
    static final Stride STEERING = (worker, spot, standDistance) -> worker.steering().closeIn(spot, standDistance);

    private final Location spot;
    private final double standDistance;
    private final Stride stride;
    private int walkingTicks;

    WalkToSpot(Location spot, double standDistance, Stride stride) {
        this.spot = spot;
        this.standDistance = standDistance;
        this.stride = stride;
    }

    /** Called every tick of the walk. The allowance is counted after the stride, so headway on it counts. */
    Approach.State tick(Worker worker) {
        walkingTicks++;
        boolean canWalkThere = stride.towards(worker, spot, standDistance);
        if (!canWalkThere || walkingTicks > Approach.MOST_WALKING_TICKS) {
            return Approach.State.NO_WAY;
        }
        return worker.steering().isWalking() ? Approach.State.WALKING : Approach.State.THERE;
    }

    /** A fresh allowance: for a new start of the walk, or after headway such as a leaf broken out of the way. */
    void restartClock() {
        walkingTicks = 0;
    }
}
