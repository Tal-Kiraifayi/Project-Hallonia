package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Random;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * {@link WayFinder#findUnlessShutIn} against {@link WayFinder#find}: the same way whenever there is one, and no way after
 * far fewer cells when the goal is shut in. Each pair of counts is the cells looked beyond without the look from the
 * goal's side and with it: 384 from the start before it begins, then at most 150 from the goal's side.
 *
 * <p>A test that says "catches" names the broken copy that would make it fail.
 */
class ShutInGoalTest {
    private static final Cell START = new Cell(0, 1, 0);

    /** Exactly the one cell whose middle is this point's. */
    private static Destination cell(int x, int y, int z) {
        return Destination.near(x + 0.5, y, z + 0.5, 0.0, 0);
    }

    /** As following searches for a leader in this cell. */
    private static Destination leaderIn(int x, int y, int z) {
        return Destination.near(x + 0.5, y, z + 0.5, 2.5, 1);
    }

    private static BlockWorld field() {
        return new BlockWorld().floor(-30, -30, 30, 30);
    }

    private static void assertShutIn(int before, int after, Terrain world, Cell start, Destination goal, Set<Step> leftOut) {
        Route all = WayFinder.find(world, start, goal, leftOut);
        Route early = WayFinder.findUnlessShutIn(world, start, goal, leftOut);
        assertFalse(all.isFound());
        assertEquals(before, all.expanded());
        assertEquals(Route.Outcome.NO_ROUTE, early.outcome());
        assertEquals(List.of(), early.steps());
        assertEquals(after, early.expanded());
    }

    private static void assertShutIn(int before, int after, Terrain world, Destination goal) {
        assertShutIn(before, after, world, START, goal, Set.of());
    }

    /** The same way, after a look from the goal's side too, which costs no more cells than the limit. */
    private static Route assertSameWay(Terrain world, Cell start, Destination goal, Set<Step> leftOut) {
        Route all = WayFinder.find(world, start, goal, leftOut);
        Route early = WayFinder.findUnlessShutIn(world, start, goal, leftOut);
        assertEquals(Route.Outcome.FOUND, all.outcome());
        assertEquals(Route.Outcome.FOUND, early.outcome());
        assertEquals(all.steps(), early.steps());
        int more = early.expanded() - all.expanded();
        assertTrue(more > 0 && more <= WayFinder.MOST_FROM_THE_GOAL, "looked at " + more + " more");
        return early;
    }

    // Shut in.

    /**
     * The measured "No way" floor: 48 by 48, a closed box 13 by 11 outside with walls 3 high. A body on a wall could drop
     * in, so the goal's side is the 99 cells inside and the 44 on the walls.
     */
    @Test
    void aClosedBoxWithItsLeaderInside() {
        BlockWorld world = new BlockWorld().floor(0, 0, 47, 47)
                .fill(17, 1, 18, 29, 3, 18).fill(17, 1, 28, 29, 3, 28)
                .fill(17, 1, 18, 17, 3, 28).fill(29, 1, 18, 29, 3, 28);
        assertShutIn(1_496, 527, world, new Cell(5, 1, 23), leaderIn(23, 1, 23), Set.of());
    }

    @Test
    void aCellWalledIn() {
        BlockWorld world = field().wall(7, -1, 9, 1).remove(8, 1, 0).remove(8, 2, 0);
        assertShutIn(2_000, 393, world, cell(8, 1, 0));
    }

    /** No cell of the goal can be stood in: nothing to look back from. */
    @Test
    void aGoalInsideABlockOrInTheAir() {
        assertShutIn(2_000, 384, field().wall(7, -1, 9, 1), cell(8, 1, 0));
        assertShutIn(2_000, 384, field(), leaderIn(8, 6, 0));
    }

    @Test
    void aShutPenOfFences() {
        BlockWorld world = field();
        for (int i = -3; i <= 3; i++) {
            world.block(11 + i, 1, -3, BlockWorld.FENCE).block(11 + i, 1, 3, BlockWorld.FENCE)
                    .block(8, 1, i, BlockWorld.FENCE).block(14, 1, i, BlockWorld.FENCE);
        }
        assertShutIn(2_000, 433, world, Destination.near(11.5, 1.0, 0.5, 1.0, 1));
    }

    /** A ledge of 15 by 10 cells, two blocks up: as many as are seen to be shut in. Catches a limit one lower. */
    @Test
    void aShutInPlaceOfAsManyCellsAsTheLimit() {
        assertShutIn(2_000, 384 + 150, ledgeOfTheLimit(), leaderIn(13, 3, 0));
    }

    private static BlockWorld ledgeOfTheLimit() {
        return field().fill(6, 1, -5, 20, 2, 4);
    }

    // Not worth a look, or not to be seen.

    /**
     * The same ledge and one cell more: the search goes on as without the look, to the same answer, and the look ended
     * when it found cell 151, after 141. Catches a limit one higher, and a copy that takes the limit for shut in.
     */
    @Test
    void aShutInPlaceOfOneCellMoreThanTheLimitIsSearchedForAsBefore() {
        BlockWorld world = ledgeOfTheLimit().fill(21, 1, 0, 21, 2, 0);
        Route all = WayFinder.find(world, START, leaderIn(13, 3, 0));
        Route route = WayFinder.findUnlessShutIn(world, START, leaderIn(13, 3, 0), Set.of());
        assertEquals(Route.Outcome.OUT_OF_BUDGET, all.outcome());
        assertEquals(all.outcome(), route.outcome());
        assertEquals(all.steps(), route.steps());
        assertEquals(all.lookedAt(), route.lookedAt());
        assertEquals(all.expanded() + 141, route.expanded());
    }

    /** Found, or come to the end of its own side, within 384 cells: not one cell more. Catches a look before that. */
    @Test
    void aShortSearchLooksAtNothingMore() {
        BlockWorld open = new BlockWorld().floor(-10, -10, 30, 10);
        assertEquals(WayFinder.find(open, START, leaderIn(20, 1, 0)),
                WayFinder.findUnlessShutIn(open, START, leaderIn(20, 1, 0), Set.of()));

        BlockWorld startShutIn = field().wall(-2, -2, 2, 2);
        for (int x = -1; x <= 1; x++) {
            for (int z = -1; z <= 1; z++) {
                startShutIn.remove(x, 1, z).remove(x, 2, z);
            }
        }
        assertShutIn(9, 9, startShutIn, cell(10, 1, 0));
    }

    /** A long way round a wall: the look ends at its limit. Catches a copy that takes the limit for shut in. */
    @Test
    void aLongWayIsFoundThoughTheGoalsSideIsNotLookedThrough() {
        BlockWorld world = new BlockWorld().floor(0, 0, 39, 29).wall(15, 0, 15, 24);
        Route route = assertSameWay(world, new Cell(2, 1, 2), leaderIn(30, 1, 2), Set.of());
        assertEquals(565 + 127, route.expanded());
    }

    /** A leader on a ledge of 21 by 21 cells, two blocks up: too large to see it is shut, so it runs out as before. */
    @Test
    void aLargeShutInGoalRunsOutOfBudgetAsBefore() {
        BlockWorld world = field().fill(6, 1, -10, 26, 2, 10);
        Route route = WayFinder.findUnlessShutIn(world, START, leaderIn(16, 3, 0), Set.of());
        assertEquals(Route.Outcome.OUT_OF_BUDGET, route.outcome());
        assertEquals(WayFinder.MOST_EXPANDED + 105, route.expanded());
    }

    /** A goal beyond reach is still walked towards. Catches a copy that gives up on one that can't be stood at. */
    @Test
    void aShutInGoalBeyondReachIsStillWalkedTowards() {
        BlockWorld world = new BlockWorld().floor(-2, -12, 30, 12).wall(10, -12, 10, 10);
        Route all = WayFinder.find(world, START, cell(45, 1, 0));
        assertEquals(Route.Outcome.TOWARDS, all.outcome());
        assertTrue(all.expanded() > WayFinder.BEFORE_THE_GOAL_SIDE, "looked at " + all.expanded());
        assertEquals(all, WayFinder.findUnlessShutIn(world, START, cell(45, 1, 0), Set.of()));
    }

    /** A destination that doesn't say its cells is never taken to be shut in. Catches a copy that reads that as none. */
    @Test
    void aDestinationThatDoesNotSayItsCellsIsSearchedForAsBefore() {
        Destination inABlock = cell(8, 1, 0);
        Destination silent = new Destination() {
            @Override
            public boolean isReachedAt(Cell cell) {
                return inABlock.isReachedAt(cell);
            }

            @Override
            public double estimateFrom(Cell cell) {
                return inABlock.estimateFrom(cell);
            }
        };
        BlockWorld world = field().wall(7, -1, 9, 1);
        assertEquals(WayFinder.find(world, START, silent), WayFinder.findUnlessShutIn(world, START, silent, Set.of()));
    }

    // Steps that are not the same both ways.

    /**
     * A field nearer the goal than the way is, so the search looks through it first, and a path one cell wide from the
     * start: 20 along x, 10 along z and 26 back, to (-6, top + 1, 10). When the goal's side begins, the search has not
     * come far along the path. Beyond the path's end, a place of 3 by 3 cells at another height.
     */
    private static BlockWorld pathRoundAField(int top, int placeTop) {
        return pathRoundAField(top).fill(-9, placeTop, 9, -7, placeTop, 11);
    }

    private static BlockWorld pathRoundAField(int top) {
        return new BlockWorld().fill(-25, top, -12, -1, top, 6)
                .fill(0, top, 0, 20, top, 0).fill(20, top, 0, 20, top, 10).fill(-6, top, 10, 20, top, 10);
    }

    /** Down three into the goal's place, and never up again. Catches steps back taken as steps there, and drops missed. */
    @Test
    void aGoalInAPitThatIsOnlyDroppedInto() {
        assertSameWay(pathRoundAField(3, 0), new Cell(0, 4, 0), cell(-8, 1, 10), Set.of());
    }

    @Test
    void aGoalInAPitTooDeepToDropInto() {
        assertShutIn(532, 393, pathRoundAField(3, -1), new Cell(0, 4, 0), cell(-8, 0, 10), Set.of());
    }

    /** Catches a look back that misses the cell a climb starts from. */
    @Test
    void aGoalOneBlockUp() {
        assertSameWay(pathRoundAField(0, 1), START, cell(-8, 2, 10), Set.of());
    }

    @Test
    void aGoalOnALedgeTooHighToClimb() {
        assertShutIn(532, 393, pathRoundAField(0, 2), cell(-8, 3, 10));
    }

    /** A start it can't stand in, as in a berry bush: no step leads there, and its way is found all the same. */
    @Test
    void aStartItCannotStandIn() {
        assertSameWay(pathRoundAField(0).harmful(0, 1, 0), START, cell(-6, 1, 10), Set.of());
    }

    /** A step left out is left out that way only. Catches one left out both ways, or not at all. */
    @Test
    void aStepLeftOutIsLeftOutFromTheGoalsSideToo() {
        Cell near = new Cell(20, 1, 4);
        Cell far = new Cell(20, 1, 5);
        assertSameWay(pathRoundAField(0), START, cell(-6, 1, 10), Set.of(new Step(far, near)));
        assertShutIn(500, 416, pathRoundAField(0), START, cell(-6, 1, 10), Set.of(new Step(near, far)));
    }

    // Every kind of world.

    /**
     * Over 400 worlds from one seed, each again with the middle step of the way found left out: the same outcome and the
     * same steps, and for a way found no more than 150 cells more. Catches, by a copy of both searches outside the build,
     * steps back taken as steps there, no climbs, no drops, no corners and the limit taken for shut in.
     *
     * <p>The two lowest counts at the end only show that the worlds still hold both cases. That copy gave up early in 20
     * of the 400 worlds and found a way after a look in 50 (Hypothesis: not counted by this test yet), so 15 and 30 are
     * asked for.
     */
    @Test
    void theSameAnswerInManyWorlds() {
        Random random = new Random(458);
        int gaveUpEarly = 0;
        int foundAfterALook = 0;
        for (int i = 0; i < 400; i++) {
            BlockWorld world = HillWorlds.next(random);
            Cell start = HillWorlds.onTop(world, random.nextInt(HillWorlds.SIDE), random.nextInt(HillWorlds.SIDE));
            Cell end = HillWorlds.onTop(world, random.nextInt(HillWorlds.SIDE), random.nextInt(HillWorlds.SIDE));
            Destination goal = Destination.near(end.middleX(), end.y(), end.middleZ(), random.nextInt(3) * 1.25,
                    random.nextInt(2));
            Route found = assertSameAnswer("world " + i, world, start, goal, Set.of());
            int lookedAt = WayFinder.findUnlessShutIn(world, start, goal, Set.of()).expanded();
            gaveUpEarly += !found.isFound() && lookedAt < found.expanded() ? 1 : 0;
            foundAfterALook += found.isFound() && lookedAt > found.expanded() ? 1 : 0;
            if (!found.steps().isEmpty()) {
                int middle = found.steps().size() / 2;
                Cell from = middle == 0 ? start : found.steps().get(middle - 1);
                Set<Step> leftOut = Set.of(new Step(from, found.steps().get(middle)));
                assertSameAnswer("world " + i + ", a step left out", world, start, goal, leftOut);
            }
        }
        assertTrue(gaveUpEarly >= 15, "gave up early only " + gaveUpEarly + " times");
        assertTrue(foundAfterALook >= 30, "found a way after a look only " + foundAfterALook + " times");
    }

    private static Route assertSameAnswer(String where, Terrain world, Cell start, Destination goal, Set<Step> leftOut) {
        Route all = WayFinder.find(world, start, goal, leftOut);
        Route early = WayFinder.findUnlessShutIn(world, start, goal, leftOut);
        assertEquals(all.outcome(), early.outcome(), where);
        assertEquals(all.steps(), early.steps(), where);
        assertTrue(early.expanded() <= all.expanded() + WayFinder.MOST_FROM_THE_GOAL, where);
        return all;
    }
}
