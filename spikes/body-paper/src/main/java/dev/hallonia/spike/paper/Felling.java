package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.GameTime;
import dev.hallonia.spike.paper.errand.Pickup;
import dev.hallonia.spike.paper.work.Toolbelt;
import dev.hallonia.spike.paper.work.Worker;
import dev.hallonia.spike.paper.world.Tree;
import java.util.List;
import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.entity.Item;
import org.bukkit.inventory.ItemStack;

/**
 * The work at the trunk, one tick at a time: the logs it can reach, lowest first, while the pack has room
 * for them, counting the logs it has cut and not yet picked up, a drop still falling among them until it
 * lands ({@link TreeDrops#hasRoomForOneMoreLog}); then what fell, once the last drop has landed; then a leaf
 * at a time while it still needs a sapling to replant; then, with no leaf left in reach, it waits at the
 * stump for the leaves higher up to decay, fetching what falls, until it holds a sapling or a minute has
 * gone; then the tree is done.
 *
 * <p>With its pack full it stops, whether or not a log still stands, as soon as the next thing to do needs room
 * it does not have: a log to cut, or a sapling to pick up for planting. It does not trim leaves or wait for a
 * sapling it cannot carry, and leaves the stump bare only then. With a sapling in hand it replants first, since
 * planting needs no room; a log lying that it cannot carry then ends the errand as pack full, unless the count
 * was met ({@link GatherWood}) (E-06, row 7; player heuristic K4).
 *
 * <p>The minute is counted only while it waits at the stump: not while it fetches a drop, and not while a
 * fight or a meal has paused the errand.
 */
final class Felling {
    /** What the errand does after this tick. */
    enum Next {
        /** Still at the trunk: hitting, waiting for drops, or just started on a block. */
        WORKING,
        /** Something lies on the ground or rests on a leaf to be fetched. */
        FETCH,
        /** The next thing to do needs room the pack does not have: a log to cut, or a sapling to pick up for planting. */
        PACK_FULL,
        /** Nothing more to do at this tree, or it was not allowed to cut it. */
        TREE_DONE
    }

    /** How long it waits at the stump for a sapling to fall: a minute. */
    static final int SAPLING_WAIT_TICKS = 1200;

    private final TreeHands hands;
    private final TreeDrops drops;
    private int waitedForSapling;

    Felling(TreeHands hands, TreeDrops drops) {
        this.hands = hands;
        this.drops = drops;
    }

    /** At a new tree it has not waited for a sapling yet. */
    void newTree() {
        waitedForSapling = 0;
    }

    /** Keeps hitting the block in hand, or chooses what to do next. */
    Next tick(Worker worker, Tree tree) {
        if (hands.isBusy()) {
            hands.hit(worker);
            return Next.WORKING;
        }
        worker.steering().stop();
        return hands.refused() ? Next.TREE_DONE : choose(worker, tree);
    }

    private Next choose(Worker worker, Tree tree) {
        Location eye = worker.body().getEyeLocation();
        Block log = tree.lowestLogInReach(eye, hands::leavesAlone);
        List<Item> lying = drops.lyingAround(worker, tree);
        if (log != null && drops.hasRoomForOneMoreLog(worker, tree, lying)) {
            hands.start(worker, log, true);
            return Next.WORKING;
        }
        if (drops.waitForFalling(worker, tree)) {
            return Next.WORKING;
        }
        if (drops.anyToFetch(worker, tree, lying)) {
            return Next.FETCH;
        }
        // With its pack full it stops and says so (E-06, row 7), whether or not a log still stands: when the next
        // thing to do needs room it does not have, a log to cut, or a sapling to pick up for planting.
        if (log != null) {
            return Next.PACK_FULL;
        }
        // Replanting needs no room, so with a sapling in hand the tree is done and it replants first; a log lying
        // that it cannot carry decides only how the errand ends after that (GatherWood#finishTree).
        // After the job's last refusal no sapling is trimmed for or waited for; one in the pack is still planted.
        if (!needsSapling(worker, tree) || drops.asksNoMore()) {
            return Next.TREE_DONE;
        }
        if (!Pickup.hasRoomFor(worker.pack(), tree.sapling(), 1)) {
            return Next.PACK_FULL;
        }
        Block leaf = tree.leafInReach(eye, hands::leavesAlone);
        if (leaf != null) {
            hands.start(worker, leaf, false);
            return Next.WORKING;
        }
        return waitForSapling(worker, tree) ? Next.WORKING : Next.TREE_DONE;
    }

    /** True while it stands at the stump for a sapling to fall, and has waited less than the time allowed. */
    private boolean waitForSapling(Worker worker, Tree tree) {
        if (waitedForSapling == 0) {
            worker.say().accept("waiting up to " + SAPLING_WAIT_TICKS / GameTime.TICKS_PER_SECOND + " seconds for "
                    + Toolbelt.name(new ItemStack(tree.sapling())) + " to fall");
        }
        return waitedForSapling++ < SAPLING_WAIT_TICKS;
    }

    private static boolean needsSapling(Worker worker, Tree tree) {
        return !tree.footStands() && !worker.pack().getInventory().contains(tree.sapling());
    }
}
