package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.BedSide;
import dev.hallonia.spike.core.Cell;
import dev.hallonia.spike.core.TickParts;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Predicate;
import org.bukkit.Location;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.type.Bed;
import org.bukkit.entity.Mannequin;
import org.bukkit.util.Vector;

/**
 * Sleeping while the owner sleeps: in the nearest empty bed nearby, or on the floor beside the owner's bed, or where it
 * stands. It walks to a cell beside the bed and lies down from there; it is never put on a bed from across the room
 * (docs/lie-down-in-a-bed-design.md, D1 to D5). Three places in order, and a place to which it found no way is not
 * tried again until the owner gets up ({@link #ownerInBed}).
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
 * @platform.both sleep-night-skip: A sleeping companion does not count towards skipping the night; the game counts
 *     players only. Read from code.
 */
final class Sleep {
    private static final int BED_SEARCH_RADIUS = 8;
    private static final int BED_SEARCH_HEIGHT = 2;
    /**
     * Where the walk to a cell beside the bed stops and starts again, from the cell's middle: inside its column, which
     * is 0.5 each way, so a body that stands is in that cell and never in the next, 0.6 off. Starting and stopping on
     * one distance does no harm here: it lies down on the tick it stands.
     */
    private static final double STOP_AND_START = 0.4;
    private static final int MOST_TRIES_A_TICK = 4;
    /** How near where it was put a body must be to be there: a plugin may send a move elsewhere. */
    private static final double PUT_WITHIN = 0.05;
    private static final int SECOND_SWING_AT = 7;
    /** How far above a bed block's base the game puts a sleeping player. */
    private static final double HEIGHT_ON_BED = 0.6875;

    /** The places it lies, in the order they are tried. */
    private enum Place {
        BED, FLOOR, WHERE_IT_STANDS
    }

    private enum Walk {
        ON_ITS_WAY, ARRIVED, NO_WAY
    }

    /**
     * What came of lying down. Floor lost: the floor was filled in the move, and the body is back where it stood.
     * Displaced: a plugin left the body somewhere it was neither put nor stood.
     */
    private enum LyingDown {
        ASLEEP, NOTHING_CHANGED, FLOOR_LOST, DISPLACED
    }

    private final Consumer<String> say;
    /** Places with no way to them, kept until the owner gets up: a fight or the leash wakes it, and leaves them. */
    private boolean noWayToABed;
    private boolean noWayToTheFloor;
    private boolean ownerLyingInBed;
    private Place place;
    /** The head block of the bed it goes to, and which way that bed faced when it was chosen. */
    private Block bed;
    private BlockFace bedFacing;
    /** The two blocks of the floor it goes to: beside the head of the owner's bed, and beside its foot. */
    private Block floorByHead;
    private Block floorByFoot;
    /** The cell it walks to, and the middle of it; and where it lies once there. */
    private Cell goalCell;
    private Location goal;
    private Location lyingAt;
    private boolean asleep;
    private int ticks;
    /**
     * What lying down has changed and nothing has put back yet: the bed marked occupied, and which way it faced; the
     * gravity taken away. Kept apart from the place, so that putting one back again is tried after a throw.
     */
    private Block markedBed;
    private BlockFace markedFacing;
    private boolean weightless;

    Sleep(Consumer<String> say) {
        this.say = say;
    }

    boolean isAsleep() {
        return asleep;
    }

    /**
     * Told on each tick whether the owner is in bed and the companion follows. Once it is not, the places it found no
     * way to are forgotten: the next night starts afresh. Not cleared by {@link #wake}, which a fight calls too.
     */
    void ownerInBed(boolean inBed) {
        ownerLyingInBed = inBed;
        if (!inBed) {
            noWayToABed = false;
            noWayToTheFloor = false;
        }
    }

