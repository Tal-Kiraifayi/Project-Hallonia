package dev.hallonia.spike.paper.errand;

import dev.hallonia.spike.core.AskedOnce;
import dev.hallonia.spike.core.Cell;
import dev.hallonia.spike.core.LowerDrop;
import dev.hallonia.spike.core.StraightWay;
import dev.hallonia.spike.core.Terrain;
import dev.hallonia.spike.paper.work.Toolbelt;
import dev.hallonia.spike.paper.work.Worker;
import dev.hallonia.spike.paper.world.BlockTerrain;
import dev.hallonia.spike.paper.world.FollowSteering;
import dev.hallonia.spike.paper.world.LoadedColumn;
import dev.hallonia.spike.paper.world.Tree;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.stream.Collectors;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Item;
import org.bukkit.entity.Mannequin;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.BoundingBox;

/**
 * Fetching what fell at a tree: the logs before anything else, then the nearest. The companion walks over a
 * drop to pick it up: straight at it, or, when something solid closes the straight way to it, round
 * ({@link StraightWay}, {@link FollowSteering#walkRoundTo}). A drop that came to rest on a leaf is brought down the
 * way a leaf in its path is: it breaks the leaf under it. It keeps at one drop until it has it or gives it up: a drop
 * it has not got after 4 seconds on it is left, that one drop only. It waits for what is still falling, up to 2
 * seconds at a time; a drop still in the air above walking height after that is left as one it could not get to.
 */
public final class TreeDrops {
    private static final double PICKUP_DISTANCE = 0.5;
    /**
     * How far across the pickup certainly reaches. It takes an item whose box meets the body's box widened by 1.0 each
     * way across ({@link Pickup}, from {@code Player.aiStep}, the game's 26.1.2 source), so a drop is taken from any
     * side while its middle is less than 0.3 (half the body's width of 0.6, {@code Avatar}) + 1.0 (the reach) + 0.125
     * (half the item's width of 0.25, {@code EntityType.ITEM}) = 1.425 from the body's middle.
     */
    public static final double PICKUP_CERTAIN_REACH = 0.3 + 1.0 + 0.125;
    /**
     * Where a walk round to a drop stops: the pickup's certain reach less Hallonia's own margin of 0.2, for the body
     * still moving on the tick it stops and a drop still settling: 1.425 - 0.2 = 1.225. The margin is as much as the
     * way round allows, in tenths: it looks for a cell whose middle is within this less 0.5 of the drop
     * ({@link dev.hallonia.spike.core.WayRound}), 0.725, which must not be less than the 0.707 from any point of a
     * column to its middle, so that a drop lying where a body can stand always has a cell to walk to; 1.425 - 0.5 -
     * 0.707 = 0.218 at most. A distance across only: a drop lying lower than the pickup reaches down (0.5 below the
     * body's feet) is not taken from here, so for such a drop the walk round goes to the middle of the drop's column
     * ({@link LowerDrop}) instead (known issue HAL-DEF-12, case 1).
     */
    static final double ROUND_STOP_DISTANCE = PICKUP_CERTAIN_REACH - 0.2;
    /**
     * Hallonia's own margin under the pickup's certain reach at which a standing body starts a walk round: half the
     * stop's, as a standing body is not carried on, and only a drop still settling can move.
     */
    static final double ROUND_START_MARGIN = 0.1;
    /**
     * Where a standing body starts a walk round to a drop: the pickup's certain reach less its margin, 1.425 - 0.1 =
     * 1.325, beyond the stop's 1.225, so it never starts and stops on the same distance. A drop nearer than this is in
     * its reach; one further off it walks to. {@code closeIn}'s slack of half a block past the stop was the wrong thing
     * to reuse: from this stop it starts a walk only beyond 1.725, and a drop between 1.425 and 1.725 was neither
     * walked to nor taken (known issue HAL-DEF-10).
     */
    static final double ROUND_START_DISTANCE = PICKUP_CERTAIN_REACH - ROUND_START_MARGIN;
    /** How far from the trunk it looks. The crop errand looks 2.5 blocks from its plot. */
    private static final double COLLECT_RADIUS = 4.0;
    /** For each drop on its own, not for all that fell together as in {@link HarvestCrops}. */
    private static final int COLLECT_BUDGET = 80;
    private static final double FALL_HEIGHT = 12.0;
    /** How many ticks in a row it waits for what is still falling: 2 seconds. Hallonia's own number. */
    static final int FALL_BUDGET = 40;
    private static final double RESTING_ON = 0.1;
    /** How near the body's box a block must be to count as pressed against, for the log's line only. */
    private static final double TOUCH = 0.05;

