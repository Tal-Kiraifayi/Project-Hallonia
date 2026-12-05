package dev.hallonia.spike.paper;

import java.util.List;
import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.entity.Item;

/**
 * The work at the trunk, one tick at a time: the logs it can reach, lowest first, while the pack has room
 * for them; then what fell, once the last drop has landed; then a leaf at a time while it still needs a
 * sapling to replant; then the tree is done.
 */
final class Felling {
    /** What the errand does after this tick. */
    enum Next {
        /** Still at the trunk: hitting, waiting for drops, or just started on a block. */
        WORKING,
        /** Something lies on the ground or rests on a leaf to be fetched. */
        FETCH,
        /** A log is in reach but the pack has no room for it. */
        PACK_FULL,
        /** Nothing more to do at this tree, or it was not allowed to cut it. */
        TREE_DONE
    }

    private final TreeHands hands;
    private final TreeDrops drops;

    Felling(TreeHands hands, TreeDrops drops) {
        this.hands = hands;
        this.drops = drops;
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
        Block log = tree.lowestLogInReach(eye);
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
        if (log != null) {
            return Next.PACK_FULL;
        }
        Block leaf = needsSapling(worker, tree) ? tree.leafInReach(eye) : null;
        if (leaf == null) {
            return Next.TREE_DONE;
        }
        hands.start(worker, leaf, false);
        return Next.WORKING;
    }

    private static boolean needsSapling(Worker worker, Tree tree) {
        return !tree.footStands() && !worker.pack().getInventory().contains(tree.sapling());
    }
}
