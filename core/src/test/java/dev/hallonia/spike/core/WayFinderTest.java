package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * Expectations from the rules in {@link Steps} and {@link WayFinder}: up a jump of at most 1.125, down at most
 * 3, no cutting corners, no cell beyond 32 blocks, at most 2,000 cells looked beyond. The worlds are
 * {@link BlockWorld}s: a floor at height 0, so a body stands in cells at height 1.
 */
class WayFinderTest {
    private static final Cell START = new Cell(0, 1, 0);

    /** Exactly the one cell whose middle is this point's. */
    private static Destination cell(int x, int y, int z) {
        return Destination.near(x + 0.5, y, z + 0.5, 0.0, 0);
    }

    /**
     * The search with its memory and without it must give the same route and look at the same cells: every world
     * of this class is also a check that no remembered answer is wrong.
     */
    private static Route findChecked(Terrain world, Cell start, Destination destination) {
        return findChecked(world, start, destination, Set.of());
    }

    private static Route findChecked(Terrain world, Cell start, Destination destination, Set<Step> leftOut) {
        Route plain = WayFinder.findWithoutMemory(world, start, destination, leftOut);
        Route remembered = WayFinder.find(world, start, destination, leftOut);
        assertEquals(plain, remembered);
        return remembered;
    }

    private static double length(Cell start, List<Cell> steps) {
        double length = 0.0;
        Cell from = start;
        for (Cell step : steps) {
            length += from.distanceTo(step);
            from = step;
        }
        return length;
    }

    @Test
    void aStraightLineOnFlatGround() {
        BlockWorld world = new BlockWorld().floor(-2, -2, 12, 2);
        Route route = findChecked(world, START, cell(10, 1, 0));
        List<Cell> expected = new ArrayList<>();
        for (int x = 1; x <= 10; x++) {
            expected.add(new Cell(x, 1, 0));
        }
        assertEquals(Route.Outcome.FOUND, route.outcome());
        assertEquals(expected, route.steps());
    }

    @Test
    void roundAWallByItsEndWithoutCuttingItsCorners() {
        BlockWorld world = new BlockWorld().floor(-2, -6, 12, 6).wall(5, -3, 5, 3);
        Route route = findChecked(world, START, cell(10, 1, 0));
        assertTrue(route.isFound());
        assertEquals(10, route.steps().size());
        assertEquals(8 * Math.sqrt(2.0) + 2.0, length(START, route.steps()), 1e-9);
        assertTrue(route.steps().contains(new Cell(5, 1, 4)) || route.steps().contains(new Cell(5, 1, -4)));
        assertTrue(route.steps().stream().noneMatch(step -> step.x() == 5 && Math.abs(step.z()) <= 3));
    }

    @Test
    void upAStepOfOneBlock() {
        BlockWorld world = new BlockWorld().floor(0, -1, 10, 1).fill(5, 1, -1, 10, 1, 1);
        Route route = findChecked(world, START, cell(8, 2, 0));
        assertEquals(List.of(new Cell(1, 1, 0), new Cell(2, 1, 0), new Cell(3, 1, 0), new Cell(4, 1, 0),
                new Cell(5, 2, 0), new Cell(6, 2, 0), new Cell(7, 2, 0), new Cell(8, 2, 0)), route.steps());
    }

    @Test
    void notUpAStepOfTwoBlocks() {
        BlockWorld world = new BlockWorld().floor(0, -1, 10, 1).fill(5, 1, -1, 10, 2, 1);
        Route route = findChecked(world, START, cell(8, 3, 0));
        assertEquals(Route.Outcome.NO_ROUTE, route.outcome());
        assertTrue(route.steps().isEmpty());
    }

    @Test
    void notOntoAFenceWhichIsTallerThanAJump() {
        BlockWorld world = new BlockWorld().floor(0, 0, 10, 0).block(5, 1, 0, BlockWorld.FENCE);
        assertEquals(Route.Outcome.NO_ROUTE, findChecked(world, START, cell(8, 1, 0)).outcome());
    }

    @Test
    void overAFullBlockWhichAJumpClears() {
        BlockWorld world = new BlockWorld().floor(0, 0, 10, 0).solid(5, 1, 0);
        Route route = findChecked(world, START, cell(8, 1, 0));
        assertTrue(route.steps().contains(new Cell(5, 2, 0)));
        assertEquals(new Cell(6, 1, 0), route.steps().get(5));
    }

