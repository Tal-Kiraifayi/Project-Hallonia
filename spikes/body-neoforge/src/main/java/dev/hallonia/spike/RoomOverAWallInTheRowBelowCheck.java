package dev.hallonia.spike;

import dev.hallonia.spike.core.Cell;
import java.util.Locale;
import net.minecraft.world.entity.decoration.Mannequin;
import net.minecraft.world.level.block.Blocks;

/**
 * The room sweep ({@link LevelTerrain#hasRoomFrom}) answers what a body can do where a block in the row below the feet
 * is taller than one block (issue #471, the second gap of #237). The same id and the same scene on Paper; the heights
 * and the rule are written there.
 *
 * <p>The scene: a cobblestone wall, a lone post (placed without updates, so that it grows no arms), in the cell (1, 0)
 * of the floor row, 0.5 above the feet at {@code FLOOR_Y + 1} (its collision box is 1.5 high), less than the step
 * height of 0.6. The sweep from the middle of (0, 0) to the middle of (1, 1) crosses the corner of that column. A
 * mannequin is walked the same way, by the game's movement input, and the sweep's answer must equal whether it came
 * to the middle of the end cell.
 */
final class RoomOverAWallInTheRowBelowCheck implements Check {
    /** Minecraft degrees: 0 is +Z, -90 is +X, so -45 is the diagonal towards +X and +Z. */
    private static final float FACING_DIAGONAL = -45.0F;
    /** How close to the middle of the end cell, along each axis, counts as having come to it. */
    private static final double ARRIVED_WITHIN = 0.05;

    private Mannequin mannequin;
    private boolean sweepGivesRoom;

    @Override
    public String id() {
        return "terrain_room_over_a_wall_in_the_row_below";
    }

    @Override
    public String claim() {
        return "The way-finding's terrain answers a diagonal step past a wall standing in the row below the feet as"
                + " the body does: room if the body walks over the stub, no room if it is stopped";
    }

    @Override
    public int timeoutTicks() {
        return 80;
    }

    @Override
    public void start(Arena arena) {
        arena.blockWithoutUpdates(1, 0, 0, Blocks.COBBLESTONE_WALL.defaultBlockState());
        Cell end = new Cell((int) Math.floor(arena.x(1)), Arena.FLOOR_Y + 1, (int) Math.floor(arena.z(1)));
        sweepGivesRoom = new LevelTerrain(arena.level).hasRoomFrom(arena.x(0), arena.z(0), end, Arena.FLOOR_Y + 1);
        mannequin = arena.mannequin(0, 0, FACING_DIAGONAL);
    }

    @Override
    public Outcome tick(Arena arena, int tick) {
        mannequin.setYRot(FACING_DIAGONAL);
        mannequin.setYHeadRot(FACING_DIAGONAL);
        mannequin.setYBodyRot(FACING_DIAGONAL);
        Checks.Drive.INPUT.push(mannequin);
        if (mannequin.getX() >= arena.x(1) - ARRIVED_WITHIN && mannequin.getZ() >= arena.z(1) - ARRIVED_WITHIN) {
            return verdict(arena, true, tick);
        }
        return null;
    }

    @Override
    public Outcome onTimeout(Arena arena) {
        return verdict(arena, false, timeoutTicks());
    }

    private Outcome verdict(Arena arena, boolean across, int ticks) {
        String detail = String.format(Locale.ROOT, "the sweep: %s; the body: %s after %d ticks, at (%.2f, %.2f)"
                        + " from the"
                        + " start cell's middle, the end cell's middle at (1.00, 1.00)",
                sweepGivesRoom ? "room" : "no room", across ? "came across" : "stopped", ticks,
                mannequin.getX() - arena.x(0), mannequin.getZ() - arena.z(0));
        return sweepGivesRoom == across ? Outcome.pass(detail) : Outcome.fail(detail);
    }
}
