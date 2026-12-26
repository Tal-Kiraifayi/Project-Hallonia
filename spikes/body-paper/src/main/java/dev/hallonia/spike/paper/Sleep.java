package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.BedMark;
import dev.hallonia.spike.core.BedMarks;
import dev.hallonia.spike.core.BedReach;
import dev.hallonia.spike.core.BedSide;
import dev.hallonia.spike.core.Cell;
import dev.hallonia.spike.core.GuardPosts;
import dev.hallonia.spike.core.MonsterClearance;
import dev.hallonia.spike.core.TickParts;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Predicate;
import org.bukkit.Location;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.type.Bed;
import org.bukkit.entity.Enemy;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Mannequin;
import org.bukkit.util.Vector;

/**
 * Going to bed while the owner sleeps: in the nearest empty bed within {@link BedReach#RANGE} blocks of the owner's, if
 * the way is safe and no monster is near; else standing guard, awake, by the owner's bed until the owner gets up
 * (owner, 2026-12-26; docs/player-heuristics.md, section 9). It walks to a cell beside the bed and lies down from
 * there; it is never put on a bed from across the room (docs/lie-down-in-a-bed-design.md, D1 to D5).
 *
 * <p>What it is doing now ({@link Doing}), and what comes after it:
 *
 * <table>
 *   <caption>The night, state by state; each state has one method</caption>
 *   <tr><th>Now</th><th>Next</th></tr>
 *   <tr><td>NOTHING, beds open ({@link #chooseBed})</td><td>TO_BED: a good bed. No bed: the beds are closed until the
 *       owner gets up. It waits, still, on a tick on which another companion scans</td></tr>
 *   <tr><td>TO_BED ({@link #walkToBed})</td><td>ASLEEP: it got there. NOTHING: the bed was taken, broken or turned.
 *       No way, a monster near, or the move refused: the beds are closed</td></tr>
 *   <tr><td>ASLEEP</td><td>NOTHING: its bed is gone, or it was moved</td></tr>
 *   <tr><td>NOTHING, beds closed ({@link #choosePost})</td><td>TO_POST, with a post or, for want of one, where it
 *       stands</td></tr>
 *   <tr><td>TO_POST ({@link #guard})</td><td>ON_GUARD: it got there. NOTHING: no way to it, that post is closed until
 *       the owner gets up</td></tr>
 *   <tr><td>ON_GUARD ({@link #guard})</td><td>NOTHING: its post was built over, or it was pushed off and has no way
 *       back</td></tr>
 *   <tr><td>any</td><td>NOTHING: a fight, its body gone, or the owner up ({@link #wake})</td></tr>
 * </table>
 *
 * <p>What it knows of this night (the bed it set off for, the beds closed, the posts closed) outlives a fight and is
 * forgotten only when the owner gets up ({@link #ownerInBed}). So after a fight it goes on to the same bed, without a
 * scan while that bed is still good, and a guard goes back on guard: a bed that becomes free in the night is not gone
 * to (our smallest reading). One bed is tried: with no way to it, it stands guard, though a farther bed might have been
 * reached (the design's D4).
 *
 * <p>"Safe": no monster ({@link Enemy}) within {@link MonsterClearance#BLOCKS} of the bed or of the companion, asked in
 * one way as it sets off and again as it lies down, and a way the way-finding finds: it keeps to ground that is not
 * harmful ({@link BlockTerrain}: lava, fire, cactus and the rest of its list), takes no drop over
 * {@code Steps.SAFE_DROP}, and does not go under water. A monster that turns up on the way is fought as at any time.
 *
 * <p>A known limit: with four posts closed, or none to stand at, it stands guard where it is, as the last resort. That
 * may be beside its owner's bed, in the way of the owner getting up.
 *
 * <p>A mannequin has no public "sleep" call. Lying down puts the body where the game puts a sleeping player (on the
 * bed's head block, turned along the bed), a short move from beside the bed, and only then marks the bed occupied; the
 * caller sets the lying pose. A client turns a body towards the way it looks only while its arm swings, so the arm
 * swings twice as it lies down to line the body up with the bed.
 *
 * @platform.paper sleep: No public sleep call for a mannequin. The body is teleported onto the bed's head block, its
 *     gravity is switched off, the bed's block data is marked occupied, and the caller sets the lying pose. The client
 *     is not told which way the bed points, hence the arm swings. Tested headless; not seen.
 * @platform.neoforge sleep: The game's startSleeping(BlockPos) places the body, marks the bed and tells the client
 *     which way the bed points, so none of the above should be needed. stopSleeping undoes it. Untested.
 * @platform.both sleep-night-skip: A companion, asleep or on guard, does not count towards skipping the night; the game
 *     counts players only. Read from code.
 * @platform.paper night-guard: The guard is awake and stands at its post, with no pose or bed change; World#getNearbyEntities
 *     for the monsters, which loads no chunk. Hypothesis: not yet run on a server.
 * @platform.neoforge night-guard: Not built.
 */