    @Test
    void noJumpUnderALowCeiling() {
        BlockWorld world = new BlockWorld().floor(0, 0, 10, 0).fill(5, 1, 0, 10, 1, 0).solid(4, 3, 0);
        assertEquals(Route.Outcome.NO_ROUTE, findChecked(world, START, cell(8, 2, 0)).outcome());
    }

    @Test
    void downADropOfThree() {
        BlockWorld world = new BlockWorld().fill(0, 0, -1, 4, 3, 1).floor(5, -1, 10, 1);
        Route route = findChecked(world, new Cell(0, 4, 0), cell(8, 1, 0));
        assertTrue(route.isFound());
        assertEquals(new Cell(5, 1, 0), route.steps().get(4));
    }

    @Test
    void notDownADropOfFour() {
        BlockWorld world = new BlockWorld().fill(0, 0, -1, 4, 4, 1).floor(5, -1, 10, 1);
        assertEquals(Route.Outcome.NO_ROUTE, findChecked(world, new Cell(0, 5, 0), cell(8, 1, 0)).outcome());
    }

    @Test
    void noCuttingACornerWhenOneSideIsBlocked() {
        BlockWorld world = new BlockWorld().floor(-3, -3, 3, 3).wall(1, 0, 1, 0);
        Route route = findChecked(world, START, cell(1, 1, 1));
        assertEquals(List.of(new Cell(0, 1, 1), new Cell(1, 1, 1)), route.steps());
    }

    @Test
    void aDiagonalWhenBothSidesAreOpen() {
        BlockWorld world = new BlockWorld().floor(-3, -3, 3, 3);
        assertEquals(List.of(new Cell(1, 1, 1)), findChecked(world, START, cell(1, 1, 1)).steps());
    }

    @Test
    void aDestinationWalledInCannotBeReached() {
        BlockWorld world = new BlockWorld().floor(-5, -5, 5, 5).wall(2, -1, 4, 1);
        world.remove(3, 1, 0).remove(3, 2, 0);
        Route route = findChecked(world, START, cell(3, 1, 0));
        assertEquals(Route.Outcome.NO_ROUTE, route.outcome());
        assertTrue(route.steps().isEmpty());
    }

    @Test
    void aSearchStopsAtItsBudgetAndHandsOverNothing() {
        BlockWorld world = new BlockWorld().floor(-40, -40, 40, 40).wall(19, -1, 21, 1);
        world.remove(20, 1, 0).remove(20, 2, 0);
        Route route = findChecked(world, START, cell(20, 1, 0));
        assertEquals(Route.Outcome.OUT_OF_BUDGET, route.outcome());
        assertEquals(WayFinder.MOST_EXPANDED, route.expanded());
        assertTrue(route.steps().isEmpty());
    }

    @Test
    void noCellFurtherThanThirtyTwoBlocksIsLookedAt() {
        BlockWorld world = new BlockWorld().floor(0, 0, 50, 0);
        Route route = findChecked(world, START, cell(40, 1, 0));
        assertEquals(Route.Outcome.TOWARDS, route.outcome());
        Cell end = route.steps().get(route.steps().size() - 1);
        assertTrue(end.x() >= WayFinder.FURTHEST - WayFinder.NEAR_ENOUGH && end.x() <= WayFinder.FURTHEST, end.toString());
        assertTrue(route.expanded() <= WayFinder.FURTHEST + 1);
    }

    /** Open ground, a leader 60 blocks off: one leg to the edge of reach, then from its end the rest of the way. */
    @Test
    void aLeaderSixtyBlocksOffIsApproachedLegByLeg() {
        BlockWorld world = new BlockWorld().floor(-2, -3, 70, 3);
        Destination leader = Destination.near(60.5, 1.0, 0.5, 2.5, 1);
        Route first = findChecked(world, START, leader);
        assertEquals(Route.Outcome.TOWARDS, first.outcome());
        assertFalse(first.isFound());
        assertTrue(first.getsNearer());
        Cell end = first.steps().get(first.steps().size() - 1);
        assertTrue(end.x() >= WayFinder.FURTHEST - 1, end.toString());
        assertTrue(first.expanded() < 100, "looked at " + first.expanded());
        Route second = findChecked(world, end, leader);
        assertTrue(second.isFound(), second.outcome().toString());
        Cell last = second.steps().get(second.steps().size() - 1);
        assertTrue(leader.isReachedAt(last));
    }

