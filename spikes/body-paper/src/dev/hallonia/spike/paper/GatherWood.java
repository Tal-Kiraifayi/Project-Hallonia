package dev.hallonia.spike.paper;

import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Item;
import org.bukkit.entity.Mannequin;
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
 * trunk or to a drop, it breaks the leaf in front of it, as a player does, and walks on.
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
    /** Trees are looked for this close to the owner. */
    static final double SEARCH_RANGE = 12.0;
    /** It stops when its owner is further away than this. The same distance ends a fight. */
    static final double LEASH = 16.0;

    /** Why it stopped: a few words for the log, and the same in a sentence for the owner. */
    enum Stop {
        COUNT_REACHED("count reached", "it has the logs you asked for"),
        PACK_FULL("pack full", "its pack is full"),
        NO_TREE("no tree in range", "there is no tree it can cut within " + (int) SEARCH_RANGE + " blocks of you"),
        OWNER_FAR("owner too far", "you are more than " + (int) LEASH + " blocks away");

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
    private static final double COLLECT_BELOW = 1.0;
    private static final double COLLECT_ABOVE = 2.0;
    private static final int APPROACH_BUDGET = 200;
    private static final int COLLECT_BUDGET = 80;
    private static final double FALL_HEIGHT = 12.0;
    private static final int FALL_BUDGET = 40;
    private static final double NO_PROGRESS = 0.01;
    private static final int STUCK_TICKS = 8;
    private static final double ONE_STEP = 0.9;

    private final int wanted;
    private final BlockBreaker breaker = new BlockBreaker();
    private final Pickup pickup = new Pickup();
    private final Set<Block> skippedFeet = new HashSet<>();
    private final Set<UUID> ignoredItems = new HashSet<>();
    private Step step = Step.SEEK;
    private int stepTicks;
    private Tree tree;
    private int cutFromTree;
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
        if (ownerIsFar(worker)) {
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
            go(Step.APPROACH);
        }
    }

    private boolean seek(Worker worker) {
        tree = Tree.nearest(worker.body().getLocation(), worker.owner().location(), SEARCH_RANGE, skippedFeet);
        if (tree == null) {
            return stop(worker, Stop.NO_TREE);
        }
        cutFromTree = 0;
        refused = false;
        worker.say().accept("going to the " + tree.describe());
        go(Step.APPROACH);
        return true;
    }

    private boolean approach(Worker worker) {
        boolean canWalkThere = walkTo(worker, tree.standPoint(), STAND_DISTANCE);
        if (!canWalkThere || stepTicks > APPROACH_BUDGET) {
            worker.say().accept("cannot get to the " + tree.describe());
            return leaveTree(worker);
        }
        if (!worker.steering().isWalking() && !breaker.isBusy()) {
            go(Step.WORK);
        }
        return true;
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
     * Logs first, then what lies on the ground once the last drop has landed, then a leaf if a sapling is
     * still needed, then the tree is done.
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
        if (!lying.isEmpty()) {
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
        } else if (result == BlockBreaker.Result.REFUSED) {
            refused = true;
            worker.say().accept("not allowed to cut the " + tree.describe());
        }
    }

    /** Walks to what lies near the trunk, nearest first. Passing over an item picks it up. */
    private boolean collect(Worker worker) {
        if (breaker.isBusy()) {
            hit(worker);
            return true;
        }
        List<Item> lying = lyingAround(worker);
        if (!lying.isEmpty() && stepTicks > COLLECT_BUDGET) {
            lying.forEach(item -> ignoredItems.add(item.getUniqueId()));
            worker.say().accept("left " + lying.size() + " item(s) it could not get to");
            lying = List.of();
        }
        if (lying.isEmpty()) {
            go(Step.APPROACH);
            return true;
        }
        walkTo(worker, lying.getFirst().getLocation(), PICKUP_DISTANCE);
        return true;
    }

    /** Items near the trunk, at about the height it stands at, that it could take; nearest first. */
    private List<Item> lyingAround(Worker worker) {
        Mannequin body = worker.body();
        Location here = body.getLocation();
        return body.getWorld().getNearbyEntitiesByType(Item.class, tree.standPoint(), COLLECT_RADIUS, item ->
                        Pickup.isFree(item)
                                && !ignoredItems.contains(item.getUniqueId())
                                && item.getLocation().getY() >= here.getY() - COLLECT_BELOW
                                && item.getLocation().getY() <= here.getY() + COLLECT_ABOVE
                                && Pickup.hasRoomFor(worker.pack(), item.getItemStack().getType(), 1))
                .stream()
                .sorted(Comparator.comparingDouble(item -> item.getLocation().distanceSquared(here)))
                .toList();
    }

    /** True while something that dropped near the trunk is still on its way down. */
    private boolean dropsAreFalling(Worker worker) {
        double floor = worker.body().getLocation().getY() - COLLECT_BELOW;
        return !worker.body().getWorld().getNearbyEntitiesByType(Item.class, tree.standPoint(), COLLECT_RADIUS, FALL_HEIGHT,
                item -> Pickup.isFree(item) && !item.isOnGround() && item.getLocation().getY() >= floor).isEmpty();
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
        worker.say().accept(Checks.fmt("finished the %s: cut %d logs, left %d out of reach",
                tree.describe(), cutFromTree, tree.logsStanding()));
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
        worker.say().accept("gather stopped: " + why.forLog + "; " + logs + " logs gathered");
        worker.owner().tell(DemoCompanion.NAME + " has stopped gathering wood: " + why.forOwner
                + ". It picked up " + logs + " logs.");
        return false;
    }

    private int gathered() {
        return pickup.taken(Tree::isTrunk);
    }

    private static boolean ownerIsFar(Worker worker) {
        Location owner = worker.owner().location();
        Location here = worker.body().getLocation();
        return owner.getWorld() != here.getWorld() || FollowSteering.horizontalDistance(owner, here) > LEASH;
    }

    private void go(Step next) {
        step = next;
        stepTicks = 0;
        waitedForDrops = 0;
        stuckTicks = 0;
    }
}
