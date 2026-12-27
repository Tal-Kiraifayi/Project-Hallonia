package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.Cell;
import dev.hallonia.spike.core.WallWalk;
import java.util.ArrayList;
import java.util.List;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Mannequin;
import org.bukkit.util.BoundingBox;

/**
 * The room sweep ({@link BlockTerrain#hasRoomFrom}) answers what a body can do where a block in the row below the feet
 * is taller than one block (issue #471, the second gap of #237). The same id and the same scene on NeoForge.
 *
 * <p>The heights, read from the code and the game's rules: the feet stand at {@code FLOOR_Y + 1}, on the arena's floor
 * (the row below them, y = {@code FLOOR_Y}). A cobblestone wall there, a lone post (placed without updates, so that it
 * grows no arms), has a collision box 1.5 high, so its top is at {@code FLOOR_Y + 1.5}: 0.5 above the feet. The sweep
 * reads rows from the feet's row upward ({@code isClearBetween}, from {@code feet + TOUCHING}), so it does not read
 * that half block. The step height is 0.6 ({@code BlockTerrain.STEP_HEIGHT}, the game's), so the stub is lower than a
 * step.
 *
 * <p>The scene: the wall in the cell (1, 0) of the floor row; a body from the middle of (0, 0) to the middle of (2, 1).
 * The issue's own scene, a diagonal step of one cell, crosses the post's corner by only 0.05 each way, which a body can
 * slide past without stepping; the same slant over two cells is the same question with the post clearly in the way.
 * The body's box (0.3 each side) first meets the post's x 1.25 to 1.75, z 0.25 to 0.75 with its middle at x 0.95,
 * overlapping it by 0.325 along z there, and leaves it at x 1.6. At the column's middle, (1.5, 1.0), the box spans
 * x 1.2 to 1.8 and z 0.7 to 1.3: an overlap of 0.5 along x and 0.05 along z.
 * The rule: the sweep's answer must equal what
 * the body can do. The sweep is asked, then a mannequin is walked the same way, and whether it came to the middle of
 * the end cell, in how many ticks, and the highest its feet rose, is read. "Room" with the body stopped, and "no room"
 * with the body across, both fail, the text naming both answers and where the body stopped.
 *
 * <p>What the walk proves is decided by {@link WallWalk#decide}, from facts gathered here. "Came across" needs one
 * sample in which, in the same tick, the body is on the ground, its feet are at the stub's top (0.5 above where they
 * rest) and its footprint overlaps the post's collision box, read from the block; its tick and place are in the
 * detail. "Stopped" needs the body's age to go on, the body to come up to the post (its box within 0.02 of the post's)
 * and to stay there, driven and not moving, for 20 ticks. Anything else is "cannot stage": the wall not 1.5 high, the
 * body missing, off the start, off the floor (the floor's height read, not only the on-ground flag), came across
 * without standing on the post, never came up to it, or not held there. Feet above the step height: it jumped, and
 * fails.
 */
final class RoomOverAWallInTheRowBelowCheck implements Check {
    /** The slant: two cells along x, one along z. Minecraft degrees: 0 is +Z, -90 is +X. */
    private static final int END_DX = 2;
    private static final int END_DZ = 1;
    private static final float FACING = (float) -Math.toDegrees(Math.atan2(END_DX, END_DZ));
    /** How close to the middle of the end cell, along each axis, counts as having come to it. */
    private static final double ARRIVED_WITHIN = 0.05;
    private static final double WALL_TOP = 1.5;
    /** The top of the stub above the feet. */
    private static final double STUB_ABOVE_FEET = WALL_TOP - 1.0;
    private static final double HALF_WIDTH = 0.3;
    private static final double NOT_MOVING = 0.003;
    private static final double TOLERANCE = 0.05;
    private static final int SETTLE_TICKS = 20;

    private Mannequin mannequin;
    private Block wall;
    private final List<double[]> post = new ArrayList<>();
    private boolean sweepGivesRoom;
    private boolean walking;
    private double restY;
    private int ageAtStart;
    private int driven;
    private double highest;
    private double lastX;
    private double lastZ;
    private boolean cameUp;
    private int heldRun;
    private int heldMost;
    private String stoodAt;

    static List<Check> all() {
        return List.of(new RoomOverAWallInTheRowBelowCheck());
    }

    @Override
    public String id() {
        return "terrain_room_over_a_wall_in_the_row_below";
    }

    @Override
    public String claim() {
        return "The way-finding's terrain answers a slanted step across a wall standing in the row below the feet as"
                + " the body does: room if the body steps over the stub, no room if it is stopped";
    }

    @Override
    public int timeoutTicks() {
        return 120;
    }

    @Override
    public void start(Arena arena) {
        wall = arena.blockWithoutUpdates(1, 0, 0, Material.COBBLESTONE_WALL.createBlockData());
        Cell end = new Cell((int) Math.floor(arena.x(END_DX)), Arena.FLOOR_Y + 1, (int) Math.floor(arena.z(END_DZ)));
        sweepGivesRoom = new BlockTerrain(arena.world).hasRoomFrom(arena.x(0), arena.z(0), end, Arena.FLOOR_Y + 1);
        mannequin = arena.mannequin(0, 0);
    }

