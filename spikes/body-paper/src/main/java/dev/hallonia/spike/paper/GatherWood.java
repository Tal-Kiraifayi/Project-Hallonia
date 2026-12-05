package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.Plural;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.inventory.ItemStack;

/**
 * The errand "gather wood": fell trees near the owner until the pack holds the logs asked for.
 *
 * <p>One tree at a time, the nearest first. The companion walks to the trunk and breaks the logs it can
 * reach from the ground, lowest first, each in the time a player would need. It then picks up what fell,
 * and plants one sapling where the trunk stood. If it has no sapling of that tree it breaks leaves until
 * one drops. It keeps the other saplings, the sticks and whatever else it walked over: those are fuel.
 *
 * <p>It finishes the tree it started, so it can come back with a few logs more than it was asked for.
 * It stops when it has the logs, when the pack cannot take another log, when no tree it can cut is left in
 * range, or when its owner has walked away. Logs above its reach stay where they are.
 *
 * <p>Leaves in its way it breaks ({@link ThroughLeaves}). It fetches the logs before anything else that
 * fell, and leaves a drop it cannot get to ({@link TreeDrops}). When it stops it says how many of the logs it
 * cut it had to leave. The work at the trunk is {@link Felling}, the hand there {@link TreeHands}, and the
 * planting, with its platform notes, {@link Planting}. This class is the order of the work.
 *
 * <p>Known limits: it walks in a straight line (there is no route-finding yet) and gives up on a tree it
 * cannot walk to; it does not check that it can see a block before breaking it.
 */
final class GatherWood implements Errand {
    /** Why it stopped: a few words for the log, and the same in a sentence for the owner. */
    enum Stop {
        COUNT_REACHED("count reached", "it has the logs you asked for"),
        PACK_FULL("pack full", "its pack is full"),
        NO_TREE("no tree in range", "there is no tree it can cut within " + (int) WorkArea.SEARCH_RANGE + " blocks of you"),
        OWNER_FAR(GatherStop.OWNER_FAR);

        private final GatherStop.Reason reason;

        Stop(String forLog, String forOwner) {
            this(new GatherStop.Reason(forLog, forOwner));
        }

        Stop(GatherStop.Reason reason) {
            this.reason = reason;
        }

        String forLog() {
            return reason.forLog();
        }
    }

    private enum Step { SEEK, APPROACH, WORK, COLLECT }

    private static final double STAND_DISTANCE = 1.5;
    private static final GatherStop STOPPED = new GatherStop("gather", "gathering wood");

    private final int wanted;
    private final Pickup pickup = new Pickup();
    private final TreeHands hands = new TreeHands(this::madeHeadway);
    private final ThroughLeaves leaves = new ThroughLeaves(hands);
    private final TreeDrops drops = new TreeDrops(hands, leaves);
    private final Felling felling = new Felling(hands, drops);
    private final Set<Block> skippedFeet = new HashSet<>();
    private Step step = Step.SEEK;
    private Tree tree;
    private WalkToSpot walk;

    GatherWood(int wanted) {
        this.wanted = wanted;
    }

    @Override
    public String name() {
        return "gather wood";
    }

    @Override
    public boolean tick(Worker worker) {
        pickup.tick(worker);
        if (WorkArea.ownerIsFar(worker)) {
            return stop(worker, Stop.OWNER_FAR);
        }
        return switch (step) {
            case SEEK -> seek(worker);
            case APPROACH -> approach(worker);
            case WORK -> work(worker);
            case COLLECT -> collect(worker);
        };
    }

    /** Whatever interrupted it may have walked it away from the tree, so it walks back before it goes on. */
    @Override
    public void pause(Worker worker) {
        hands.pause(worker);
        if (step == Step.WORK) {
            walkBack();
        }
    }

    private boolean seek(Worker worker) {
        tree = Tree.nearest(worker.body().getLocation(), worker.owner().location(), WorkArea.SEARCH_RANGE, skippedFeet);
        if (tree == null) {
            return stop(worker, Stop.NO_TREE);
        }
        hands.newTree(tree);
        worker.say().accept("going to the " + tree.describe());
        walk = new WalkToSpot(tree.standPoint(), STAND_DISTANCE, leaves);
        go(Step.APPROACH);
        return true;
    }

    private boolean approach(Worker worker) {
        Approach.State state = walk.tick(worker);
        if (state == Approach.State.NO_WAY) {
            worker.say().accept("cannot get to the " + tree.describe());
            return leaveTree(worker);
        }
        if (state == Approach.State.THERE && !hands.isBusy()) {
            go(Step.WORK);
        }
        return true;
    }

    /** Back to the trunk, with a fresh allowance for the walk. */
    private void walkBack() {
        walk.restartClock();
        go(Step.APPROACH);
    }

    /** At the trunk: fell, wait for drops, trim for a sapling, or move on. */
    private boolean work(Worker worker) {
        return switch (felling.tick(worker, tree)) {
            case WORKING -> true;
            case FETCH -> {
                go(Step.COLLECT);
                yield true;
            }
            case PACK_FULL -> stop(worker, Stop.PACK_FULL);
            case TREE_DONE -> finishTree(worker);
        };
    }

    /** Fetches what fell, then walks back to the trunk. */
    private boolean collect(Worker worker) {
        if (!drops.fetch(worker, tree)) {
            walkBack();
        }
        return true;
    }

    private boolean finishTree(Worker worker) {
        if (!tree.footStands()) {
            replant(worker);
        }
        worker.say().accept(String.format(Locale.ROOT, "finished the %s: cut %s, left %d out of reach",
                tree.describe(), Plural.of(hands.cutFromTree(), "log"), tree.logsStanding()));
        return leaveTree(worker);
    }

    /** A tree left with its foot standing is not tried again in this errand. */
    private boolean leaveTree(Worker worker) {
        hands.pause(worker);
        if (tree.footStands()) {
            skippedFeet.add(tree.foot());
        }
        if (gathered() >= wanted) {
            return stop(worker, Stop.COUNT_REACHED);
        }
        go(Step.SEEK);
        return true;
    }

    /** One sapling of the tree's kind goes where its foot stood, if the pack has one and it can grow there. */
    private void replant(Worker worker) {
        Material sapling = tree.sapling();
        Block foot = tree.foot();
        String name = Toolbelt.name(new ItemStack(sapling));
        worker.say().accept(switch (Planting.plant(worker, foot, sapling, sapling.createBlockData())) {
            case NOTHING_TO_PLANT -> "no " + name + " to replant";
            case CANNOT_GROW_THERE -> "could not replant where the trunk stood";
            case PLANTED -> "replanted " + name + " at " + foot.getX() + " " + foot.getY() + " " + foot.getZ();
        });
    }

    private boolean stop(Worker worker, Stop why) {
        int logs = gathered();
        int left = Math.max(0, hands.cutInAll() - logs);
        return STOPPED.report(worker, hands::pause, why.reason,
                Plural.of(logs, "log") + " gathered" + (left > 0 ? ", " + left + " left lying" : ""),
                "It picked up " + Plural.of(logs, "log") + "." + (left > 0 ? " It cut " + left + " more that it had to leave lying." : ""));
    }

    private int gathered() {
        return pickup.taken(Tree::isTrunk);
    }

    /** A leaf broken out of the way: the time allowed for the walk or for the drop starts again. */
    private void madeHeadway() {
        walk.restartClock();
        drops.restartClock();
    }

    private void go(Step next) {
        step = next;
        drops.restart();
        leaves.restart();
    }
}
