package dev.hallonia.spike.paper.errand;

import dev.hallonia.spike.core.Reach;
import dev.hallonia.spike.paper.work.Worker;
import dev.hallonia.spike.paper.world.Tree;
import java.util.HashSet;
import java.util.Set;
import java.util.function.Consumer;
import org.bukkit.Location;
import org.bukkit.block.Block;

/**
 * The companion's hand at a tree: the block it is breaking, whether that is a log or a leaf, and what came
 * of it. A log that breaks is counted as cut. A leaf that breaks is headway, so the errand's time allowed for
 * a walk or a drop starts again. A refusal ends its work at that tree, so each tree is refused at most once.
 */
final class TreeHands {
    /**
     * A block of a tree that would not break.
     *
     * @param why the hand's answer
     * @param aLog false for a leaf
     * @param cutBefore how many logs of the tree it had cut by then
     */
    record Refusal(BlockBreaker.Result why, boolean aLog, int cutBefore) {
        /**
         * True if the tree, or what is left of it, stays standing because of it. A leaf refused once the tree is being
         * felled, one trimmed for a sapling or with a drop on it, is no refused tree.
         */
        boolean leavesTheTree() {
            return aLog || leavesTheTreeWhole();
        }

        boolean leavesTheTreeWhole() {
            return cutBefore == 0;
        }
    }

    private final BlockBreaker breaker = new BlockBreaker();
    private final Runnable onHeadway;
    private final Consumer<Refusal> onRefused;
    private Tree tree;
    private boolean breakingLog;
    private Block inHand;
    /** What it broke at this tree: another plugin can put a block back without end. */
    private final Set<Block> broken = new HashSet<>();
    /** What went at two questions in this errand: it may stand again, and is not asked for a third time. */
    private final Set<Block> goneAgain = new HashSet<>();
    private int cutFromTree;
    private int cutInAll;
    private int cutWithoutDrops;
    private boolean refused;

    /**
     * {@code onHeadway} is run on the tick a leaf breaks, and on each tick the hand waits for a dead owner, so that no
     * time allowed for a walk or a drop runs out on it; {@code onRefused} once for a tree at which a log or a leaf
     * would not break.
     */
    TreeHands(Runnable onHeadway, Consumer<Refusal> onRefused) {
        this.onHeadway = onHeadway;
        this.onRefused = onRefused;
    }

    /** At a new tree nothing is cut and nothing refused yet. */
    void newTree(Tree next) {
        tree = next;
        cutFromTree = 0;
        refused = false;
        broken.clear();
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
        inHand = block;
        note(worker, breaker.start(worker, block));
    }

    /** One more tick on the block in hand, standing still. */
    void hit(Worker worker) {
        worker.steering().stop();
        note(worker, breaker.tick(worker));
    }

    /**
     * True if nothing at this tree was refused, the block is not one that was put back ({@link #leavesAlone}: a plugin
     * that takes a leaf and restores it would be asked without end) and it is within a player's reach of its eyes.
     */
    boolean canBreak(Worker worker, Block block) {
        Location eye = worker.body().getEyeLocation();
        return !refused && !leavesAlone(block)
                && Reach.covers(eye.getX(), eye.getY(), eye.getZ(), block.getX(), block.getY(), block.getZ());
    }

    /** True for a block that is not tried again though it stands: it was put back. */
    boolean leavesAlone(Block block) {
        return broken.contains(block) || goneAgain.contains(block);
    }

    boolean refused() {
        return refused;
    }

    int cutFromTree() {
        return cutFromTree;
    }

    /** The logs cut in this errand, those cut without drops among them. */
    int cutInAll() {
        return cutInAll;
    }

    /** The logs cut in this errand whose drops another plugin switched off; it may have dropped them itself. */
    int cutWithoutDrops() {
        return cutWithoutDrops;
    }

    private void note(Worker worker, BlockBreaker.Result result) {
        switch (result) {
            case BROKE, BROKE_WITHOUT_DROPS -> noteBroken(result == BlockBreaker.Result.BROKE_WITHOUT_DROPS);
            case REFUSED, PROTECTED, OWNER_AWAY, KEEPS_CHANGING -> {
                refused = true;
                worker.say().accept("not allowed to cut " + (breakingLog ? "the " : "a leaf at the ")
                        + tree.describe());
                onRefused.accept(new Refusal(result, breakingLog, cutFromTree));
            }
            case GONE_AGAIN -> goneAgain.add(inHand);
            case WORKING -> {
                if (breaker.waitsForTheOwner()) {
                    onHeadway.run();
                }
            }
            case RESTING, GONE, CANCELLED -> { }
        }
    }

    private void noteBroken(boolean withoutDrops) {
        boolean wasPutBack = !broken.add(inHand);
        if (breakingLog) {
            cutFromTree++;
            cutInAll++;
            cutWithoutDrops += withoutDrops ? 1 : 0;
        } else if (!wasPutBack) {
            // A leaf out of the way is headway: the time allowed for the walk or the drop starts again.
            onHeadway.run();
        }
    }
}