    @Override
    public Outcome tick(Arena arena, int tick) {
        if (!walking) {
            String problem = stagingProblem(arena);
            if (problem != null) {
                return tick > SETTLE_TICKS ? Outcome.fail("cannot stage: " + problem) : null;
            }
            walking = true;
            restY = mannequin.getLocation().getY();
            ageAtStart = mannequin.getTicksLived();
            lastX = mannequin.getLocation().getX();
            lastZ = mannequin.getLocation().getZ();
        }
        boolean across = isAcross(arena);
        sample(arena, tick, across);
        if (across) {
            return verdict(arena, true, tick);
        }
        mannequin.setRotation(FACING, 0.0F);
        Walker.step(mannequin, FACING, Walker.WALK_SPEED);
        driven++;
        return null;
    }

    @Override
    public Outcome onTimeout(Arena arena) {
        return walking ? verdict(arena, false, timeoutTicks()) : Outcome.fail("cannot stage: " + stagingProblem(arena));
    }

    /** What is wrong with the scene before the walk, or null. */
    private String stagingProblem(Arena arena) {
        post.clear();
        double height = 0.0;
        for (BoundingBox box : wall.getCollisionShape().getBoundingBoxes()) {
            height = Math.max(height, box.getMaxY());
            post.add(new double[] {wall.getX() + box.getMinX(), wall.getZ() + box.getMinZ(),
                wall.getX() + box.getMaxX(), wall.getZ() + box.getMaxZ()});
        }
        if (wall.getType() != Material.COBBLESTONE_WALL || Math.abs(height - WALL_TOP) > 1.0E-6) {
            return Checks.fmt("the wall is %s, its collision %.4f high, not 1.5", wall.getType(), height);
        }
        if (mannequin == null || !mannequin.isValid()) {
            return "the body is not there";
        }
        if (Math.abs(mannequin.getLocation().getX() - arena.x(0)) > TOLERANCE
                || Math.abs(mannequin.getLocation().getZ() - arena.z(0)) > TOLERANCE) {
            return "the body is not at the start";
        }
        Block floor = arena.world.getBlockAt((int) Math.floor(arena.x(0)), Arena.FLOOR_Y, (int) Math.floor(arena.z(0)));
        double floorTop = Arena.FLOOR_Y;
        for (BoundingBox box : floor.getCollisionShape().getBoundingBoxes()) {
            floorTop = Math.max(floorTop, Arena.FLOOR_Y + box.getMaxY());
        }
        if (Math.abs(mannequin.getLocation().getY() - floorTop) > 0.01) {
            return Checks.fmt("the body's feet are at %.3f, the floor's top at %.3f", mannequin.getLocation().getY(),
                    floorTop);
        }
        return mannequin.isOnGround() ? null : "the body is not on the floor";
    }

    /** One look at the body: its rise, whether it stands on the post, whether it is held at it. */
    private void sample(Arena arena, int tick, boolean across) {
        double x = mannequin.getLocation().getX();
        double z = mannequin.getLocation().getZ();
        double rise = mannequin.getLocation().getY() - restY;
        highest = Math.max(highest, rise);
        double over = -Double.MAX_VALUE;
        for (double[] box : post) {
            over = Math.max(over, WallWalk.overlap(x, z, HALF_WIDTH, box[0], box[1], box[2], box[3]));
        }
        if (stoodAt == null && mannequin.isOnGround() && WallWalk.isAtTheTop(rise, STUB_ABOVE_FEET) && over > 1.0E-6) {
            stoodAt = Checks.fmt("tick %d at (%.2f, %.2f), %.3f up", tick, x - arena.x(0), z - arena.z(0), rise);
        }
        boolean near = over >= -WallWalk.NEAR;
        cameUp |= near;
        boolean held = !across && driven > 0 && near && Math.abs(x - lastX) + Math.abs(z - lastZ) < NOT_MOVING;
        heldRun = held ? heldRun + 1 : 0;
        heldMost = Math.max(heldMost, heldRun);
        lastX = x;
        lastZ = z;
    }

    private boolean isAcross(Arena arena) {
        return mannequin.getLocation().getX() >= arena.x(END_DX) - ARRIVED_WITHIN
                && mannequin.getLocation().getZ() >= arena.z(END_DZ) - ARRIVED_WITHIN;
    }

    private Outcome verdict(Arena arena, boolean across, int ticks) {
        String detail = Checks.fmt("the sweep: %s; the body: %s after %d ticks, at (%.2f, %.2f) from the start cell's"
                        + " middle, the end cell's middle at (%d.00, %d.00); the feet rose at most %.3f (the stub's top"
                        + " %.1f, the step %.1f); stood on the post: %s; its age went on by %d of %d driven ticks;"
                        + " held at the post for %d ticks at most",
                sweepGivesRoom ? "room" : "no room", across ? "came across" : "stopped", ticks,
                mannequin.getLocation().getX() - arena.x(0), mannequin.getLocation().getZ() - arena.z(0), END_DX,
                END_DZ, highest, STUB_ABOVE_FEET, WallWalk.STEP_HEIGHT, stoodAt == null ? "never" : stoodAt,
                mannequin.getTicksLived() - ageAtStart, driven, heldMost);
        boolean aged = mannequin.getTicksLived() - ageAtStart >= driven / 2;
        WallWalk.Decision decision = WallWalk.decide(sweepGivesRoom,
                new WallWalk.Facts(across, stoodAt != null, highest, aged, cameUp, heldMost));
        return switch (decision.kind()) {
            case PASS -> Outcome.pass(detail);
            case FAIL -> Outcome.fail((decision.why().isEmpty() ? "" : decision.why() + ": ") + detail);
            case CANNOT_STAGE -> Outcome.fail("cannot stage: " + decision.why() + ": " + detail);
        };
    }
}