final class Sleep {
    /**
     * The straight-line reach of the walk to a bed: none. The 30 blocks are where a bed is looked for, not the length
     * of the way; what bounds the walk is the way-finding's own budget ({@code WayFinder.MOST_EXPANDED} cells a search)
     * and the owner getting up.
     */
    private static final double WALK_REACH = Double.POSITIVE_INFINITY;
    /**
     * Where the walk to a cell beside the bed stops and starts again, from the cell's middle: inside its column, which
     * is 0.5 each way, so a body that stands is in that cell and never in the next, 0.6 off. Starting and stopping on
     * one distance does no harm here: it lies down on the tick it stands.
     */
    private static final double STOP_AND_START = 0.4;
    /** Choosing a place is one step and walking there the next: four walks, each one search for a way at most. */
    private static final int MOST_STEPS_A_TICK = 8;
    /** Posts closed, each by a search for a way, before it stands where it is. */
    private static final int MOST_POSTS_TRIED = 4;
    /** How near where it was put a body must be to be there: a plugin may send a move elsewhere. */
    private static final double PUT_WITHIN = 0.05;
    /**
     * How far from where it lay down a body still lies there: half a block, so that a nudge does not wake it. One
     * brought to its owner, or teleported or pushed off the bed, is further.
     */
    private static final double LIES_WITHIN = 0.5;
    private static final int SECOND_SWING_AT = 7;
    /** How far above a bed block's base the game puts a sleeping player. */
    private static final double HEIGHT_ON_BED = 0.6875;

    /** What it is doing now; what follows what is in the class text. */
    private enum Doing {
        NOTHING, TO_BED, ASLEEP, TO_POST, ON_GUARD
    }

    private enum Walk {
        ON_ITS_WAY, ARRIVED, NO_WAY
    }

    /**
     * What came of lying down. Displaced: a plugin left the body somewhere it was neither put nor stood.
     */
    private enum LyingDown {
        ASLEEP, NOTHING_CHANGED, DISPLACED
    }

    /** The server's one set of marked beds, which gives a bed back also when this companion cannot. */
    private final BedMarks marks;
    private final Consumer<String> say;

    // What it knows of this night: forgotten when the owner gets up, and kept through a fight.
    /** The head block of the bed it set off for; null before it has, and once the beds are closed. */
    private Block bed;
    /** No bed tonight: none was good, or there was no getting into the one it went to. It stands guard. */
    private boolean bedsClosed;
    /** The posts it found no way to. */
    private final Set<Cell> closedPosts = new HashSet<>();

