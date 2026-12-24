package dev.hallonia.spike.paper;

import java.util.function.Consumer;
import org.bukkit.Location;
import org.bukkit.Tag;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.type.Bed;
import org.bukkit.entity.Mannequin;
import org.bukkit.util.Vector;

/**
 * Sleeping while the owner sleeps: in the nearest empty bed nearby, or on the floor beside the owner's bed.
 *
 * <p>A mannequin has no public "sleep" call. This puts the body where the game puts a sleeping player (on
 * the bed's head block, turned along the bed) and marks the bed occupied; the caller sets the lying pose.
 * A client turns a body towards the way it looks only while its arm swings, so the arm swings twice as it
 * lies down to line the body up with the bed.
 *
 * @platform.paper sleep: No public sleep call for a mannequin. The body is teleported onto the bed's head
 *     block, its gravity is switched off, the bed's block data is marked occupied, and the caller sets the
 *     lying pose. The client is not told which way the bed points, hence the arm swings. Tested headless; not seen.
 * @platform.neoforge sleep: The game's startSleeping(BlockPos) places the body, marks the bed and tells the
 *     client which way the bed points, so none of the above should be needed. stopSleeping undoes it. Untested.
 * @platform.both sleep-night-skip: A sleeping companion does not count towards skipping the night; the game
 *     counts players only. Read from code.
 */
final class Sleep {
    private static final int BED_SEARCH_RADIUS = 8;
    private static final int BED_SEARCH_HEIGHT = 2;
    private static final int TICKS_TO_WALK_THERE = 40;
    private static final double CLOSE_ENOUGH = 1.2;
    private static final int SECOND_SWING_AT = 7;
    /** How far above a bed block's base the game puts a sleeping player. */
    private static final double HEIGHT_ON_BED = 0.6875;

    /** Where to lie, and the head block of the bed if it is one. */
    private record Spot(Location lyingAt, Block bed) {
    }

    private final Consumer<String> say;
    private Spot spot;
    private boolean asleep;
    private int ticks;

    Sleep(Consumer<String> say) {
        this.say = say;
    }

    boolean isAsleep() {
        return asleep;
    }

    /** Call every tick the owner is in bed. {@code ownerBed} is the head block of that bed. */
    void tick(Mannequin body, FollowSteering steering, Block ownerBed) {
        ticks++;
        if (asleep) {
            stayPut(body);
            return;
        }
        if (spot == null) {
            spot = chooseSpot(body, ownerBed);
            ticks = 0;
            say.accept(spot.bed != null ? "going to an empty bed" : "going to lie down by its owner's bed");
        }
        boolean there = FollowSteering.horizontalDistance(body.getLocation(), spot.lyingAt) <= CLOSE_ENOUGH;
        if (there || ticks > TICKS_TO_WALK_THERE) {
            lieDown(body, steering);
        } else {
            steering.closeIn(spot.lyingAt, CLOSE_ENOUGH / 2.0);
        }
    }

    /** Gets up and gives the bed back. Safe to call when not asleep. */
    void wake(Mannequin body) {
        if (spot == null) {
            return;
        }
        if (spot.bed != null) {
            setOccupied(spot.bed, false);
        }
        // Also when not asleep: lying down that threw half way has already taken the gravity away.
        body.setGravity(true);
        if (asleep) {
            say.accept("woke up");
        }
        spot = null;
        asleep = false;
    }

    private void lieDown(Mannequin body, FollowSteering steering) {
        steering.stop();
        body.setVelocity(new Vector());
        body.setGravity(false);
        steering.putAt(spot.lyingAt);
        asleep = true;
        ticks = 0;
        stayPut(body);
        body.swingMainHand();
        say.accept(spot.bed != null ? "asleep in a bed" : "asleep on the floor");
    }

    private void stayPut(Mannequin body) {
        float yaw = spot.lyingAt.getYaw();
        body.setRotation(yaw, 0.0F);
        body.setBodyYaw(yaw);
        if (ticks == SECOND_SWING_AT) {
            body.swingMainHand();
        }
    }

    // ---- choosing where ----

    private static Spot chooseSpot(Mannequin body, Block ownerBed) {
        Block empty = nearestEmptyBed(body.getLocation(), ownerBed);
        if (empty != null) {
            setOccupied(empty, true);
            return new Spot(onBed(empty), empty);
        }
        return new Spot(onFloorBeside(body.getLocation(), ownerBed), null);
    }

    /** The head of the empty bed nearest {@code from}, within reach of the owner's bed; null if none. Package-private for its check. */
    static Block nearestEmptyBed(Location from, Block ownerBed) {
        Block nearest = null;
        double nearestDistance = Double.MAX_VALUE;
        for (int dx = -BED_SEARCH_RADIUS; dx <= BED_SEARCH_RADIUS; dx++) {
            for (int dy = -BED_SEARCH_HEIGHT; dy <= BED_SEARCH_HEIGHT; dy++) {
                for (int dz = -BED_SEARCH_RADIUS; dz <= BED_SEARCH_RADIUS; dz++) {
                    Block block = ownerBed.getRelative(dx, dy, dz);
                    double distance = centre(block).distanceSquared(from);
                    if (distance < nearestDistance && isEmptyBedHead(block) && !block.equals(ownerBed)) {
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
     * Beside the owner's bed and parallel to it, on whichever side has two clear floor blocks and is nearer.
     * If neither side is clear, or the owner is not in a bed block, it lies where it stands.
     */
    private static Location onFloorBeside(Location from, Block ownerBed) {
        // The owner's own bed, the block a real player lies in: a player's own chunk is kept loaded by the game's ticket
        // for that player (general knowledge, not tested here).
        if (!(ownerBed.getBlockData() instanceof Bed bed)) {
            return from;
        }
        BlockFace towardsHead = bed.getFacing();
        Block foot = ownerBed.getRelative(towardsHead.getOppositeFace());
        Location best = null;
        for (BlockFace side : sidesOf(towardsHead)) {
            Block byHead = ownerBed.getRelative(side);
            if (isClearFloor(byHead) && isClearFloor(foot.getRelative(side))
                    && (best == null || centre(byHead).distanceSquared(from) < best.distanceSquared(from))) {
                best = lying(byHead, 0.0, towardsHead);
            }
        }
        if (best != null) {
            return best;
        }
        Location here = from.clone();
        here.setYaw(lyingYaw(towardsHead));
        return here;
    }

    private static BlockFace[] sidesOf(BlockFace facing) {
        boolean alongZ = facing == BlockFace.NORTH || facing == BlockFace.SOUTH;
        return alongZ ? new BlockFace[] {BlockFace.EAST, BlockFace.WEST} : new BlockFace[] {BlockFace.NORTH, BlockFace.SOUTH};
    }

    /**
     * True for a block a body can lie in over solid ground. A block whose column is not loaded is no clear floor, and is
     * not read.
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
        // The bed is marked in the tick the guarded search found it, in a column it saw loaded. Giving it back writes
        // the bed, and so loads its chunk if that chunk was let go meanwhile (a bed within the search's reach of the
        // owner's bed): on purpose, because a bed left marked would be refused to a player. Not staged.
        if (head.getBlockData() instanceof Bed bed) {
            bed.setOccupied(occupied);
            head.setBlockData(bed, false);
        }
    }
}