    private final NearbyDrops drops;
    private final TreeHands hands;
    private final ThroughLeaves walk;
    private UUID collecting;
    /** True from the tick the straight way to the drop it is collecting is seen closed by something solid. */
    private boolean goingRound;
    /** How many drops it has walked round to in this errand, for the checks. */
    private int walksRound;
    private int dropTicks;
    private int waitedForDrops;
    /**
     * The logs that lay at the trees it left, by their item, so that one between two trees counts once. Known limit:
     * two drops that lie close merge, and the game keeps one of the two entities and removes the other; the removed
     * one's entry stays here, and a pickup of the merged stack clears the kept one's only, so the logs left can read
     * too high (known issue HAL-DEF-32).
     */
    private final Map<UUID, Integer> logsLeft = new HashMap<>();

    TreeDrops(TreeHands hands, ThroughLeaves walk) {
        this(hands, walk, new AskedOnce());
    }

    /** {@code asked} is the job's memory of what its owner may take: a drop it refused is not walked to. */
    TreeDrops(TreeHands hands, ThroughLeaves walk, AskedOnce asked) {
        this(hands, walk, asked, () -> false);
    }

    /** {@code asksNoMore}: after the job's last refusal no drop is one to walk to, or to wait for ({@link Pickup}). */
    TreeDrops(TreeHands hands, ThroughLeaves walk, AskedOnce asked, BooleanSupplier asksNoMore) {
        this.hands = hands;
        this.walk = walk;
        this.drops = new NearbyDrops(COLLECT_RADIUS, asked, asksNoMore);
    }

    /** True once no item is asked about any more: none lies there to walk to, and no sapling is worth waiting for. */
    boolean asksNoMore() {
        return drops.asksNoMore();
    }

    /**
     * True if any item of the tree's sapling is near the tree, from below its foot up to the height the falling drops
     * are looked at, whoever may take it: one refused, given up on, reserved, thrown or still falling included.
     */
    boolean saplingLiesNear(Worker worker, Tree tree) {
        double floor = tree.standPoint().getY() - Pickup.LYING_BELOW;
        return !worker.body().getWorld().getNearbyEntitiesByType(Item.class, tree.standPoint(), drops.radius(),
                FALL_HEIGHT, item -> !item.isDead() && item.getItemStack().getType() == tree.sapling()
                        && item.getLocation().getY() >= floor).isEmpty();
    }

    /**
     * Paused or set aside, perhaps in the middle of a walk round: the way round to the drop, or its "no way", is
     * forgotten, so that whatever the body does next, following among it, starts afresh and does not walk the drop's
     * route or take its "no way" for its own. Taken up again, the drop's straight way is asked anew.
     */
    void pause(Worker worker) {
        goingRound = false;
        worker.steering().forgetTheWayRound();
    }

    /** How many drops it has walked round to in this errand, for the checks. */
    int walksRound() {
        return walksRound;
    }

    /** On a change of step: the time on a drop and the wait for falling drops start again. */
    void restart() {
        dropTicks = 0;
        waitedForDrops = 0;
    }

    /** After headway, such as a leaf broken out of the way, the time on the drop starts again. */
    void restartClock() {
        dropTicks = 0;
    }

    /** What lies near the trunk at about the height of its foot: the logs first, then the nearest. */
    List<Item> lyingAround(Worker worker, Tree tree) {
        return drops.lyingNear(worker, tree.standPoint()).stream()
                .sorted(Comparator.comparing(item -> !Tree.isTrunk(item.getItemStack().getType())))
                .toList();
    }

    /** Notes the logs that lie or fall at this tree as it is left, those given up on among them. */
    void noteLogsLeft(Worker worker, Tree tree) {
        worker.body().getWorld().getNearbyEntitiesByType(Item.class, tree.standPoint(), drops.radius(), FALL_HEIGHT,
                        item -> Pickup.isFree(item, worker.owner()) && Tree.isTrunk(item.getItemStack().getType()))
                .forEach(log -> noteLogsLeft(log.getUniqueId(), log.getItemStack().getAmount()));
    }

    void noteLogsLeft(UUID item, int amount) {
        logsLeft.put(item, amount);
    }

    /** What is picked up after all, on the way to another tree, is no longer left. */
    void pickedUp(UUID item, int amount) {
        logsLeft.computeIfPresent(item, (same, left) -> left > amount ? left - amount : null);
    }

    /** How many logs lay at the trees noted, and were not picked up since. */
    int logsLeft() {
        return logsLeft.values().stream().mapToInt(Integer::intValue).sum();
    }

