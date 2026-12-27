package dev.hallonia.spike;

import dev.hallonia.spike.core.Cell;
import dev.hallonia.spike.core.WallWalk;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.decoration.Mannequin;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * The room sweep ({@link LevelTerrain#hasRoomFrom}) answers what a body can do where a block in the row below the feet
 * is taller than one block (issue #471, the second gap of #237). The same id and the same scene on Paper;
 * the heights and the rule are written there.
 *
 * <p>The heights, read from the code and the game's rules: the feet stand at {@code FLOOR_Y + 1}, on the arena's floor
 * (the row below them, y = {@code FLOOR_Y}). A cobblestone wall there, a lone post (placed without updates, so that it
 * grows no arms), has a collision box 1.5 high, so its top is at {@code FLOOR_Y + 1.5}: 0.5 above the feet. The sweep
 * reads rows from the feet's row upward ({@code isClearBetween}, from {@code feet + TOUCHING}), so it does not read
 * that half block. The step height is 0.6 ({@code LevelTerrain.STEP_HEIGHT}, the game's), so the stub is lower than a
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
 * <p>The check asks for one outcome, and passes only on it: the sweep says "room", the body stood on the post in one
 * tick in which it was on the ground, its feet at the stub's top (0.5 above where they rest) and its footprint over
 * the post's collision box (read from the block; the tick and place are in the detail), and it came across (at least
 * 1.95 along x and 0.95 along z from the start), never rising above the step limit (0.6 and a tolerance, 0.65).
 * Everything else fails, the detail saying which it was: the sweep says no room, the body jumped, it never stood on
 * the post, or it did not come across (where it stood, how far its age went on, whether it touched the post). There is
 * no pass for a stopped body: if one is ever stopped here, the check fails and the sweep's answer has to be decided
 * anew. A wall not 1.5 high, a body missing, off the start or off the floor's height (read, not only the on-ground
 * flag) fail as "cannot stage". The judgement is {@link WallWalk#failures}.
 */
final class RoomOverAWallInTheRowBelowCheck implements Check {
    /** The slant: two cells along x, one along z. Minecraft degrees: 0 is +Z, -90 is +X. */
    private static final int END_DX = 2;
    private static final int END_DZ = 1;
    private static final float FACING = (float) -Math.toDegrees(Math.atan2(END_DX, END_DZ));
    /** Arrival: at least 1.95 along x and 0.95 along z from the start: within 0.05 of the end cell's middle. */
    private static final double ARRIVED_WITHIN = 0.05;
    private static final double WALL_TOP = 1.5;
    /** The top of the stub above the feet. */
    private static final double STUB_ABOVE_FEET = WALL_TOP - 1.0;
    private static final double HALF_WIDTH = 0.3;
    private static final double TOLERANCE = 0.05;
    private static final int SETTLE_TICKS = 20;

    private Mannequin mannequin;
    private BlockPos wallAt;
    private final List<double[]> post = new ArrayList<>();
    private boolean sweepGivesRoom;
    private boolean walking;
    private double restY;
    private int ageAtStart;
    private int driven;
    private double highest;
    private boolean touched;
    private String stoodAt;

    @Override
    public String id() {
        return "terrain_room_over_a_wall_in_the_row_below";
    }

    @Override
    public String claim() {
        return "The way-finding's terrain gives room across a wall standing in the row below the feet, and a body steps"
                + " over the stub; a body ever stopped there fails the check";
    }

    @Override
    public int timeoutTicks() {
        return 120;
    }

    @Override
    public void start(Arena arena) {
        wallAt = arena.blockWithoutUpdates(1, 0, 0, Blocks.COBBLESTONE_WALL.defaultBlockState());
        Cell end = new Cell((int) Math.floor(arena.x(END_DX)), Arena.FLOOR_Y + 1, (int) Math.floor(arena.z(END_DZ)));
        sweepGivesRoom = new LevelTerrain(arena.level).hasRoomFrom(arena.x(0), arena.z(0), end, Arena.FLOOR_Y + 1);
        mannequin = arena.mannequin(0, 0, FACING);
    }

    @Override
    public Outcome tick(Arena arena, int tick) {
        if (!walking) {
            String problem = stagingProblem(arena);
            if (problem != null) {
                return tick > SETTLE_TICKS ? Outcome.fail("cannot stage: " + problem) : null;
            }
            walking = true;
            restY = mannequin.getY();
            ageAtStart = mannequin.tickCount;
        }
        boolean across = isAcross(arena);
        sample(arena, tick);
        if (across) {
            return verdict(arena, true, tick);
        }
        mannequin.setYRot(FACING);
        mannequin.setYHeadRot(FACING);
        mannequin.setYBodyRot(FACING);
        Checks.Drive.INPUT.push(mannequin);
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
        BlockState state = arena.level.getBlockState(wallAt);
        VoxelShape shape = state.getCollisionShape(arena.level, wallAt);
        double height = 0.0;
        for (AABB box : shape.toAabbs()) {
            height = Math.max(height, box.maxY);
            post.add(new double[] {wallAt.getX() + box.minX, wallAt.getZ() + box.minZ,
                wallAt.getX() + box.maxX, wallAt.getZ() + box.maxZ});
        }
        if (!state.is(Blocks.COBBLESTONE_WALL) || Math.abs(height - WALL_TOP) > 1.0E-6) {
            return fmt("the wall is %s, its collision %.4f high, not 1.5", state.getBlock(), height);
        }
        if (mannequin == null || !mannequin.isAlive()) {
            return "the body is not there";
        }
        if (Math.abs(mannequin.getX() - arena.x(0)) > TOLERANCE
                || Math.abs(mannequin.getZ() - arena.z(0)) > TOLERANCE) {
            return "the body is not at the start";
        }
        BlockPos under = arena.pos(0, 0, 0);
        double floorTop = Arena.FLOOR_Y + arena.level.getBlockState(under).getCollisionShape(arena.level, under)
                .max(Direction.Axis.Y);
        if (Math.abs(mannequin.getY() - floorTop) > 0.01) {
            return fmt("the body's feet are at %.3f, the floor's top at %.3f", mannequin.getY(), floorTop);
        }
        return mannequin.onGround() ? null : "the body is not on the floor";
    }

    /** One look at the body: its rise, whether it stands on the post, whether it touched it. */
    private void sample(Arena arena, int tick) {
        double x = mannequin.getX();
        double z = mannequin.getZ();
        double rise = mannequin.getY() - restY;
        highest = Math.max(highest, rise);
        double over = -Double.MAX_VALUE;
        for (double[] box : post) {
            over = Math.max(over, WallWalk.overlap(x, z, HALF_WIDTH, box[0], box[1], box[2], box[3]));
        }
        if (stoodAt == null && mannequin.onGround() && WallWalk.isAtTheTop(rise, STUB_ABOVE_FEET) && over > 1.0E-6) {
            stoodAt = fmt("tick %d at (%.2f, %.2f), %.3f up", tick, x - arena.x(0), z - arena.z(0), rise);
        }
        touched |= over >= -WallWalk.NEAR;
    }

    private boolean isAcross(Arena arena) {
        return mannequin.getX() >= arena.x(END_DX) - ARRIVED_WITHIN
                && mannequin.getZ() >= arena.z(END_DZ) - ARRIVED_WITHIN;
    }

    private Outcome verdict(Arena arena, boolean across, int ticks) {
        List<String> failed = WallWalk.failures(sweepGivesRoom, stoodAt != null, across, highest);
        String detail = fmt("the sweep: %s; the body: %s after %d ticks, at (%.2f, %.2f) from the start cell's"
                        + " middle, the end cell's middle at (%d.00, %d.00); the feet rose at most %.3f (the stub's"
                        + " top %.1f, the step %.1f); stood on the post: %s; touched the post: %s; its age went on by"
                        + " %d of %d driven ticks",
                sweepGivesRoom ? "room" : "no room", across ? "came across" : "stopped", ticks,
                mannequin.getX() - arena.x(0), mannequin.getZ() - arena.z(0), END_DX, END_DZ, highest, STUB_ABOVE_FEET,
                WallWalk.STEP_HEIGHT, stoodAt == null ? "never" : stoodAt, touched ? "yes" : "no",
                mannequin.tickCount - ageAtStart, driven);
        return failed.isEmpty() ? Outcome.pass(detail) : Outcome.fail(String.join(", ", failed) + ": " + detail);
    }
}
