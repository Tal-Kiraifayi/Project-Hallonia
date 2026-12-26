package dev.hallonia.spike.paper;

import java.util.List;
import org.bukkit.Location;
import org.bukkit.block.Block;

/**
 * Walking among trees, to the trunk or to a drop. A short oak's lowest leaves hang at head height. When
 * leaves the game grew stop it, it breaks the leaf in front of it, as a player does, and walks on. While its
 * hand is busy it stands and hits instead of walking.
 */
final class ThroughLeaves implements WalkToSpot.Stride {
    private static final double NO_PROGRESS = 0.01;
    private static final int STUCK_TICKS = 8;
    private static final double ONE_STEP = 0.9;

    private final TreeHands hands;
    private Location lastSpot;
    private int stuckTicks;

    ThroughLeaves(TreeHands hands) {
        this.hands = hands;
    }

    /** Returns false if the spot is too far to walk to. */
    @Override
    public boolean towards(Worker worker, Location target, double stopDistance) {
        if (hands.isBusy()) {
            hands.hit(worker);
            return true;
        }
        boolean canWalkThere = worker.steering().closeIn(target, stopDistance);
        if (worker.steering().isWalking() && isStuck(worker)) {
            Block leaf = leafInTheWay(worker.body().getLocation(), target, worker.body().getWidth() / 2);
            if (leaf != null) {
                hands.start(worker, leaf, false);
            }
        }
        return canWalkThere;
    }

    /** On a change of step the ticks without headway are counted afresh. */
    void restart() {
        stuckTicks = 0;
    }

    private boolean isStuck(Worker worker) {
        Location here = worker.body().getLocation();
        boolean still = lastSpot != null && FollowSteering.horizontalDistance(here, lastSpot) < NO_PROGRESS;
        stuckTicks = still ? stuckTicks + 1 : 0;
        lastSpot = here;
        return stuckTicks >= STUCK_TICKS;
    }

    /**
     * A grown leaf one step ahead, at foot or head height: straight on first, then to either side of that, and last
     * across the body's whole width at the face it walks into, to either side of its middle (known issue HAL-DEF-13: a
     * leaf only the body's side meets). {@code halfWidth} is the body's own, from its bounding box.
     */
    private static Block leafInTheWay(Location here, Location target, double halfWidth) {
        double yaw = Math.toRadians(FollowSteering.yawTowards(here, target));
        double stepX = -Math.sin(yaw) * ONE_STEP;
        double stepZ = Math.cos(yaw) * ONE_STEP;
        for (double[] step : new double[][] {{stepX, stepZ}, {stepX, 0.0}, {0.0, stepZ}}) {
            Block ahead = here.clone().add(step[0], 0.0, step[1]).getBlock();
            for (Block inTheWay : List.of(ahead.getRelative(0, 1, 0), ahead)) {
                // Tree.isGrownLeaf reads nothing in a column that is not loaded.
                if (Tree.isGrownLeaf(inTheWay)) {
                    return inTheWay;
                }
            }
        }
        for (int side : new int[] {1, -1}) {
            Block ahead = here.clone().add(stepX + side * Math.cos(yaw) * halfWidth, 0.0,
                    stepZ + side * Math.sin(yaw) * halfWidth).getBlock();
            for (Block inTheWay : List.of(ahead.getRelative(0, 1, 0), ahead)) {
                if (Tree.isGrownLeaf(inTheWay)) {
                    return inTheWay;
                }
            }
        }
        return null;
    }
}
