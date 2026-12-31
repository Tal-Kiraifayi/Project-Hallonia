package dev.hallonia.spike.paper.errand;

import dev.hallonia.spike.core.WalkAllowance;
import dev.hallonia.spike.paper.work.Worker;
import org.bukkit.Location;

/**
 * Walking to a spot to stand at, for gathering work that is not one block: the foot of a tree, a crop's
 * plot. It reports in {@link Approach}'s states and allows the same walking time, but its rule for being
 * there differs in substance, so it is not an {@link Approach}: it is there once the steering has stopped
 * at the stand distance (an approach is there as soon as a block is in reach), it never answers GONE (the
 * errand checks its own target), and on NO_WAY it leaves the steering as it is.
 *
 * @platform.paper walk-allowance: Here and in Approach a walk's time is counted by Entity#getTicksLived of the body
 *     ({@link WalkAllowance}), which stands still while the server does not tick the body. Tested in one local run
 *     on 2026-12-27: gather_order_while_the_body_is_not_ticked_still_fells_the_tree failed without this and passed
 *     with it.
 * @platform.neoforge walk-allowance: The mod's companion has no errands, so nothing walks to a spot there. The body's
 *     age would be Entity.tickCount. Not built.
 */
public final class WalkToSpot {
    /** One tick of walking towards a spot. Returns false if the spot is too far to walk to. */
    public interface Stride {
        boolean towards(Worker worker, Location spot, double standDistance);
    }

    /** The plain stride: the steering closes in on the spot. */
    public static final Stride STEERING =
            (worker, spot, standDistance) -> worker.steering().closeIn(spot, standDistance);

    private final Location spot;
    private final double standDistance;
    private final Stride stride;
    private final WalkAllowance allowance = new WalkAllowance(Approach.MOST_WALKING_TICKS);

    public WalkToSpot(Location spot, double standDistance, Stride stride) {
        this.spot = spot;
        this.standDistance = standDistance;
        this.stride = stride;
    }

    /** Called every tick of the walk. The allowance is counted after the stride, so headway on it counts. */
    public Approach.State tick(Worker worker) {
        allowance.count(worker.body().getTicksLived());
        boolean canWalkThere = stride.towards(worker, spot, standDistance);
        if (!canWalkThere || allowance.isSpent()) {
            return Approach.State.NO_WAY;
        }
        return worker.steering().isWalking() ? Approach.State.WALKING : Approach.State.THERE;
    }

    /** A fresh allowance: for a new start of the walk, or after headway such as a leaf broken out of the way. */
    public void restartClock() {
        allowance.restart();
    }
}