    /**
     * A stair one block up for each block across, its leader 30 blocks across and 30 up: 27.5 across from the circle
     * round them, but every cell near them more than 40 blocks from the start, beyond reach. It goes up the stair, leg
     * by leg, and never waits as if there were no way.
     */
    @Test
    void aLeaderHighUpAStairBeyondReachIsApproachedUpTheStair() {
        BlockWorld world = new BlockWorld();
        for (int k = 0; k <= 34; k++) {
            world.solid(k, k, 0);
        }
        Destination leader = Destination.near(30.5, 31.0, 0.5, 2.5, 1);
        Route first = findChecked(world, START, leader);
        assertEquals(Route.Outcome.TOWARDS, first.outcome());
        assertTrue(first.getsNearer());
        Cell end = first.steps().get(first.steps().size() - 1);
        assertEquals(end.x() + 1, end.y(), end.toString());
        assertTrue(START.distanceTo(end) <= WayFinder.FURTHEST, end.toString());
        assertTrue(end.x() >= 20, end.toString());
        Route second = findChecked(world, end, leader);
        assertTrue(second.isFound(), second.outcome().toString());
    }

    @Test
    void aLeaderBeyondAWallWithAGapInsideReachIsReached() {
        BlockWorld world = new BlockWorld().floor(-2, -12, 30, 12).wall(10, -12, 10, 12);
        world.remove(10, 1, 8).remove(10, 2, 8);
        Route route = findChecked(world, START, Destination.near(20.5, 1.0, 0.5, 2.5, 1));
        assertTrue(route.isFound());
        assertTrue(route.steps().contains(new Cell(10, 1, 8)));
    }

    @Test
    void aRouteTowardsIsNeverReportedAsFound() {
        BlockWorld world = new BlockWorld().floor(-2, -2, 50, 2);
        Route route = findChecked(world, START, cell(45, 1, 0));
        assertEquals(Route.Outcome.TOWARDS, route.outcome());
        assertFalse(route.isFound());
        assertFalse(route.steps().isEmpty());
    }

    @Test
    void walledInWithALeaderBeyondReachItCannotGetNearer() {
        BlockWorld world = new BlockWorld().floor(-5, -5, 5, 5).wall(-1, -1, 1, -1).wall(-1, 1, 1, 1).wall(-1, 0, -1, 0)
                .wall(1, 0, 1, 0);
        Route route = findChecked(world, START, cell(60, 1, 0));
        assertEquals(Route.Outcome.TOWARDS, route.outcome());
        assertFalse(route.getsNearer());
        assertTrue(route.steps().isEmpty());
    }

    @Test
    void aRouteTowardsMayCarrySteps() {
        assertTrue(new Route(Route.Outcome.TOWARDS, List.of(START), 1).getsNearer());
        assertFalse(new Route(Route.Outcome.TOWARDS, List.of(), 1).getsNearer());
        assertFalse(new Route(Route.Outcome.FOUND, List.of(START), 1).getsNearer());
    }

    @Test
    void aDestinationThirtyTwoBlocksAwayIsStillReached() {
        BlockWorld world = new BlockWorld().floor(0, 0, 50, 0);
        assertEquals(32, findChecked(world, START, cell(32, 1, 0)).steps().size());
    }

    @Test
    void aStartThatIsAlreadyThereIsARouteOfNoSteps() {
        BlockWorld world = new BlockWorld().floor(-1, -1, 1, 1);
        Route route = findChecked(world, START, cell(0, 1, 0));
        assertTrue(route.isFound());
        assertTrue(route.steps().isEmpty());
    }

    @Test
    void theSameWorldGivesTheSameRoute() {
        BlockWorld world = new BlockWorld().floor(-2, -6, 12, 6).wall(5, -3, 5, 3);
        assertEquals(findChecked(world, START, cell(10, 1, 0)), findChecked(world, START, cell(10, 1, 0)));
    }