    // What it is doing now: ended by a fight too.
    private Doing doing = Doing.NOTHING;
    /** Which way the bed faced as it set off for it. */
    private BlockFace bedFacing;
    /** The cell it walks to, beside the bed or its post, and the middle of it; null for a guard who has no post. */
    private Cell goalCell;
    private Location goal;
    private Location lyingAt;
    /** Counted from the tick it lay down on. */
    private int ticksAsleep;
    /**
     * What lying down has changed and nothing has put back yet: the bed marked occupied, and the gravity taken away.
     * Kept apart from what it is doing, so that putting one back again is tried after a throw. The bed is given back
     * without this companion when its chunk unloads ({@link BedMarks}); this is then a mark that no longer stands.
     */
    private BedMark marked;
    private boolean weightless;

    Sleep(BedMarks marks, Consumer<String> say) {
        this.marks = marks;
        this.say = say;
    }

    boolean isAsleep() {
        return doing == Doing.ASLEEP;
    }

    /**
     * True while the sleep may go on although the owner is further than the leash ({@code WorkArea.LEASH}): it is on
     * its way to a bed, or in one, or fought on the way. The leash yields to the walk to bed, and only to that.
     */
    boolean isOutForTheNight() {
        return bed != null;
    }

    /**
     * Told on each tick whether the owner is in bed and the companion follows. Once it is not, what it knew of the
     * night is forgotten: the next one starts afresh. Not done by {@link #wake}, which a fight calls too.
     */
    void ownerInBed(boolean inBed) {
        if (!inBed) {
            bed = null;
            bedsClosed = false;
            closedPosts.clear();
        }
    }

    /**
     * Call every tick the owner is in bed. {@code ownerBed} is the head block of that bed. Asleep, it gets up first if
     * the bed is no longer its own, or if it was moved from where it lay, as {@code /companion come} does. Awake, it
     * takes the steps of the night until one is enough for this tick.
     */
    void tick(Mannequin body, FollowSteering steering, Block ownerBed) {
        ticksAsleep++;
        if (isAsleep() && (!marks.stands(marked) || !isWithin(body, lyingAt, LIES_WITHIN))) {
            wake(body);
        }
        if (isAsleep()) {
            stayPut(body);
            return;
        }
        // Left by a lying down or a waking that threw half way: its own mark must not read as a player's.
        undoLyingDown(body);
        for (int steps = 0; steps < MOST_STEPS_A_TICK; steps++) {
            if (isEnoughForThisTick(body, steering, ownerBed)) {
                return;
            }
        }
        steering.stop();
    }

    /** One step from where the night stands; true if there is nothing more to do on this tick. */
    private boolean isEnoughForThisTick(Mannequin body, FollowSteering steering, Block ownerBed) {
        return switch (doing) {
            case NOTHING -> bedsClosed ? choosePost(body, steering, ownerBed) : chooseBed(body, steering, ownerBed);
            case TO_BED -> walkToBed(body, steering);
            case TO_POST, ON_GUARD -> guard(body, steering, ownerBed);
            case ASLEEP -> true;
        };
    }

    /**
     * Gets up and gives back the bed it marked, if it is still that bed. Safe to call when not asleep. A step that
     * throws does not stop the others; what it did not put back is tried again on the next call.
     */
    void wake(Mannequin body) {
        TickParts steps = new TickParts();
        steps.run(() -> undoLyingDown(body));
        if (isAsleep()) {
            steps.run(() -> say.accept("woke up"));
        }
        doNothing();
        steps.finish();
    }

    /**
     * The sleep is not asked for on this tick. Gets up as {@link #wake} does. A walk that was going on ends with the
     * way round forgotten, so that following does not take over the way to the bed. It closes no place.
     */
    void leave(Mannequin body, FollowSteering steering) {
        if (doing != Doing.NOTHING && !isAsleep()) {
            steering.forgetTheWayRound();
        }
        wake(body);
    }

    private void doNothing() {
        doing = Doing.NOTHING;
        marks.posts().release(this);
        goalCell = null;
        goal = null;
        lyingAt = null;
    }

