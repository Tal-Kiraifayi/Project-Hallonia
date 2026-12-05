package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.Plural;
import dev.hallonia.spike.core.Reach;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Item;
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
 * <p>A short oak's lowest leaves hang at head height. When leaves the game grew stop it on its way to the
 * trunk or to a drop, it breaks the leaf in front of it, as a player does, and walks on. A drop that came to
 * rest on a leaf is brought down the same way: it breaks the leaf under it.
 *
 * <p>It goes for the logs before anything else that fell. A drop it has made no headway towards for 4
 * seconds is left, that one drop only, and when it stops it says how many of the logs it cut it had to leave.
 *
 * <p>Known limits: it walks in a straight line (there is no route-finding yet) and gives up on a tree it
 * cannot walk to; it does not check that it can see a block before breaking it.
 *
 * @platform.paper sapling-place: Block#canPlace(BlockData) for the game's own "can this grow here", then
 *     setBlockData and the block's place sound. Tested for the block; the sound and the arm swing are untested.
 * @platform.neoforge sapling-place: BlockState.canSurvive(level, pos), level.setBlockAndUpdate and the
 *     block's place sound. Not built.
 */
final class GatherWood implements Errand {
    /** Why it stopped: a few words for the log, and the same in a sentence for the owner. */
    enum Stop {
        COUNT_REACHED("count reached", "it has the logs you asked for"),
        PACK_FULL("pack full", "its pack is full"),
        NO_TREE("no tree in range", "there is no tree it can cut within " + (int) WorkArea.SEARCH_RANGE + " blocks of you"),
        OWNER_FAR("owner too far", "you are more than " + (int) WorkArea.LEASH + " blocks away");

        private final String forLog;
        private final String forOwner;

        Stop(String forLog, String forOwner) {
            this.forLog = forLog;
            this.forOwner = forOwner;
        }

        String forLog() {
            return forLog;
        }
    }

    private enum Step { SEEK, APPROACH, WORK, COLLECT }

    private static final double STAND_DISTANCE = 1.5;
    private static final double PICKUP_DISTANCE = 0.5;
    private static final double COLLECT_RADIUS = 4.0;
    private static final int COLLECT_BUDGET = 80;
    private static final double FALL_HEIGHT = 12.0;
    private static final int FALL_BUDGET = 40;
    private static final double NO_PROGRESS = 0.01;
    private static final int STUCK_TICKS = 8;
    private static final double ONE_STEP = 0.9;
    private static final double RESTING_ON = 0.1;

