package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.Reach;
import org.bukkit.Location;
import org.bukkit.block.Block;

/**
 * The companion's hand at a tree: the block it is breaking, whether that is a log or a leaf, and what came
 * of it. A log that breaks is counted as cut. A leaf that breaks is headway, so the errand's time allowed for
 * a walk or a drop starts again. A refusal ends its work at that tree.
 */
final class TreeHands {
    private final BlockBreaker breaker = new BlockBreaker();
    private final Runnable onHeadway;
    private Tree tree;
    private boolean breakingLog;
    private int cutFromTree;
    private int cutInAll;
    private boolean refused;

    /** {@code onHeadway} is run on the tick a leaf breaks. */
    TreeHands(Runnable onHeadway) {
        this.onHeadway = onHeadway;
    }

    /** At a new tree nothing is cut and nothing refused yet. */
    void newTree(Tree next) {
        tree = next;
        cutFromTree = 0;
        refused = false;
    }

    boolean isBusy() {
        return breaker.isBusy();
    }

    void pause(Worker worker) {
        breaker.pause(worker);
    }

    /** The first tick on a log or a leaf. */
    void start(Worker worker, Block block, boolean isLog) {
        breakingLog = isLog;
        note(worker, breaker.start(worker, block));
    }

    /** One more tick on the block in hand, standing still. */
    void hit(Worker worker) {
        worker.steering().stop();
        note(worker, breaker.tick(worker));
    }

    /** True if nothing at this tree was refused and the block is within a player's reach of its eyes. */
    boolean canBreak(Worker worker, Block block) {
        Location eye = worker.body().getEyeLocation();
        return !refused && Reach.covers(eye.getX(), eye.getY(), eye.getZ(), block.getX(), block.getY(), block.getZ());
    }

    boolean refused() {
        return refused;
    }

    int cutFromTree() {
        return cutFromTree;
    }

    int cutInAll() {
        return cutInAll;
    }

    private void note(Worker worker, BlockBreaker.Result result) {
        if (result == BlockBreaker.Result.BROKE && breakingLog) {
            cutFromTree++;
            cutInAll++;
        } else if (result == BlockBreaker.Result.BROKE) {
            // A leaf out of the way is headway: the time allowed for the walk or the drop starts again.
            onHeadway.run();
        } else if (result == BlockBreaker.Result.REFUSED) {
            refused = true;
            worker.say().accept("not allowed to cut the " + tree.describe());
        }
    }
}