    /**
     * Room for the next log on top of the logs at the tree that it has yet to pick up: those lying there, and those
     * still falling, which count until they land. Where the falling ones would leave no room, it waits for them to
     * land ({@link #waitForFalling}) and asks again: one that lands out of its reach and is given up no longer counts.
     * So no log is started on room a falling drop may take, and no drop it will never carry stops it.
     *
     * <p>A log that has come to rest on a leaf above walking height is neither lying nor falling, so it is not
     * counted here until it is fetched, as before falling drops were counted.
     */
    boolean hasRoomForOneMoreLog(Worker worker, Tree tree, List<Item> lying) {
        Set<UUID> counted = lying.stream().map(Item::getUniqueId).collect(Collectors.toSet());
        List<Item> stillFalling = falling(worker, tree).stream()
                .filter(item -> !counted.contains(item.getUniqueId()))
                .toList();
        return Pickup.hasRoomFor(worker.pack(), tree.trunk(), logsAmong(tree, lying) + logsAmong(tree, stillFalling) + 1);
    }

    private static int logsAmong(Tree tree, Collection<Item> items) {
        return items.stream()
                .map(Item::getItemStack)
                .filter(item -> item.getType() == tree.trunk())
                .mapToInt(ItemStack::getAmount)
                .sum();
    }

    /**
     * True while something that dropped is still on its way down and it has waited less than {@link #FALL_BUDGET}
     * ticks for it. When the wait runs out, a drop still in the air above walking height is one it cannot get to: it
     * gives it up, says so, and returns true once more, so that the next choice, the room for a log among them, is
     * made without it. A drop still falling at walking height is left to the fetching. The wait starts again once
     * nothing is falling.
     */
    boolean waitForFalling(Worker worker, Tree tree) {
        Collection<Item> falling = falling(worker, tree);
        if (falling.isEmpty()) {
            waitedForDrops = 0;
            return false;
        }
        if (waitedForDrops++ < FALL_BUDGET) {
            return true;
        }
        Set<UUID> walkable = drops.walkableNear(worker, tree.standPoint()).stream()
                .map(Item::getUniqueId)
                .collect(Collectors.toSet());
        List<Item> outOfReach = falling.stream().filter(item -> !walkable.contains(item.getUniqueId())).toList();
        if (outOfReach.isEmpty()) {
            return false;
        }
        outOfReach.forEach(drop -> giveUpOn(worker, drop, "still falling after a wait of " + FALL_BUDGET + " ticks"));
        waitedForDrops = 0;
        return true;
    }

    /** True if something lies at walking height, or rests on a leaf it can break from here. */
    boolean anyToFetch(Worker worker, Tree tree, List<Item> lying) {
        return !lying.isEmpty() || perchInReach(worker, tree) != null;
    }

    /**
     * True if a log lies at walking height at the tree, one it has not given up on, and the pack has no room for it:
     * fetching it is the next thing to do, and it cannot be done.
     *
     * <p>A log of any wood counts, not only this tree's: the errand fetches whatever lies in reach when it has room
     * ({@link #lyingAround}), so it would fetch that log too. A stray log of another wood that it has no room for
     * therefore ends the tree as pack full, on purpose.
     */
    boolean logLyingWithoutRoom(Worker worker, Tree tree) {
        return drops.walkableNear(worker, tree.standPoint()).stream()
                .map(item -> item.getItemStack().getType())
                .anyMatch(kind -> Tree.isTrunk(kind) && !Pickup.hasRoomFor(worker.pack(), kind, 1));
    }

    /** One tick of fetching. Returns false once nothing is left to fetch or wait for. */
    boolean fetch(Worker worker, Tree tree) {
        dropTicks++;
        if (hands.isBusy()) {
            hands.hit(worker);
            return true;
        }
        List<Item> lying = lyingAround(worker, tree);
        Item drop = lying.stream()
                .filter(item -> item.getUniqueId().equals(collecting))
                .findFirst()
                .orElse(lying.isEmpty() ? null : lying.getFirst());
        if (drop == null) {
            return bringDownOrWait(worker, tree);
        }
        if (!drop.getUniqueId().equals(collecting)) {
            collecting = drop.getUniqueId();
            dropTicks = 0;
            goingRound = false;
        }
        Block perch = perchOf(drop);
        if (dropTicks > COLLECT_BUDGET) {
            giveUpOn(worker, drop, "more than " + COLLECT_BUDGET + " ticks spent on it, walking round: "
                    + goingRound);
        } else if (perch != null && !hands.canBreak(worker, perch)) {
            giveUpOn(worker, drop, hands.refused()
                    ? "it rests on a leaf, and a block of this tree was refused" : "it rests on a leaf out of reach");
        } else if (perch != null) {
            hands.start(worker, perch, false);
        } else {
            walkTo(worker, drop);
            // Not moved into core: the whole decision is this one flag of the steering, which the core's WayRoundTest
            // holds; no rule of its own is left to test here.
            if (goingRound && worker.steering().isWaitingForATurn() || isOwnerDead(worker, drop)) {
                dropTicks--;
            }
        }
        return true;
    }

