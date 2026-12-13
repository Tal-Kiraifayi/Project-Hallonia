package dev.hallonia.spike;

import dev.hallonia.spike.core.Cell;
import dev.hallonia.spike.core.Destination;
import dev.hallonia.spike.core.Route;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;

/**
 * The mod calls the shared core (docs/shared-core-story.md, section 5, criterion 4): the core's way-finding, asked
 * through {@link CoreRoute} over the server's own blocks, finds the way round a wall.
 *
 * <p>The scene: a stone wall three wide and two high across the arena's edge row, so the edge closes it at that end
 * and it is open at the other; the route is asked from the cell just before the wall to the cell just after it, on
 * that row. The count expected, 8, is the core's own answer for the same layout over a fake terrain, its unit test
 * {@code WayFinderTest.roundTheOpenEndOfAWallInTheNeoForgeCheckArena}, which also says why: 2 would be straight
 * through the wall, 4 round the closed end over the edge where there is no floor, 8 round the open end.
 *
 * <p>The check does not load the chunk: the harness holds the arena's chunks loaded from the first tick, and the
 * terrain never loads one. If the chunk is not loaded, the check fails and says so.
 */
final class CoreRouteCheck implements Check {
    /** The core's count for this layout: {@code WayFinderTest.roundTheOpenEndOfAWallInTheNeoForgeCheckArena}. */
    static final int EXPECTED_STEPS = 8;
    private static final int EDGE_ROW = -Arena.HALF_WIDTH;

    @Override
    public String id() {
        return "core_way_finder_finds_a_route";
    }

    @Override
    public String claim() {
        return "The shared core's way-finding, asked over the server's own blocks, finds the way round a wall: "
                + EXPECTED_STEPS + " steps, as the core's unit test of the same layout says";
    }

    @Override
    public int timeoutTicks() {
        return 20;
    }

    @Override
    public void start(Arena arena) {
        for (int dz = EDGE_ROW; dz <= EDGE_ROW + 2; dz++) {
            for (int dy = 1; dy <= 2; dy++) {
                arena.block(0, dy, dz, Blocks.STONE.defaultBlockState());
            }
        }
    }

    @Override
    public Outcome tick(Arena arena, int tick) {
        Cell start = cell(arena, -1);
        Cell end = cell(arena, 1);
        if (!arena.level.isLoaded(new BlockPos(start.x(), start.y(), start.z()))
                || !arena.level.isLoaded(new BlockPos(end.x(), end.y(), end.z()))) {
            return Outcome.fail("the arena's chunk is not loaded, so its ground cannot be asked");
        }
        Destination there = Destination.near(end.middleX(), end.y(), end.middleZ(), 0.0, 0);
        Route route = CoreRoute.find(arena.level, start, there);
        String detail = route.outcome() + " in " + route.steps().size() + " steps, looked at " + route.expanded()
                + " cells; the core from " + CoreRoute.coreSource();
        return route.outcome() == Route.Outcome.FOUND && route.steps().size() == EXPECTED_STEPS
                ? Outcome.pass(detail)
                : Outcome.fail(detail + "; expected FOUND in " + EXPECTED_STEPS + " steps");
    }

    private static Cell cell(Arena arena, int dx) {
        return new Cell((int) Math.floor(arena.x(dx)), Arena.FLOOR_Y + 1, (int) Math.floor(arena.z(EDGE_ROW)));
    }
}
