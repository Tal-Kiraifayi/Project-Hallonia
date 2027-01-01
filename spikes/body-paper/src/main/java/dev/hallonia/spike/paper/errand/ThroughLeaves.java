package dev.hallonia.spike.paper.errand;

import dev.hallonia.spike.paper.work.Worker;
import dev.hallonia.spike.paper.world.FollowSteering;
import dev.hallonia.spike.paper.world.Tree;
import java.util.List;
import org.bukkit.Location;
import org.bukkit.block.Block;

/**
 * Walking among trees, to the trunk or to a drop. A short oak's lowest leaves hang at head height. When
 * leaves the game grew stop it, it breaks the leaf in front of it, as a player does, and walks on. While its
 * hand is busy it stands and hits instead of walking. Once a block of the tree was refused it breaks no more leaves
 * there, so that one leaf is not asked for again and again. A leaf that another plugin put back is left alone too
 * ({@link TreeHands#leavesAlone}): it walks on against it, as with nothing to cut, until the walk's own time is up.
 */
final class ThroughLeaves implements WalkToSpot.Stride {
    private static final double NO_PROGRESS = 0.01;
    private static final int STUCK_TICKS = 8;
    private static final double ONE_STEP = 0.9;
    /**
     * A block the body's side runs along without pressing into is not in its way: so far inside its edge it looks. The
     * game's own measure: a block stops a body that reaches over its edge by more than this (VoxelShape.collideX, the
     * game's source). With 0.001 here, a leaf met by less than that stopped the body and was not found (known issue
     * HAL-DEF-13).
     */
    private static final double ONLY_TOUCHING = 1.0E-7;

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
        if (worker.steering().isWalking() && isStuck(worker) && !hands.refused()) {
            Block leaf = leafInTheWay(worker.body().getLocation(), target, worker.body().getWidth() / 2);
            if (leaf != null && !hands.leavesAlone(leaf)) {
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
     * A grown leaf one step ahead, at foot or head height: from the body's middle first, straight on and then along
     * each axis, and last from the edges of its box along each axis, for a leaf that only its side meets (known issue
     * HAL-DEF-13). The body is under a block wide, so its two edges see every column its face can press against.
     */
    private static Block leafInTheWay(Location here, Location target, double halfWidth) {
        double yaw = Math.toRadians(FollowSteering.yawTowards(here, target));
        double stepX = -Math.sin(yaw) * ONE_STEP;
        double stepZ = Math.cos(yaw) * ONE_STEP;
        double edge = halfWidth - ONLY_TOUCHING;
        for (double[] step : new double[][] {{stepX, stepZ}, {stepX, 0.0}, {0.0, stepZ},
                {stepX, edge}, {stepX, -edge}, {edge, stepZ}, {-edge, stepZ}}) {
            Block ahead = here.clone().add(step[0], 0.0, step[1]).getBlock();
            for (Block inTheWay : List.of(ahead.getRelative(0, 1, 0), ahead)) {
                // Tree.isGrownLeaf reads nothing in a column that is not loaded.
                if (Tree.isGrownLeaf(inTheWay)) {
                    return inTheWay;
                }
            }
        }
        return null;
    }
}
