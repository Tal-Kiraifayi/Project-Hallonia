package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.Cell;
import java.util.List;
import org.bukkit.Material;
import org.bukkit.entity.Mannequin;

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
 * <p>The scene: the wall in the cell (1, 0) of the floor row; a body from the middle of (0, 0) to the middle of (1, 1),
 * a diagonal step that crosses the corner of the wall's column, where the post (0.25 to 0.75 of its column) overlaps
 * the body's box (0.3 each side of its middle) by 0.05 in each direction. The rule: the sweep's answer must equal what
 * the body can do. The sweep is asked, then a mannequin is walked the same way, and whether it came to the middle of
 * the end cell, and in how many ticks, is read. "Room" with the body stopped, and "refused" with the body across,
 * both fail, the text naming both answers and where the body stopped.
 */
final class RoomOverAWallInTheRowBelowCheck implements Check {
    /** Minecraft degrees: 0 is +Z, -90 is +X, so -45 is the diagonal towards +X and +Z. */
    private static final float FACING_DIAGONAL = -45.0F;
    /** How close to the middle of the end cell, along each axis, counts as having come to it. */
    private static final double ARRIVED_WITHIN = 0.05;

    private Mannequin mannequin;
    private boolean sweepGivesRoom;

    static List<Check> all() {
        return List.of(new RoomOverAWallInTheRowBelowCheck());
    }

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
        arena.blockWithoutUpdates(1, 0, 0, Material.COBBLESTONE_WALL.createBlockData());
        Cell end = new Cell((int) Math.floor(arena.x(1)), Arena.FLOOR_Y + 1, (int) Math.floor(arena.z(1)));
        sweepGivesRoom = new BlockTerrain(arena.world).hasRoomFrom(arena.x(0), arena.z(0), end, Arena.FLOOR_Y + 1);
        mannequin = arena.mannequin(0, 0);
    }

    @Override
    public Outcome tick(Arena arena, int tick) {
        mannequin.setRotation(FACING_DIAGONAL, 0.0F);
        Walker.step(mannequin, FACING_DIAGONAL, Walker.WALK_SPEED);
        if (isAcross(arena)) {
            return verdict(arena, true, tick);
        }
        return null;
    }

    @Override
    public Outcome onTimeout(Arena arena) {
        return verdict(arena, false, timeoutTicks());
    }

    private boolean isAcross(Arena arena) {
        return mannequin.getLocation().getX() >= arena.x(1) - ARRIVED_WITHIN
                && mannequin.getLocation().getZ() >= arena.z(1) - ARRIVED_WITHIN;
    }

    private Outcome verdict(Arena arena, boolean across, int ticks) {
        String detail = Checks.fmt("the sweep: %s; the body: %s after %d ticks, at (%.2f, %.2f) from the start cell's"
                        + " middle, the end cell's middle at (1.00, 1.00)",
                sweepGivesRoom ? "room" : "no room", across ? "came across" : "stopped",
                ticks, mannequin.getLocation().getX() - arena.x(0), mannequin.getLocation().getZ() - arena.z(0));
        return sweepGivesRoom == across ? Outcome.pass(detail) : Outcome.fail(detail);
    }
}