    /** Puts back what lying down changed and nothing has put back yet, each on its own. */
    private void undoLyingDown(Mannequin body) {
        TickParts steps = new TickParts();
        steps.run(this::giveTheBedBack);
        steps.run(() -> giveTheGravityBack(body));
        steps.finish();
    }

    private void giveTheGravityBack(Mannequin body) {
        if (weightless) {
            body.setGravity(true);
            weightless = false;
        }
    }

    // ---- a bed ----

    /**
     * Sets off for the bed it set off for before, if that is still good, or else for the nearest good one, which takes
     * the one scan of the beds' range that all companions have on a tick: without that turn it stands still and asks
     * again on the next tick. With no good bed the beds are closed.
     */
    private boolean chooseBed(Mannequin body, FollowSteering steering, Block ownerBed) {
        Location here = body.getLocation();
        BlockTerrain terrain = new BlockTerrain(body.getWorld());
        if (bed == null || !isGood(bed, here, terrain)) {
            if (!marks.scans().take()) {
                steering.stop();
                return true;
            }
            bed = goodBedFor(here, ownerBed, terrain);
        }
        if (bed == null) {
            closeTheBeds();
            return false;
        }
        doing = Doing.TO_BED;
        bedFacing = ((Bed) bed.getBlockData()).getFacing();
        goTo(terrain, cellBeside(terrain, bed, here).orElseThrow(), body.getWorld(), steering);
        say.accept("going to an empty bed");
        return false;
    }

    private boolean walkToBed(Mannequin body, FollowSteering steering) {
        if (!isBedAsChosen()) {
            doNothing();
            return false;
        }
        Walk walk = walk(body, steering);
        if (walk == Walk.ON_ITS_WAY) {
            return true;
        }
        LyingDown lay = walk == Walk.ARRIVED ? lieDown(body, steering) : LyingDown.NOTHING_CHANGED;
        if (lay == LyingDown.ASLEEP) {
            return true;
        }
        closeTheBeds();
        if (lay == LyingDown.DISPLACED) {
            // It may be far off or in another world: the next tick asks first whether its owner is near.
            steering.stop();
            return true;
        }
        return false;
    }

    /** No bed tonight: from here it stands guard, and the leash holds it again. */
    private void closeTheBeds() {
        bed = null;
        bedsClosed = true;
        doNothing();
    }

    /** Walks to the cell beside the bed or to the post, and says if it has got there or has no way. */
    private Walk walk(Mannequin body, FollowSteering steering) {
        BlockTerrain terrain = new BlockTerrain(body.getWorld());
        boolean answered = steering.walkRoundTo(goal, STOP_AND_START, STOP_AND_START, WALK_REACH);
        Location at = body.getLocation();
        Cell feet = new Cell(at.getBlockX(), at.getBlockY(), at.getBlockZ());
        boolean inThePlace = doing == Doing.TO_BED
                ? BedSide.isBeside(terrain, cellOf(bed), bedFacing.getModX(), bedFacing.getModZ(), feet)
                : feet.equals(goalCell);
        boolean arrived = BedSide.hasArrived(answered, steering.isWalking(), body.isOnGround(), inThePlace);
        if (arrived) {
            return Walk.ARRIVED;
        }
        return BedSide.hasNoWay(answered, steering.hasNoWay(), steering.isLeftBehind(), steering.isWalking(),
                body.isOnGround(), arrived) ? Walk.NO_WAY : Walk.ON_ITS_WAY;
    }