    /** Nobody may be asked about the drop then, so it stands there and the time on it does not run. */
    private static boolean isOwnerDead(Worker worker, Item drop) {
        return worker.owner().protectedPlaces().mustWaitToAskAbout(drop.getLocation().getBlock());
    }

    /**
     * Straight at the drop, as before, while its straight way is open or closed only by grown leaves, which are broken
     * on the way ({@link ThroughLeaves}). From the tick that something solid is seen to close it, round, until the drop
     * is picked up or given up, even if the straight line opens again on the way: the way round starts afresh then, not
     * from an earlier walk. Asked for every kind of drop it fetches, not only logs.
     */
    private void walkTo(Worker worker, Item drop) {
        if (!goingRound && isClosedBySomethingSolid(worker, drop.getLocation())) {
            goingRound = true;
            walksRound++;
            worker.steering().forgetTheWayRound();
        }
        if (goingRound && isLowerThanThePickupReaches(worker, drop.getLocation())) {
            Location middle = drop.getLocation();
            middle.setX(LowerDrop.middleOfColumn(middle.getX()));
            middle.setZ(LowerDrop.middleOfColumn(middle.getZ()));
            worker.steering().walkRoundTo(middle, LowerDrop.STOP_DISTANCE, LowerDrop.START_DISTANCE);
        } else if (goingRound) {
            worker.steering().walkRoundTo(drop.getLocation(), ROUND_STOP_DISTANCE, ROUND_START_DISTANCE);
        } else {
            walk.towards(worker, drop.getLocation(), PICKUP_DISTANCE);
        }
    }

    /**
     * True if the drop lies more than the pickup's reach down ({@link Pickup#REACH_UP_AND_DOWN}, 0.5) below the body's
     * feet: a stop at a distance across only would leave the body standing beside it on higher ground (known issue
     * HAL-DEF-12, case 1). Level drops, and drops lying higher, keep the stop across. Going to the column's middle, not
     * stopping 0.5 from the drop, keeps the way round's search radius (0.725 for the stop across; 0.5 would miss a
     * drop more
     * than 0.5 from its column's middle) and takes the body off a ledge that its side rests on.
     */
    private static boolean isLowerThanThePickupReaches(Worker worker, Location drop) {
        return LowerDrop.isLowerThan(drop.getY(), worker.body().getLocation().getY(), Pickup.REACH_UP_AND_DOWN);
    }

    /**
     * The straight way from where the body stands to the drop, judged by {@link StraightWay}; not judged, so open, while
     * the body is where it cannot stand, half way up a jump.
     */
    private static boolean isClosedBySomethingSolid(Worker worker, Location drop) {
        Location at = worker.body().getLocation();
        BlockTerrain terrain = new BlockTerrain(at.getWorld());
        Cell start = new Cell(at.getBlockX(), at.getBlockY(), at.getBlockZ());
        return terrain.standingHeight(start).isPresent() && StraightWay.isClosedBySomethingSolid(terrain, start,
                at.getX(), at.getZ(), drop.getX(), drop.getZ(), cell -> isSolidButForLeaves(terrain, at.getWorld(), cell));
    }

    /**
     * The game side's answer to {@link StraightWay}: true if something the body collides with is in this cell or the one
     * above it, a grown leaf aside. A grown leaf counts as open, as it is broken on the straight way ({@link ThroughLeaves}).
     * A column whose chunk is not loaded is closed, and nothing in it is read. Public for its check,
     * gather_straight_way_reads_no_unloaded_chunk_and_loads_none.
     *
     * @platform.paper way-terrain-chunk: the world's own loaded test (World#isChunkLoaded, which loads nothing) once
     *     for the column, before either height's block is read, so the straight way loads no chunk. Tested headless
     *     (gather_straight_way_reads_no_unloaded_chunk_and_loads_none).
     */
    public static boolean isSolidButForLeaves(Terrain terrain, World world, Cell cell) {
        if (!world.isChunkLoaded(cell.x() >> 4, cell.z() >> 4)) {
            return true;
        }
        for (int up = 0; up <= 1; up++) {
            int y = cell.y() + up;
            if (terrain.isInTheWay(cell.x(), y, cell.z()) && !Tree.isGrownLeaf(world.getBlockAt(cell.x(), y, cell.z()))) {
                return true;
            }
        }
        return false;
    }

