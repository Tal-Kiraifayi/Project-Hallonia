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
 * the way is safe and no monster is near; else standing guard, awake, two blocks from the owner's bed, until the owner
 * gets up (owner, 2026-12-26; docs/player-heuristics.md, section 9). It walks to a cell beside the bed and lies down
 * from there; it is never put on a bed from across the room (docs/lie-down-in-a-bed-design.md, D1 to D5). Three places
 * in order, and a place to which it found no way is not tried again until the owner gets up ({@link #ownerInBed}). A
 * companion on guard stays on guard: a bed that becomes free in the night is not gone to (our smallest reading).
 *
 * <p>"Safe": no monster ({@link Enemy}) within {@link MonsterClearance#BLOCKS} of the bed, or of the companion as it
 * chooses, and a way the way-finding finds: it keeps to ground that is not harmful ({@link BlockTerrain}: lava, fire,
 * cactus and the rest of its list), takes no drop over {@code Steps.SAFE_DROP}, and does not go under water. A bed whose
 * way it cannot find counts like no bed. A monster that turns up on the way is fought as at any time.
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
 *     for the monsters, which loads no chunk. Tested headless.
 * @platform.neoforge night-guard: Not built.
 */
final class Sleep {
    /**
     * The straight-line reach of the walk to a bed: none. The 30 blocks are where a bed is looked for, not the length
     * of the way; what bounds the walk is the way-finding's own budget ({@code WayFinder.MOST_EXPANDED} cells a search)
     * and the owner getting up.
     */
    private static final double WALK_REACH = Double.POSITIVE_INFINITY;
    private static final int BED_SEARCH_HEIGHT = BedReach.HEIGHT;
    /**
     * Where the walk to a cell beside the bed stops and starts again, from the cell's middle: inside its column, which
     * is 0.5 each way, so a body that stands is in that cell and never in the next, 0.6 off. Starting and stopping on
     * one distance does no harm here: it lies down on the tick it stands.
     */
    private static final double STOP_AND_START = 0.4;
    private static final int MOST_TRIES_A_TICK = 4;
    /** Posts given up, each by a search for a way, before it stands where it is. */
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

    /** The places it lies, in the order they are tried. */
    private enum Place {
        BED, GUARD_POST, WHERE_IT_STANDS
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
    /** Places with no way to them, kept until the owner gets up: a fight or the leash wakes it, and leaves them. */
    private boolean noWayToABed;
    /** The posts it found no way to, until the owner gets up; it tries the others before it stands where it is. */
    private final Set<Cell> closedPosts = new HashSet<>();
    private boolean retriedBesideTheBed;
    /** Once on guard, always on guard until the owner gets up: a bed free in the night is not gone to. */
    private boolean onGuard;
    /** The bed it last set off for: after a fight it looks at that bed again, and does not scan for another. */
    private Block lastBed;
    /** Set off for a bed, or in one: the owner's leash yields to the walk, until the owner gets up or it guards. */
    private boolean outForTheNight;
    private boolean ownerLyingInBed;
    private Place place;
    /** The head block of the bed it goes to, and which way that bed faced when it was chosen. */
    private Block bed;
    private BlockFace bedFacing;
    /** The post it guards from, held in the server's one book of posts ({@link GuardPosts}). */
    private Cell post;
    private World postWorld;
    /** The cell it walks to, and the middle of it; and where it lies once there. */
    private Cell goalCell;
    private Location goal;
    private Location lyingAt;
    private boolean asleep;
    private int ticks;
    /**
     * What lying down has changed and nothing has put back yet: the bed marked occupied, and the gravity taken away.
     * Kept apart from the place, so that putting one back again is tried after a throw. The bed is given back without
     * this companion when its chunk unloads ({@link BedMarks}); this is then a mark that no longer stands.
     */
    private BedMark marked;
    private boolean weightless;
    /** Said once for each place it has reached on guard, so that what it saw can be told from what it was heading for. */
    private boolean atItsPost;

    Sleep(BedMarks marks, Consumer<String> say) {
        this.marks = marks;
        this.say = say;
    }

    boolean isAsleep() {
        return asleep;
    }

    /** True while it has chosen to stand guard by the owner's bed: awake, at its post or where it stands. */
    boolean isOnGuard() {
        return onGuard && !asleep && place != null;
    }

    /**
     * True while the sleep may go on although the owner is further than the leash ({@code WorkArea.LEASH}): it is on
     * its way to a bed, or in one, or fought on the way. The leash yields to the walk to bed, and only to that.
     */
    boolean isOutForTheNight() {
        return outForTheNight;
    }

    /**
     * Told on each tick whether the owner is in bed and the companion follows. Once it is not, the places it found no
     * way to are forgotten: the next night starts afresh. Not cleared by {@link #wake}, which a fight calls too.
     */
    void ownerInBed(boolean inBed) {
        ownerLyingInBed = inBed;
        if (!inBed) {
            noWayToABed = false;
            closedPosts.clear();
            retriedBesideTheBed = false;
            onGuard = false;
            outForTheNight = false;
            lastBed = null;
        }
    }

    /**
     * Call every tick the owner is in bed. {@code ownerBed} is the head block of that bed. Not asleep, it walks to the
     * place it chose, or chooses one: the next place when there was no way, and afresh when the bed is no longer an
     * empty one or the post no longer clear. On guard it stands at its post, or where it stands, facing the bed. Asleep,
     * it gets up first if the bed is no longer its own, or if it was moved from where it lay, as {@code /companion
     * come} does.
     */
    void tick(Mannequin body, FollowSteering steering, Block ownerBed) {
        ticks++;
        if (asleep && (isBedGone() || !isWithin(body, lyingAt, LIES_WITHIN))) {
            wake(body);
        }
        if (asleep) {
            stayPut(body);
            return;
        }
        // Left by a lying down or a waking that threw half way: its own mark must not read as a player's.
        undoLyingDown(body);
        for (int tries = 0; tries < MOST_TRIES_A_TICK; tries++) {
            if (place != null && !isPlaceStillGood()) {
                // A bed taken or broken is no bed to look at again: the next nearest one is scanned for.
                lastBed = place == Place.BED ? null : lastBed;
                forgetPlace();
            }
            if (place == null && !choose(body, steering, ownerBed)) {
                // Another companion scanned for a bed on this tick: it waits one tick, awake and still.
                steering.stop();
                return;
            }
            Walk outcome = place == Place.WHERE_IT_STANDS ? Walk.ARRIVED : walk(body, steering);
            if (outcome == Walk.ON_ITS_WAY) {
                return;
            }
            if (outcome == Walk.ARRIVED && place != Place.BED) {
                keepGuard(body, steering, ownerBed);
                return;
            }
            LyingDown lay = outcome == Walk.ARRIVED ? lieDown(body, steering) : LyingDown.NOTHING_CHANGED;
            if (lay == LyingDown.ASLEEP) {
                return;
            }
            // No way, or the move onto the bed came to nothing: the next place.
            closeThePlace();
            steering.forgetTheWayRound();
            if (lay == LyingDown.DISPLACED) {
                // It may be far off or in another world: the next tick asks first whether its owner is near.
                break;
            }
        }
        steering.stop();
    }

    /**
     * Gets up and gives back the bed it marked, if it is still that bed. Safe to call when not asleep. A step that
     * throws does not stop the others; what it did not put back is tried again on the next call.
     */
    void wake(Mannequin body) {
        TickParts steps = new TickParts();
        steps.run(() -> undoLyingDown(body));
        if (asleep) {
            steps.run(() -> say.accept("woke up"));
        }
        forgetPlace();
        steps.finish();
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

    /**
     * The sleep is not asked for on this tick. Gets up as {@link #wake} does. A walk that was going on ends with the
     * way round forgotten, so that following does not take over the way to the bed; the place it walked to is closed
     * only if the walk was to a bed and took it beyond the leash and the owner is still in bed. The walk to a post is
     * never closed so: the post is two blocks from the owner's bed.
     */
    void leave(Mannequin body, FollowSteering steering, boolean beyondLeash) {
        boolean onAWalk = place != null && place != Place.WHERE_IT_STANDS && !asleep;
        if (onAWalk) {
            steering.forgetTheWayRound();
            if (beyondLeash && ownerLyingInBed && place == Place.BED) {
                closeThePlace();
            }
        }
        wake(body);
    }

    /** Walks to the cell beside the bed or to the post, and says if it has got there or has no way. */
    private Walk walk(Mannequin body, FollowSteering steering) {
        BlockTerrain terrain = new BlockTerrain(body.getWorld());
        boolean answered = steering.walkRoundTo(goal, STOP_AND_START, STOP_AND_START, WALK_REACH);
        Location at = body.getLocation();
        Cell feet = new Cell(at.getBlockX(), at.getBlockY(), at.getBlockZ());
        boolean inThePlace = place == Place.BED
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
     * Lies down in the bed from beside it: the body is moved first, and only if that
     * is done are the bed marked, the gravity taken away and the sleep begun. Nothing has changed if the game or a
     * plugin refused the move. A plugin asked about the move may also take, turn or break the bed, or the floor:
     * then the body is put back where it stood. A plugin that sends either move elsewhere, or refuses the one back, has
     * displaced the body: it is left there, awake, with its gravity and no bed marked.
     */
    private LyingDown lieDown(Mannequin body, FollowSteering steering) {
        if (isMonsterWithin(centre(bed))) {
            // One came near the bed since it set off: by the same rule it counts as no bed, and nothing has changed.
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
        if (!isPlaceStillGood()) {
            if (!steering.putAt(stood) || !isAt(body, stood)) {
                return LyingDown.DISPLACED;
            }
            return LyingDown.NOTHING_CHANGED;
        }
        marked = WorldBeds.markOf(bed);
        marks.take(marked);
        weightless = true;
        body.setGravity(false);
        asleep = true;
        ticks = 0;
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
        if (ticks == SECOND_SWING_AT) {
            body.swingMainHand();
        }
    }

    private void forgetPlace() {
        place = null;
        bed = null;
        bedFacing = null;
        if (post != null) {
            marks.posts().release(this);
            post = null;
            postWorld = null;
        }
        goalCell = null;
        goal = null;
        lyingAt = null;
        asleep = false;
        atItsPost = false;
    }

    /** No way to this place: it is not tried again while the owner sleeps. Where it stands is never closed. */
    private void closeThePlace() {
        noWayToABed |= place == Place.BED;
        lastBed = place == Place.BED ? null : lastBed;
        if (place == Place.GUARD_POST) {
            closedPosts.add(post);
        }
        forgetPlace();
    }

    // ---- choosing where ----

    /**
     * The next place that is open: the nearest empty bed within reach of the owner's bed that has a cell beside it, no
     * monster near it or the companion, and, once it has gone on guard or found no way to a bed, a post two blocks from
     * the owner's bed, then where it stands. Every place that is walked to starts with the way round forgotten:
     * following may have left it "no way", which the walk would keep.
     */
    private boolean choose(Mannequin body, FollowSteering steering, Block ownerBed) {
        Location here = body.getLocation();
        BlockTerrain terrain = new BlockTerrain(body.getWorld());
        if (!noWayToABed && !onGuard) {
            boolean hadOne = lastBed != null;
            Block empty = rememberedBedIfSafe(here, terrain);
            if (empty == null && !hadOne) {
                // At most one scan of the beds' range on a tick, whichever companion asks first: the others wait.
                if (!marks.scans().take(body.getWorld().getFullTime())) {
                    return false;
                }
                empty = freeBedFor(here, ownerBed, terrain);
            }
            if (empty != null) {
                lastBed = empty;
                place = Place.BED;
                outForTheNight = true;
                bed = empty;
                bedFacing = ((Bed) empty.getBlockData()).getFacing();
                goTo(body.getWorld(), terrain, cellBeside(terrain, empty, here).get(), steering);
                say.accept("going to an empty bed");
                return true;
            }
        }
        // No bed: it stands guard, and a bed that is free later does not change that. The leash holds it again.
        if (!onGuard) {
            say.accept("going to stand guard by its owner's bed");
        }
        onGuard = true;
        outForTheNight = false;
        Optional<Cell> chosen = postFor(here, ownerBed, terrain, body.getWorld());
        if (chosen.isEmpty() && !retriedBesideTheBed && isBesideTheBed(terrain, here, ownerBed)) {
            // Standing where the owner gets up is no place to stay: the posts are tried once more, then it stays.
            retriedBesideTheBed = true;
            closedPosts.clear();
            chosen = postFor(here, ownerBed, terrain, body.getWorld());
        }
        if (chosen.isPresent()) {
            place = Place.GUARD_POST;
            post = chosen.get();
            postWorld = body.getWorld();
            marks.posts().claim(body.getWorld().getName(), post, this);
            goTo(body.getWorld(), terrain, post, steering);
            return true;
        }
        place = Place.WHERE_IT_STANDS;
        return true;
    }

    /**
     * The bed it set off for before a fight, if it is still a free bed with a cell beside it and no monster is near it
     * or the companion: then no scan is made again. Null when there was none, or it is no longer good (it counts as no
     * bed: a scan for another is not made, for a bed that was good and is not now is the night's answer).
     */
    private Block rememberedBedIfSafe(Location here, BlockTerrain terrain) {
        if (lastBed == null) {
            return null;
        }
        boolean good = isEmptyBedHead(lastBed) && cellBeside(terrain, lastBed, here).isPresent()
                && !isMonsterWithin(centre(lastBed)) && !isMonsterWithin(here);
        if (!good) {
            lastBed = null;
            noWayToABed = true;
        }
        return good ? lastBed : null;
    }

    /** True if an {@link Enemy} is within {@link MonsterClearance#BLOCKS} of this place; loads no chunk. */
    private static boolean isMonsterWithin(Location at) {
        double reach = MonsterClearance.BLOCKS;
        for (Entity near : at.getWorld().getNearbyEntities(at, reach, reach, reach)) {
            if (near instanceof Enemy && !near.isDead()) {
                return true;
            }
        }
        return false;
    }

    /**
     * The nearest free bed within reach that is safe to go to, or null. One query for the monsters round the owner's
     * bed, and one scan of the bed's range: at most 61 by 61 columns, 5 blocks high, 14,135 block reads in all, made
     * once for a choice and never on each tick (a choice is made again only after a fight, or when its bed was taken
     * or broken), and no column that is not loaded is read.
     */
    private static Block freeBedFor(Location here, Block ownerBed, BlockTerrain terrain) {
        List<Location> monsters = monstersAround(ownerBed);
        if (isMonsterNear(monsters, here)) {
            return null;
        }
        return nearestEmptyBed(here, ownerBed,
                block -> !isMonsterNear(monsters, centre(block)) && cellBeside(terrain, block, here).isPresent());
    }

    /** The monsters in reach of the beds or of the companion: one question of the game, which loads no chunk. */
    private static List<Location> monstersAround(Block ownerBed) {
        double reach = BedReach.RANGE + MonsterClearance.BLOCKS;
        List<Location> found = new ArrayList<>();
        for (Entity near : ownerBed.getWorld().getNearbyEntities(centre(ownerBed), reach, reach, reach)) {
            if (near instanceof Enemy && !near.isDead()) {
                found.add(near.getLocation());
            }
        }
        return found;
    }

    private static boolean isMonsterNear(List<Location> monsters, Location at) {
        return monsters.stream().anyMatch(monster -> monster.getWorld() == at.getWorld()
                && MonsterClearance.isNear(monster.getX() - at.getX(), monster.getY() - at.getY(),
                        monster.getZ() - at.getZ()));
    }

    /**
     * The post nearest {@code from}, in the nearest ring that has one: a cell it can stand at, not in water, that no
     * other companion holds and it has found no way to. At most {@link #MOST_POSTS_TRIED} are given up before it stops
     * looking, so that the searches for a way stay few.
     */
    private Optional<Cell> postFor(Location from, Block ownerBed, BlockTerrain terrain, World world) {
        if (!(ownerBed.getBlockData() instanceof Bed owners) || closedPosts.size() >= MOST_POSTS_TRIED) {
            return Optional.empty();
        }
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
                        && !marks.posts().isHeldByAnother(world.getName(), cell, this)) {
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

    /** True if where the body stands is a cell beside the owner's bed, where the owner gets up. */
    private static boolean isBesideTheBed(BlockTerrain terrain, Location here, Block ownerBed) {
        if (!(ownerBed.getBlockData() instanceof Bed owners)) {
            return false;
        }
        Cell feet = new Cell(here.getBlockX(), here.getBlockY(), here.getBlockZ());
        return BedSide.isBeside(terrain, cellOf(ownerBed), owners.getFacing().getModX(), owners.getFacing().getModZ(),
                feet);
    }

    /** The guard's post as the book of posts holds it, for the checks; null if it has none. */
    Cell guardPost() {
        return marks.posts().postOf(this);
    }

    /** On guard: it stands, awake, facing its owner's bed. */
    private void keepGuard(Mannequin body, FollowSteering steering, Block ownerBed) {
        if (!atItsPost) {
            atItsPost = true;
            say.accept("on guard");
        }
        steering.stop();
        float yaw = FollowSteering.yawTowards(body.getLocation(), centre(ownerBed));
        body.setRotation(yaw, 0.0F);
        body.setBodyYaw(yaw);
    }

    private void goTo(World world, BlockTerrain terrain, Cell cell, FollowSteering steering) {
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
                for (int dy = -BED_SEARCH_HEIGHT; dy <= BED_SEARCH_HEIGHT; dy++) {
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

    /** True while the place it chose is still one it would choose: an empty bed, a post it can stand at, or where it stands. */
    private boolean isPlaceStillGood() {
        return switch (place) {
            case BED -> isOurBedStillEmpty();
            case GUARD_POST -> new BlockTerrain(postWorld).standingHeight(goalCell).isPresent();
            case WHERE_IT_STANDS -> true;
        };
    }

    /** True while the block it walks to is still the head of an empty bed that faces the way it did when chosen. */
    private boolean isOurBedStillEmpty() {
        return isEmptyBedHead(bed) && ((Bed) bed.getBlockData()).getFacing() == bedFacing;
    }

    /**
     * True when the bed it lies in is no longer the bed it marked: broken, turned or unmarked, slept in by
     * someone else, or given back because its chunk unloaded while the body was elsewhere.
     */
    private boolean isBedGone() {
        return place == Place.BED && !marks.stands(marked);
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