    /**
     * Lies down in the bed from beside it: the body is moved first, and only if that is done are the bed marked, the
     * gravity taken away and the sleep begun. Nothing has changed if a monster came near, or if the game or a plugin
     * refused the move. A plugin asked about the move may also take, turn or break the bed: then the body is put back
     * where it stood. A plugin that sends either move elsewhere, or refuses the one back, has displaced the body: it is
     * left there, awake, with its gravity and no bed marked.
     */
    private LyingDown lieDown(Mannequin body, FollowSteering steering) {
        if (!isClearOfMonsters(bed, body.getLocation())) {
            // One came near since it set off: by the same rule it counts as no bed, and nothing has changed.
            return LyingDown.NOTHING_CHANGED;
        }
        steering.stop();
        body.setVelocity(new Vector());
        Location stood = body.getLocation();
        lyingAt = onBed(bed);
        if (!steering.putAt(lyingAt)) {
            return isAt(body, stood) ? LyingDown.NOTHING_CHANGED : LyingDown.DISPLACED;
        }
        if (!isAt(body, lyingAt)) {
            return LyingDown.DISPLACED;
        }
        if (!isBedAsChosen()) {
            if (!steering.putAt(stood) || !isAt(body, stood)) {
                return LyingDown.DISPLACED;
            }
            return LyingDown.NOTHING_CHANGED;
        }
        marked = WorldBeds.markOf(bed);
        marks.take(marked);
        weightless = true;
        body.setGravity(false);
        doing = Doing.ASLEEP;
        ticksAsleep = 0;
        stayPut(body);
        body.swingMainHand();
        say.accept("asleep in a bed");
        return LyingDown.ASLEEP;
    }

    private static boolean isAt(Mannequin body, Location place) {
        return isWithin(body, place, PUT_WITHIN);
    }

    private static boolean isWithin(Mannequin body, Location place, double reach) {
        Location at = body.getLocation();
        return at.getWorld() == place.getWorld() && at.distanceSquared(place) <= reach * reach;
    }

    private void stayPut(Mannequin body) {
        float yaw = lyingAt.getYaw();
        body.setRotation(yaw, 0.0F);
        body.setBodyYaw(yaw);
        if (ticksAsleep == SECOND_SWING_AT) {
            body.swingMainHand();
        }
    }

    /** True if it may set off for this bed: empty, with a cell beside it, and no monster near it or the companion. */
    private static boolean isGood(Block head, Location here, BlockTerrain terrain) {
        return isEmptyBedHead(head) && cellBeside(terrain, head, here).isPresent() && isClearOfMonsters(head, here);
    }

    /**
     * The nearest good bed within reach of the owner's, or null. The same answer as {@link #isGood} for each bed, with
     * the monsters round all of them asked for once. The scan is 2,821 columns, 5 blocks high: 14,105 positions at
     * most, and no column that is not loaded is read.
     */
    private static Block goodBedFor(Location here, Block ownerBed, BlockTerrain terrain) {
        if (isMonsterNear(here)) {
            return null;
        }
        List<Location> monsters = monstersRound(centre(ownerBed), BedReach.RANGE + MonsterClearance.BLOCKS);
        return nearestEmptyBed(here, ownerBed,
                head -> !isNearOneOf(monsters, centre(head)) && cellBeside(terrain, head, here).isPresent());
    }

    /** The one test of "no monsters nearby", as it sets off and as it lies down: of the bed and of the body. */
    private static boolean isClearOfMonsters(Block head, Location body) {
        return !isMonsterNear(centre(head)) && !isMonsterNear(body);
    }

    private static boolean isMonsterNear(Location at) {
        return isNearOneOf(monstersRound(at, MonsterClearance.BLOCKS), at);
    }

    /**
     * Where the living monsters round a place stand; loads no chunk. The game answers by their boxes, so it is asked for
     * a block more, and {@link #isNearOneOf} decides by where each stands: a monster that stands still never changes
     * the answer.
     */
    private static List<Location> monstersRound(Location at, double reach) {
        double asked = reach + 1.0;
        List<Location> found = new ArrayList<>();
        for (Entity near : at.getWorld().getNearbyEntities(at, asked, asked, asked)) {
            if (near instanceof Enemy && !near.isDead()) {
                found.add(near.getLocation());
            }
        }
        return found;
    }