    /** With nothing left at walking height: a drop resting on a leaf higher up comes down, or it waits for what falls. */
    private boolean bringDownOrWait(Worker worker, Tree tree) {
        Block perch = perchInReach(worker, tree);
        if (perch != null) {
            hands.start(worker, perch, false);
            return true;
        }
        return waitForFalling(worker, tree);
    }

    /**
     * Gives the drop up and says so: the line the checks match and count, then one that names why, for the server's log
     * (issue 224).
     */
    private void giveUpOn(Worker worker, Item drop, String reason) {
        drops.giveUp(drop);
        collecting = null;
        ItemStack left = drop.getItemStack();
        worker.say().accept("left " + left.getAmount() + " " + Toolbelt.name(left) + " it could not get to");
        worker.say().accept("gave up on a drop: " + reason + "; drop at " + at(drop.getLocation())
                + (drop.isOnGround() ? " on the ground" : " not on the ground") + ", body at "
                + at(worker.body().getLocation()) + "; pressed against: " + pressedAgainst(worker.body()));
    }

    /**
     * For the server's log only: the collidable blocks the body's box touches sideways, within {@link #TOUCH}, with
     * type and place, or "nothing". A block in a column that is not loaded is not read ({@link LoadedColumn}).
     */
    private static String pressedAgainst(Mannequin body) {
        BoundingBox box = body.getBoundingBox().expand(TOUCH, 0.0, TOUCH);
        List<String> touched = new ArrayList<>();
        for (int x = (int) Math.floor(box.getMinX()); x <= (int) Math.floor(box.getMaxX()); x++) {
            for (int z = (int) Math.floor(box.getMinZ()); z <= (int) Math.floor(box.getMaxZ()); z++) {
                for (int y = (int) Math.floor(box.getMinY()); y <= (int) Math.floor(box.getMaxY()); y++) {
                    Block block = body.getWorld().getBlockAt(x, y, z);
                    if (LoadedColumn.isLoaded(block) && block.isCollidable() && block.getBoundingBox().overlaps(box)) {
                        touched.add(block.getType() + " at " + x + " " + y + " " + z);
                    }
                }
            }
        }
        return touched.isEmpty() ? "nothing" : String.join(", ", touched);
    }

    private static String at(Location where) {
        return String.format(Locale.ROOT, "%.2f %.2f %.2f", where.getX(), where.getY(), where.getZ());
    }

    /** The grown leaf block a drop has come to rest on, or null if it rests on anything else. */
    private static Block perchOf(Item drop) {
        Block under = drop.getLocation().subtract(0.0, RESTING_ON, 0.0).getBlock();
        // The drop's own column: an item entity is found only in a loaded chunk, and Tree.isGrownLeaf tests it too.
        return drop.isOnGround() && Tree.isGrownLeaf(under) ? under : null;
    }

    /** The leaf under the nearest drop that rests on a leaf it can break from here, at any height. Null if none. */
    private Block perchInReach(Worker worker, Tree tree) {
        if (drops.asksNoMore()) {
            return null;
        }
        Location here = worker.body().getLocation();
        return worker.body().getWorld().getNearbyEntitiesByType(Item.class, tree.standPoint(), drops.radius(), FALL_HEIGHT,
                        item -> Pickup.isFree(item, worker.owner()) && !drops.isGivenUp(item)
                                && perchOf(item) != null && hands.canBreak(worker, perchOf(item)))
                .stream()
                .min(Comparator.comparingDouble(item -> item.getLocation().distanceSquared(here)))
                .map(TreeDrops::perchOf)
                .orElse(null);
    }

    /** What dropped near the trunk, that it has not given up on, and that is still on its way down. */
    private Collection<Item> falling(Worker worker, Tree tree) {
        if (drops.asksNoMore()) {
            return List.of();
        }
        double floor = tree.standPoint().getY() - Pickup.LYING_BELOW;
        return worker.body().getWorld().getNearbyEntitiesByType(Item.class, tree.standPoint(), drops.radius(), FALL_HEIGHT,
                item -> Pickup.isFree(item, worker.owner()) && !drops.isGivenUp(item) && !item.isOnGround()
                        && item.getLocation().getY() >= floor);
    }
}