    private final int wanted;
    private final BlockBreaker breaker = new BlockBreaker();
    private final Pickup pickup = new Pickup();
    private final Set<Block> skippedFeet = new HashSet<>();
    private final Set<UUID> ignoredItems = new HashSet<>();
    private Step step = Step.SEEK;
    private int stepTicks;
    private Tree tree;
    private WalkToSpot walk;
    private int cutFromTree;
    private int cutInAll;
    private UUID collecting;
    private boolean breakingLog;
    private int waitedForDrops;
    private Location lastSpot;
    private int stuckTicks;
    private boolean refused;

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
        stepTicks++;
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
        breaker.pause(worker);
        if (step == Step.WORK) {
            walkBack();
        }
    }

    private boolean seek(Worker worker) {
        tree = Tree.nearest(worker.body().getLocation(), worker.owner().location(), WorkArea.SEARCH_RANGE, skippedFeet);
        if (tree == null) {
            return stop(worker, Stop.NO_TREE);
        }
        cutFromTree = 0;
        refused = false;
        worker.say().accept("going to the " + tree.describe());
        walk = new WalkToSpot(tree.standPoint(), STAND_DISTANCE, this::walkTo);
        go(Step.APPROACH);
        return true;
    }

    private boolean approach(Worker worker) {
        Approach.State state = walk.tick(worker);
        if (state == Approach.State.NO_WAY) {
            worker.say().accept("cannot get to the " + tree.describe());
            return leaveTree(worker);
        }
        if (state == Approach.State.THERE && !breaker.isBusy()) {
            go(Step.WORK);
        }
        return true;
    }

    /** Back to the trunk, with a fresh allowance for the walk. */
    private void walkBack() {
        walk.restartClock();
        go(Step.APPROACH);
    }

    /**
     * Walks towards a spot. When it has made no headway for a few ticks and a grown leaf is in front of it,
     * it breaks that leaf and walks on. Returns false if the spot is too far to walk to.
     */
    private boolean walkTo(Worker worker, Location target, double stopDistance) {
        if (breaker.isBusy()) {
            hit(worker);
            return true;
        }
        boolean canWalkThere = worker.steering().closeIn(target, stopDistance);
        if (worker.steering().isWalking() && isStuck(worker)) {
            Block leaf = leafInTheWay(worker.body().getLocation(), target);
            if (leaf != null) {
                startOn(worker, leaf, false);
            }
        }
        return canWalkThere;
    }

    private boolean isStuck(Worker worker) {
        Location here = worker.body().getLocation();
        boolean still = lastSpot != null && FollowSteering.horizontalDistance(here, lastSpot) < NO_PROGRESS;
        stuckTicks = still ? stuckTicks + 1 : 0;
        lastSpot = here;
        return stuckTicks >= STUCK_TICKS;
    }

    /** A grown leaf one step ahead, at foot or head height: straight on first, then to either side of that. */
    private static Block leafInTheWay(Location here, Location target) {
        double yaw = Math.toRadians(FollowSteering.yawTowards(here, target));
        double stepX = -Math.sin(yaw) * ONE_STEP;
        double stepZ = Math.cos(yaw) * ONE_STEP;
        for (double[] step : new double[][] {{stepX, stepZ}, {stepX, 0.0}, {0.0, stepZ}}) {
            Block ahead = here.clone().add(step[0], 0.0, step[1]).getBlock();
            for (Block inTheWay : List.of(ahead.getRelative(0, 1, 0), ahead)) {
                if (Tree.isGrownLeaf(inTheWay)) {
                    return inTheWay;
                }
            }
        }
        return null;
    }

    /** At the trunk: keep hitting the block in hand, or choose what to do next. */
    private boolean work(Worker worker) {
        if (breaker.isBusy()) {
            hit(worker);
            return true;
        }
        worker.steering().stop();
        return refused ? finishTree(worker) : chooseWork(worker);
    }

    /**
     * Logs first, then what lies on the ground or rests on a leaf once the last drop has landed, then a leaf
     * if a sapling is still needed, then the tree is done.
     */
    private boolean chooseWork(Worker worker) {
        Location eye = worker.body().getEyeLocation();
        Block log = tree.lowestLogInReach(eye);
        List<Item> lying = lyingAround(worker);
        if (log != null && hasRoomForOneMoreLog(worker, lying)) {
            return startOn(worker, log, true);
        }
        if (dropsAreFalling(worker) && waitedForDrops++ < FALL_BUDGET) {
            return true;
        }
        if (!lying.isEmpty() || perchInReach(worker) != null) {
            go(Step.COLLECT);
            return true;
        }
        if (log != null) {
            return stop(worker, Stop.PACK_FULL);
        }
        Block leaf = needsSapling(worker) ? tree.leafInReach(eye) : null;
        return leaf != null ? startOn(worker, leaf, false) : finishTree(worker);
    }

    private boolean startOn(Worker worker, Block block, boolean isLog) {
        breakingLog = isLog;
        note(worker, breaker.start(worker, block));
        return true;
    }

    /** One more tick on the block in hand, standing still. */
    private void hit(Worker worker) {
        worker.steering().stop();
        note(worker, breaker.tick(worker));
    }

    private void note(Worker worker, BlockBreaker.Result result) {
        if (result == BlockBreaker.Result.BROKE && breakingLog) {
            cutFromTree++;
            cutInAll++;
        } else if (result == BlockBreaker.Result.BROKE) {
            // A leaf out of the way is headway: the time allowed for the walk or the drop starts again.
            stepTicks = 0;
            walk.restartClock();
        } else if (result == BlockBreaker.Result.REFUSED) {
            refused = true;
            worker.say().accept("not allowed to cut the " + tree.describe());
        }
    }

    /**
     * Fetches what lies near the trunk: logs first, then the nearest. It walks over a drop to pick it up, and
     * breaks the leaf under a drop that rests on one. It keeps at one drop until it has it or gives it up.
     */
    private boolean collect(Worker worker) {
        if (breaker.isBusy()) {
            hit(worker);
            return true;
        }
        List<Item> lying = lyingAround(worker);
        Item drop = lying.stream()
                .filter(item -> item.getUniqueId().equals(collecting))
                .findFirst()
                .orElse(lying.isEmpty() ? null : lying.getFirst());
        if (drop == null) {
            return bringDownOrGoBack(worker);
        }
        if (!drop.getUniqueId().equals(collecting)) {
            collecting = drop.getUniqueId();
            stepTicks = 0;
        }
        Block perch = perchOf(drop);
        if (stepTicks > COLLECT_BUDGET || (perch != null && !canBreak(worker, perch))) {
            giveUpOn(worker, drop);
        } else if (perch != null) {
            startOn(worker, perch, false);
        } else {
            walkTo(worker, drop.getLocation(), PICKUP_DISTANCE);
        }
        return true;
    }

    /** With nothing left at walking height: a drop resting on a leaf higher up comes down, or it is back to the trunk. */
    private boolean bringDownOrGoBack(Worker worker) {
        Block perch = perchInReach(worker);
        if (perch != null) {
            startOn(worker, perch, false);
        } else if (!dropsAreFalling(worker) || waitedForDrops++ >= FALL_BUDGET) {
            walkBack();
        }
        return true;
    }

    private void giveUpOn(Worker worker, Item drop) {
        ignoredItems.add(drop.getUniqueId());
        collecting = null;
        ItemStack left = drop.getItemStack();
        worker.say().accept("left " + left.getAmount() + " " + Toolbelt.name(left) + " it could not get to");
    }

    /** What lies near the trunk at about the height of its foot: the logs first, then the nearest. */
    private List<Item> lyingAround(Worker worker) {
        return Pickup.lyingNear(worker, tree.standPoint(), COLLECT_RADIUS, ignoredItems).stream()
                .sorted(Comparator.comparing(item -> !Tree.isTrunk(item.getItemStack().getType())))
                .toList();
    }

    /** The grown leaf block a drop has come to rest on, or null if it rests on anything else. */
    private static Block perchOf(Item drop) {
        Block under = drop.getLocation().subtract(0.0, RESTING_ON, 0.0).getBlock();
        return drop.isOnGround() && Tree.isGrownLeaf(under) ? under : null;
    }

    /** The leaf under the nearest drop that rests on a leaf it can break from here, at any height. Null if none. */
    private Block perchInReach(Worker worker) {
        Location here = worker.body().getLocation();
        return worker.body().getWorld().getNearbyEntitiesByType(Item.class, tree.standPoint(), COLLECT_RADIUS, FALL_HEIGHT,
                        item -> Pickup.isFree(item, worker.owner()) && !ignoredItems.contains(item.getUniqueId())
                                && perchOf(item) != null && canBreak(worker, perchOf(item)))
                .stream()
                .min(Comparator.comparingDouble(item -> item.getLocation().distanceSquared(here)))
                .map(GatherWood::perchOf)
                .orElse(null);
    }

    private boolean canBreak(Worker worker, Block block) {
        Location eye = worker.body().getEyeLocation();
        return !refused && Reach.covers(eye.getX(), eye.getY(), eye.getZ(), block.getX(), block.getY(), block.getZ());
    }

    /** True while something that dropped near the trunk is still on its way down. */
    private boolean dropsAreFalling(Worker worker) {
        double floor = tree.standPoint().getY() - Pickup.LYING_BELOW;
        return !worker.body().getWorld().getNearbyEntitiesByType(Item.class, tree.standPoint(), COLLECT_RADIUS, FALL_HEIGHT,
                item -> Pickup.isFree(item, worker.owner()) && !item.isOnGround() && item.getLocation().getY() >= floor).isEmpty();
    }

    /** Room for the next log on top of the logs already lying at the tree, which it has yet to pick up. */
    private boolean hasRoomForOneMoreLog(Worker worker, List<Item> lying) {
        int logsLying = lying.stream()
                .map(Item::getItemStack)
                .filter(item -> item.getType() == tree.trunk())
                .mapToInt(ItemStack::getAmount)
                .sum();
        return Pickup.hasRoomFor(worker.pack(), tree.trunk(), logsLying + 1);
    }

    private boolean needsSapling(Worker worker) {
        return !tree.footStands() && !worker.pack().getInventory().contains(tree.sapling());
    }

    private boolean finishTree(Worker worker) {
        if (!tree.footStands()) {
            replant(worker);
        }
        worker.say().accept(String.format(Locale.ROOT, "finished the %s: cut %s, left %d out of reach",
                tree.describe(), Plural.of(cutFromTree, "log"), tree.logsStanding()));
        return leaveTree(worker);
    }

    /** A tree left with its foot standing is not tried again in this errand. */
    private boolean leaveTree(Worker worker) {
        breaker.pause(worker);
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
        BlockData young = sapling.createBlockData();
        String name = Toolbelt.name(new ItemStack(sapling));
        if (!worker.pack().getInventory().contains(sapling)) {
            worker.say().accept("no " + name + " to replant");
            return;
        }
        if (!foot.getType().isAir() || !foot.canPlace(young) || !BlockChanges.allowed(worker.body(), foot, young)) {
            worker.say().accept("could not replant where the trunk stood");
            return;
        }
        worker.pack().getInventory().removeItem(new ItemStack(sapling));
        foot.setBlockData(young);
        worker.body().swingMainHand();
        foot.getWorld().playSound(foot.getLocation(), young.getSoundGroup().getPlaceSound(), 1.0F, 1.0F);
        worker.say().accept("replanted " + name + " at " + foot.getX() + " " + foot.getY() + " " + foot.getZ());
    }

    private boolean stop(Worker worker, Stop why) {
        breaker.pause(worker);
        worker.steering().stop();
        int logs = gathered();
        int left = Math.max(0, cutInAll - logs);
        worker.say().accept("gather stopped: " + why.forLog + "; " + Plural.of(logs, "log") + " gathered"
                + (left > 0 ? ", " + left + " left lying" : ""));
        worker.owner().tell(DemoCompanion.NAME + " has stopped gathering wood: " + why.forOwner
                + ". It picked up " + Plural.of(logs, "log") + "."
                + (left > 0 ? " It cut " + left + " more that it had to leave lying." : ""));
        return false;
    }

    private int gathered() {
        return pickup.taken(Tree::isTrunk);
    }

    private void go(Step next) {
        step = next;
        stepTicks = 0;
        waitedForDrops = 0;
        stuckTicks = 0;
    }
}