    private static boolean isNearOneOf(List<Location> monsters, Location at) {
        return monsters.stream().anyMatch(monster -> MonsterClearance.isNear(monster.getX() - at.getX(),
                monster.getY() - at.getY(), monster.getZ() - at.getZ()));
    }

    // ---- standing guard ----

    /**
     * Sets off for the nearest open post; with none it stands guard where it is. It says so as it goes on guard, not
     * again for each post it had no way to.
     */
    private boolean choosePost(Mannequin body, FollowSteering steering, Block ownerBed) {
        BlockTerrain terrain = new BlockTerrain(body.getWorld());
        doing = Doing.TO_POST;
        if (closedPosts.isEmpty()) {
            say.accept("going to stand guard by its owner's bed");
        }
        postFor(body.getLocation(), ownerBed, terrain).ifPresent(post -> {
            marks.posts().claim(body.getWorld().getName(), post, this);
            goTo(terrain, post, body.getWorld(), steering);
        });
        return false;
    }

    /** Walks to its post, if it has one, and stands there awake, facing its owner's bed. */
    private boolean guard(Mannequin body, FollowSteering steering, Block ownerBed) {
        if (goalCell != null) {
            if (new BlockTerrain(goal.getWorld()).standingHeight(goalCell).isEmpty()) {
                doNothing();
                return false;
            }
            Walk walk = walk(body, steering);
            if (walk == Walk.ON_ITS_WAY) {
                return true;
            }
            if (walk == Walk.NO_WAY) {
                closedPosts.add(goalCell);
                doNothing();
                return false;
            }
        }
        if (doing != Doing.ON_GUARD) {
            doing = Doing.ON_GUARD;
            say.accept("on guard");
        }
        steering.stop();
        float yaw = FollowSteering.yawTowards(body.getLocation(), centre(ownerBed));
        body.setRotation(yaw, 0.0F);
        body.setBodyYaw(yaw);
        return true;
    }

    /**
     * The post nearest {@code from}, in the nearest ring that has one: a cell it can stand at, not in water, that no
     * other companion holds and it has found no way to. None once {@link #MOST_POSTS_TRIED} are closed, so that the
     * searches for a way stay few.
     */
    private Optional<Cell> postFor(Location from, Block ownerBed, BlockTerrain terrain) {
        if (!(ownerBed.getBlockData() instanceof Bed owners) || closedPosts.size() >= MOST_POSTS_TRIED) {
            return Optional.empty();
        }
        String world = ownerBed.getWorld().getName();
        for (int out = GuardPosts.DISTANCE; out <= GuardPosts.FARTHEST; out++) {
            Cell nearest = null;
            double nearestDistance = Double.MAX_VALUE;
            for (Cell cell : GuardPosts.cellsAround(cellOf(ownerBed), owners.getFacing().getModX(),
                    owners.getFacing().getModZ(), out)) {
                double across = cell.middleX() - from.getX();
                double along = cell.middleZ() - from.getZ();
                double up = cell.y() - from.getY();
                double distance = across * across + along * along + up * up;
                if (distance < nearestDistance && !closedPosts.contains(cell) && terrain.standingHeight(cell).isPresent()
                        && !terrain.isWater(cell.x(), cell.y(), cell.z())
                        && !marks.posts().isHeldByAnother(world, cell, this)) {
                    nearest = cell;
                    nearestDistance = distance;
                }
            }
            if (nearest != null) {
                return Optional.of(nearest);
            }
        }
        return Optional.empty();
    }

    /** The guard's post as the book of posts holds it, for the checks; null if it has none. */
    Cell guardPost() {
        return marks.posts().postOf(this);
    }

    // ---- cells and blocks ----

    /** Each walk starts with the way round forgotten: following may have left it "no way", which it would keep. */
    private void goTo(BlockTerrain terrain, Cell cell, World world, FollowSteering steering) {
        goalCell = cell;
        goal = new Location(world, cell.middleX(), terrain.standingHeight(cell).getAsDouble(), cell.middleZ());
        steering.forgetTheWayRound();
    }

