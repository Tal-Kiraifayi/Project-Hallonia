package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.Reach;
import java.util.function.Consumer;
import org.bukkit.Location;
import org.bukkit.block.Block;

/**
 * The companion's hand at a tree: the block it is breaking, whether that is a log or a leaf, and what came
 * of it. A log that breaks is counted as cut. A leaf that breaks is headway, so the errand's time allowed for
 * a walk or a drop starts again. A refusal ends its work at that tree, so each tree is refused at most once.
 */
final class TreeHands {
    private final BlockBreaker breaker = new BlockBreaker();
    private final Runnable onHeadway;
    private final Consumer<BlockBreaker.Result> onRefused;
    private Tree tree;
    private boolean breakingLog;
    private int cutFromTree;
    private int cutInAll;
    private int cutWithoutDrops;
    private boolean refused;

    /**
     * {@code onHeadway} is run on the tick a leaf breaks, {@code onRefused} once for a tree at which a log or a leaf
     * would not break, with the hand's answer.
     */
    TreeHands(Runnable onHeadway, Consumer<BlockBreaker.Result> onRefused) {
        this.onHeadway = onHeadway;
        this.onRefused = onRefused;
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

    /** The logs cut in this errand, those that dropped nothing among them. */
    int cutInAll() {
        return cutInAll;
    }

    /** The logs cut in this errand that dropped nothing, as another plugin wanted it. */
    int cutWithoutDrops() {
        return cutWithoutDrops;
    }

    private void note(Worker worker, BlockBreaker.Result result) {
        switch (result) {
            case BROKE, BROKE_WITHOUT_DROPS -> noteBroken(result == BlockBreaker.Result.BROKE_WITHOUT_DROPS);
            case REFUSED, PROTECTED, OWNER_AWAY -> {
                refused = true;
                worker.say().accept("not allowed to cut the " + tree.describe());
                onRefused.accept(result);
            }
            case WORKING, RESTING, GONE, CANCELLED -> { }
        }
    }

    private void noteBroken(boolean withoutDrops) {
        if (breakingLog) {
            cutFromTree++;
            cutInAll++;
            cutWithoutDrops += withoutDrops ? 1 : 0;
        } else {
            // A leaf out of the way is headway: the time allowed for the walk or the drop starts again.
            onHeadway.run();
        }
    }
}