    /**
     * Call every tick the owner is in bed. {@code ownerBed} is the head block of that bed. Not asleep, it walks to the
     * place it chose, or chooses one: the next place when there was no way, and afresh when the bed is no longer an
     * empty one or the floor no longer clear.
     * With nowhere to lie (in the air, in water) it stays awake and keeps still.
     */
    void tick(Mannequin body, FollowSteering steering, Block ownerBed) {
        ticks++;
        if (asleep && isBedGone()) {
            // The mark went with the bed: nothing to give back.
            markedBed = null;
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
                forgetPlace();
            }
            if (place == null && !choose(body, steering, ownerBed)) {
                steering.stop();
                return;
            }
            Walk outcome = place == Place.WHERE_IT_STANDS ? Walk.ARRIVED : walk(body, steering);
            if (outcome == Walk.ON_ITS_WAY) {
                return;
            }
            LyingDown lay = outcome == Walk.ARRIVED ? lieDown(body, steering) : LyingDown.NOTHING_CHANGED;
            if (lay == LyingDown.ASLEEP) {
                return;
            }
            if (lay == LyingDown.FLOOR_LOST) {
                // As when it is filled on the way: the other side may be clear, and this one is not chosen again.
                forgetPlace();
                continue;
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
     * only if the walk took it beyond the leash and the owner is still in bed.
     */
    void leave(Mannequin body, FollowSteering steering, boolean beyondLeash) {
        boolean onAWalk = place != null && place != Place.WHERE_IT_STANDS && !asleep;
        if (onAWalk) {
            steering.forgetTheWayRound();
            if (beyondLeash && ownerLyingInBed) {
                closeThePlace();
            }
        }
        wake(body);
    }

    /** Walks to the cell beside the bed or on the floor, and says if it has got there or has no way. */
    private Walk walk(Mannequin body, FollowSteering steering) {
        BlockTerrain terrain = new BlockTerrain(body.getWorld());
        boolean answered = steering.walkRoundTo(goal, STOP_AND_START, STOP_AND_START);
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
     * Lies down where it stands, or from beside the bed or the floor place: the body is moved first, and only if that
     * is done are the bed marked, the gravity taken away and the sleep begun. Nothing has changed if the game or a
     * plugin refused the move. A plugin asked about the move may also take, turn or break the bed, or fill the floor:
     * then the body is put back where it stood. A plugin that sends either move elsewhere, or refuses the one back, has
     * displaced the body: it is left there, awake, with its gravity and no bed marked.
     */
    private LyingDown lieDown(Mannequin body, FollowSteering steering) {
        steering.stop();
        body.setVelocity(new Vector());
        Location stood = body.getLocation();
        if (place == Place.BED) {
            lyingAt = onBed(bed);
        }
        if (place != Place.WHERE_IT_STANDS && !steering.putAt(lyingAt)) {
            return isAt(body, stood) ? LyingDown.NOTHING_CHANGED : LyingDown.DISPLACED;
        }
        if (!isAt(body, lyingAt)) {
            return LyingDown.DISPLACED;
        }
        if (!isPlaceStillGood()) {
            if (!steering.putAt(stood) || !isAt(body, stood)) {
                return LyingDown.DISPLACED;
            }
            return place == Place.FLOOR ? LyingDown.FLOOR_LOST : LyingDown.NOTHING_CHANGED;
        }
        if (place == Place.BED) {
            markedBed = bed;
            markedFacing = bedFacing;
            setOccupied(bed, true);
        }
        weightless = true;
        body.setGravity(false);
        asleep = true;
        ticks = 0;
        stayPut(body);
        body.swingMainHand();
        say.accept(place == Place.BED ? "asleep in a bed" : "asleep on the floor");
        return LyingDown.ASLEEP;
    }

    private static boolean isAt(Mannequin body, Location place) {
        Location at = body.getLocation();
        return at.getWorld() == place.getWorld() && at.distanceSquared(place) <= PUT_WITHIN * PUT_WITHIN;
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
        floorByHead = null;
        floorByFoot = null;
        goalCell = null;
        goal = null;
        lyingAt = null;
        asleep = false;
    }

    /** No way to this place: it is not tried again while the owner sleeps. Where it stands is never closed. */
    private void closeThePlace() {
        noWayToABed |= place == Place.BED;
        noWayToTheFloor |= place == Place.FLOOR;
        forgetPlace();
    }

    // ---- choosing where ----

    /**
     * The next place that is open: the nearest empty bed with a cell beside it, then the floor beside the owner's bed,
     * then where it stands, if it is on the ground and not in water. False if there is none. Every place that is walked
     * to starts with the way round forgotten: following may have left it "no way", which the walk would keep.
     */
    private boolean choose(Mannequin body, FollowSteering steering, Block ownerBed) {
        Location here = body.getLocation();
        BlockTerrain terrain = new BlockTerrain(body.getWorld());
        if (!noWayToABed) {
            Block empty = nearestEmptyBed(here, ownerBed, block -> cellBeside(terrain, block, here).isPresent());
            if (empty != null) {
                place = Place.BED;
                bed = empty;
                bedFacing = ((Bed) empty.getBlockData()).getFacing();
                goTo(body.getWorld(), terrain, cellBeside(terrain, empty, here).get(), steering);
                say.accept("going to an empty bed");
                return true;
            }
        }
        if (!noWayToTheFloor) {
            Block side = floorBeside(here, ownerBed);
            if (side != null && terrain.standingHeight(cellOf(side)).isPresent()) {
                BlockFace towardsHead = ((Bed) ownerBed.getBlockData()).getFacing();
                place = Place.FLOOR;
                floorByHead = side;
                floorByFoot = side.getRelative(towardsHead.getOppositeFace());
                lyingAt = lying(side, 0.0, towardsHead);
                goTo(body.getWorld(), terrain, cellOf(side), steering);
                say.accept("going to lie down by its owner's bed");
                return true;
            }
        }
        if (body.isOnGround() && !body.isInWater()) {
            place = Place.WHERE_IT_STANDS;
            lyingAt = here.clone();
            if (ownerBed.getBlockData() instanceof Bed owners) {
                lyingAt.setYaw(lyingYaw(owners.getFacing()));
            }
            say.accept("going to lie down by its owner's bed");
            return true;
        }
        return false;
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
        for (int dx = -BED_SEARCH_RADIUS; dx <= BED_SEARCH_RADIUS; dx++) {
            for (int dy = -BED_SEARCH_HEIGHT; dy <= BED_SEARCH_HEIGHT; dy++) {
                for (int dz = -BED_SEARCH_RADIUS; dz <= BED_SEARCH_RADIUS; dz++) {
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

    /**
     * The block beside the owner's bed's head, parallel to it, on whichever side has two clear floor blocks and is
     * nearer; null if neither side is clear, or the owner is not in a bed block.
     */
    private static Block floorBeside(Location from, Block ownerBed) {
        // The owner's own bed, the block a real player lies in: a player's own chunk is kept loaded by the game's ticket
        // for that player (general knowledge, not tested here).
        if (!(ownerBed.getBlockData() instanceof Bed bed)) {
            return null;
        }
        BlockFace towardsHead = bed.getFacing();
        Block foot = ownerBed.getRelative(towardsHead.getOppositeFace());
        Block best = null;
        for (BlockFace side : sidesOf(towardsHead)) {
            Block byHead = ownerBed.getRelative(side);
            if (isClearFloor(byHead) && isClearFloor(foot.getRelative(side))
                    && (best == null || centre(byHead).distanceSquared(from) < centre(best).distanceSquared(from))) {
                best = byHead;
            }
        }
        return best;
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

    /** True while the place it chose is still one it would choose: an empty bed, clear floor, or where it stands. */
    private boolean isPlaceStillGood() {
        return switch (place) {
            case BED -> isOurBedStillEmpty();
            case FLOOR -> isClearFloor(floorByHead) && isClearFloor(floorByFoot)
                    && new BlockTerrain(floorByHead.getWorld()).standingHeight(goalCell).isPresent();
            case WHERE_IT_STANDS -> true;
        };
    }

    /** True while the block it walks to is still the head of an empty bed that faces the way it did when chosen. */
    private boolean isOurBedStillEmpty() {
        return isEmptyBedHead(bed) && ((Bed) bed.getBlockData()).getFacing() == bedFacing;
    }

    /**
     * True when the bed it lies in is no longer a head block, facing as it did, marked occupied. Read only while the
     * bed's column is loaded: a bed in a column that is not cannot be told, and asking would load it.
     */
    private boolean isBedGone() {
        if (place != Place.BED || !LoadedColumn.isLoaded(bed)) {
            return false;
        }
        return !(bed.getBlockData() instanceof Bed now && now.getPart() == Bed.Part.HEAD && now.isOccupied()
                && now.getFacing() == bedFacing);
    }

    /** Unmarks the bed it marked, if it has marked one, only if the block is still a bed head facing the same way. */
    private void giveTheBedBack() {
        if (markedBed == null) {
            return;
        }
        if (!LoadedColumn.isLoaded(markedBed)) {
            // Writing the bed would load its chunk, and a body would be made in an area let go. The mark is kept and
            // given back at the next call once the chunk is loaded: the new body's first tick, before it chooses a bed.
            return;
        }
        if (markedBed.getBlockData() instanceof Bed now && now.getPart() == Bed.Part.HEAD
                && now.getFacing() == markedFacing) {
            setOccupied(markedBed, false);
        }
        markedBed = null;
    }

    private static BlockFace[] sidesOf(BlockFace facing) {
        boolean alongZ = facing == BlockFace.NORTH || facing == BlockFace.SOUTH;
        return alongZ ? new BlockFace[] {BlockFace.EAST, BlockFace.WEST} : new BlockFace[] {BlockFace.NORTH, BlockFace.SOUTH};
    }

    /**
     * True for a block a body can lie in over solid ground. A block whose column is not loaded is no clear floor, and
     * is not read.
     */
    private static boolean isClearFloor(Block block) {
        return LoadedColumn.isLoaded(block) && block.isPassable()
                && block.getRelative(BlockFace.DOWN).getType().isSolid();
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

    private static void setOccupied(Block head, boolean occupied) {
        // The bed is marked in the tick it was last seen to be empty, in a column seen loaded. Giving it back is asked
        // only of a loaded column (giveTheBedBack): a write to a chunk let go loads it (Hypothesis, not tried).
        if (head.getBlockData() instanceof Bed bed) {
            bed.setOccupied(occupied);
            head.setBlockData(bed, false);
        }
    }
}