    /** The head of the empty bed nearest {@code from}, within reach of the owner's bed; null if none. Package-private for its check. */
    static Block nearestEmptyBed(Location from, Block ownerBed) {
        return nearestEmptyBed(from, ownerBed, block -> true);
    }

    /** As {@link #nearestEmptyBed(Location, Block)}, among the beds {@code accepts}, asked of an empty bed's head. */
    private static Block nearestEmptyBed(Location from, Block ownerBed, Predicate<Block> accepts) {
        Block nearest = null;
        double nearestDistance = Double.MAX_VALUE;
        for (int dx = -BedReach.RANGE; dx <= BedReach.RANGE; dx++) {
            for (int dz = -BedReach.RANGE; dz <= BedReach.RANGE; dz++) {
                if (!BedReach.isWithinAcross(dx, dz)
                        || !LoadedColumn.isLoaded(ownerBed.getRelative(dx, 0, dz))) {
                    continue;
                }
                for (int dy = -BedReach.HEIGHT; dy <= BedReach.HEIGHT; dy++) {
                    Block block = ownerBed.getRelative(dx, dy, dz);
                    double distance = centre(block).distanceSquared(from);
                    if (distance < nearestDistance && isEmptyBedHead(block) && !block.equals(ownerBed)
                            && accepts.test(block)) {
                        nearest = block;
                        nearestDistance = distance;
                    }
                }
            }
        }
        return nearest;
    }

    /** True for the head of a bed no one is in. A block whose column is not loaded is no bed, and is not read. */
    private static boolean isEmptyBedHead(Block block) {
        return LoadedColumn.isLoaded(block)
                && Tag.BEDS.isTagged(block.getType())
                && block.getBlockData() instanceof Bed bed && bed.getPart() == Bed.Part.HEAD && !bed.isOccupied();
    }

    private static Location onBed(Block head) {
        // The bed the guarded search found this tick, in a column it saw loaded.
        Bed bed = (Bed) head.getBlockData();
        return lying(head, HEIGHT_ON_BED, bed.getFacing());
    }

    /** The cell beside this bed's head nearest {@code from}, where a body can stand; empty if there is none. */
    private static Optional<Cell> cellBeside(BlockTerrain terrain, Block head, Location from) {
        BlockFace facing = ((Bed) head.getBlockData()).getFacing();
        return BedSide.nearest(terrain, cellOf(head), facing.getModX(), facing.getModZ(), from.getX(), from.getY(),
                from.getZ());
    }

    private static Cell cellOf(Block block) {
        return new Cell(block.getX(), block.getY(), block.getZ());
    }

    /** True while the bed it set off for is still an empty one that faces the way it did then. */
    private boolean isBedAsChosen() {
        return bed != null && isEmptyBedHead(bed) && ((Bed) bed.getBlockData()).getFacing() == bedFacing;
    }

    /** Gives back the bed it marked, if it has marked one: only its own mark, and no chunk is loaded for it. */
    private void giveTheBedBack() {
        if (marked != null) {
            marks.giveBack(marked);
            marked = null;
        }
    }

    private static Location lying(Block headBlock, double height, BlockFace towardsHead) {
        Location at = headBlock.getLocation().add(0.5, height, 0.5);
        at.setYaw(lyingYaw(towardsHead));
        at.setPitch(0.0F);
        return at;
    }

    /** The body rotation a client gives a player sleeping in a bed whose head points this way. */
    private static float lyingYaw(BlockFace towardsHead) {
        return switch (towardsHead) {
            case SOUTH -> 90.0F;
            case NORTH -> -90.0F;
            case EAST -> 180.0F;
            default -> 0.0F;
        };
    }

    private static Location centre(Block block) {
        return block.getLocation().add(0.5, 0.0, 0.5);
    }
}