    /**
     * A low wall of upright boards along x = 5, from z -4 to 4, with a gap at z 2: the route goes through the gap,
     * and no step of it crosses a board or cuts past a board's end.
     */
    @Test
    void roundAWallOfBoardsByItsGap() {
        BlockWorld world = new BlockWorld().floor(-2, -6, 12, 6).boards(5, -4, 5, 1, 1, 1, 0).boards(5, 3, 5, 4, 1, 1, 0);
        Route route = findChecked(world, START, cell(10, 1, 0));
        assertTrue(route.isFound());
        assertTrue(route.steps().contains(new Cell(5, 1, 2)) && route.steps().contains(new Cell(6, 1, 2)), route.steps().toString());
        Cell from = START;
        for (Cell step : route.steps()) {
            assertTrue(world.hasRoomAcross(from.x(), from.z(), step.x() - from.x(), step.z() - from.z(), 1.0), from + " to " + step);
            from = step;
        }
    }

    @Test
    void aStepLeftOutIsNotTaken() {
        BlockWorld world = new BlockWorld().floor(-2, -2, 12, 2);
        Step leftOut = new Step(new Cell(4, 1, 0), new Cell(5, 1, 0));
        Route route = findChecked(world, START, cell(10, 1, 0), Set.of(leftOut));
        assertTrue(route.isFound());
        assertEquals(8.0 + 2.0 * Math.sqrt(2.0), length(START, route.steps()), 1e-9);
        Cell from = START;
        for (Cell step : route.steps()) {
            assertFalse(new Step(from, step).equals(leftOut));
            from = step;
        }
    }

    @Test
    void withItsOnlyStepLeftOutThereIsNoRoute() {
        BlockWorld world = new BlockWorld().floor(0, 0, 10, 0);
        Route route = findChecked(world, START, cell(8, 1, 0), Set.of(new Step(new Cell(3, 1, 0), new Cell(4, 1, 0))));
        assertEquals(Route.Outcome.NO_ROUTE, route.outcome());
    }

    @Test
    void aRouteThatWasNotFoundCannotCarrySteps() {
        assertThrowsIllegalArgument(() -> new Route(Route.Outcome.NO_ROUTE, List.of(START), 1));
        assertThrowsIllegalArgument(() -> new Route(Route.Outcome.OUT_OF_BUDGET, List.of(START), 1));
        assertFalse(new Route(Route.Outcome.NO_ROUTE, List.of(), 1).isFound());
    }

    /**
     * The layout of the NeoForge spike's server check {@code core_way_finder_finds_a_route}, in its arena's offsets
     * from the centre (floor at height 0): the stone floor 31 long and 13 wide with its roof, nothing beyond its edge,
     * and a wall three wide and two high across the line along its edge row, so the wall is closed at that end by the
     * edge and open at the other. That check expects a found route of exactly this test's count of steps; if the two
     * ever differ, the server's blocks are not read as this fake reads them.
     *
     * <p>The count tells the ways apart: 2 straight through the wall (a terrain that sees no wall), 4 round the
     * closed end over the edge (one that sees no floor), 8 round the open end: three steps out to the open end,
     * two across it and three back, since no corner of the wall may be cut.
     */
    @Test
    void roundTheOpenEndOfAWallInTheNeoForgeCheckArena() {
        BlockWorld arena = new BlockWorld().floor(-15, -6, 15, 6).fill(-15, 5, -6, 15, 5, 6).wall(0, -6, 0, -4);
        Route route = findChecked(arena, new Cell(-1, 1, -6), cell(1, 1, -6));
        assertEquals(Route.Outcome.FOUND, route.outcome());
        assertEquals(8, route.steps().size());
        assertTrue(route.steps().contains(new Cell(0, 1, -3)));
    }

    /** The same start and goal, then the opposite direction, over a world with a rise and boards: both agree. */
    @Test
    void theSameWayInTheOppositeDirectionAgreesWithAndWithoutMemory() {
        BlockWorld world = new BlockWorld().floor(-2, -6, 12, 6).fill(5, 1, -6, 6, 1, 6).boards(8, -4, 8, 1, 1, 1, 0);
        Route there = findChecked(world, START, cell(10, 1, 0));
        Route back = findChecked(world, new Cell(10, 1, 0), cell(0, 1, 0));
        assertTrue(there.isFound() && back.isFound());
    }

    private static void assertThrowsIllegalArgument(Runnable action) {
        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class, action::run);
    }
}
