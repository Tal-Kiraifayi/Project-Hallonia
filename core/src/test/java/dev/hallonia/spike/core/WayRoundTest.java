package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.hallonia.spike.core.WayRound.Mode;
import dev.hallonia.spike.core.WayRound.Stride;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

/**
 * {@link WayRound}'s state machine, one test or more for each row of section 3 of the terrain port design ({@code
 * docs/terrain-port-design.md}); the row's id is in each test's comment. The expected values are the table's words and
 * numbers, not what the class does. Two numbers are not in the table and come from the rules it uses: {@link
 * StuckSteps#FORGET_AFTER_TICKS} and {@link WayFinder#MOST_EXPANDED}. Floors are full blocks at height 0, so a body
 * stands in cells at height 1 with its feet at 1.0, and a cell's middle is its coordinate plus a half. The body starts
 * at the middle of cell (0, 1, 0). The stop distance is 3, so a search looks for a cell within 2.5 across of the
 * leader.
 *
 * <p>A test that says "catches" names the broken copy of the class that would make it fail.
 */
class WayRoundTest {
    private static final String WORLD = "world";
    private static final double STOP = 3.0;
    /** Six blocks along the row: the way ends at cell 4, whose middle is 2 from the leader. */
    private static final Position LEADER = at(6.5, 1.0, 0.5);
    /**
     * {@link #LEADER} 1.5 further on: too little for a new search, and still further than the stop distance when the
     * way to {@link #LEADER} ends.
     */
    private static final Position LEADER_A_LITTLE_FURTHER = at(8.0, 1.0, 0.5);
    /** Across a gap from an island of one cell, and within reach of a search. */
    private static final Position FAR_LEADER = at(10.5, 1.0, 0.5);
    /** Beyond the 32 blocks a search looks. */
    private static final Position OUT_OF_SEARCH_REACH = at(50.5, 1.0, 0.5);
    private static final Position RAISED_LEADER = at(9.5, 1.0, 0.5);
    private static final Position LONG_LEADER = at(40.5, 1.0, 0.5);

    /** {@link Steering}'s own: under this across in a tick, after more than so many ticks of walking, is no headway. */
    private static final double NO_PROGRESS = 0.003;
    private static final int TICKS_BEFORE_BLOCKED = 5;
    /**
     * A sprint off a platform at 4 onto a step at 1, cell (0, 1, 0), and off it onto a floor at -2, tick by tick.
     * Worked out from the game's movement rules (a push each tick, then friction; a fall gains 0.08 a tick, less 2
     * percent; a speed under 0.003 is none) with the aims of S1 and S2a. It leaves the ground and lands where the
     * server check follow_down_two_drops_walking_straight recorded it on 2026-12-26: x here is the check's plus 5.5.
     */
    private static final List<Moment> DOWN_TWO_DROPS = List.of(
            // On the platform. Its middle is past the edge before its feet are.
            new Moment(-1.628, 4.000, true), new Moment(-1.347, 4.000, true), new Moment(-1.067, 4.000, true),
            new Moment(-0.786, 4.000, true), new Moment(-0.506, 4.000, true), new Moment(-0.225, 4.000, true),
            new Moment(0.055, 4.000, true), new Moment(0.336, 4.000, true),
            // In the air over the step: it aims back at the step's middle, which stops it for a tick.
            new Moment(0.617, 3.922, false), new Moment(0.750, 3.766, false), new Moment(0.852, 3.536, false),
            new Moment(0.926, 3.232, false), new Moment(0.973, 2.855, false), new Moment(0.996, 2.407, false),
            new Moment(0.996, 1.890, false), new Moment(1.015, 1.305, false),
            // On the step, its middle past the edge again.
            new Moment(1.053, 1.000, true), new Moment(1.214, 1.000, true), new Moment(1.430, 1.000, true),
            // In the air over the floor, and down.
            new Moment(1.675, 0.922, false), new Moment(1.789, 0.766, false), new Moment(1.873, 0.536, false),
            new Moment(1.931, 0.232, false), new Moment(1.963, -0.145, false), new Moment(1.973, -0.593, false),
            new Moment(1.962, -1.110, false), new Moment(1.972, -1.695, false), new Moment(2.001, -2.000, true),
            new Moment(2.154, -2.000, true));

    private final BlockWorld blocks = new BlockWorld();
    private final FakeGround ground = new FakeGround().with(WORLD, blocks);
    private final Walker body = new Walker();
    private long now;
    private WayRound round = new WayRound(body, ground, () -> now);
    private final AtomicInteger serverTick = new AtomicInteger();
    private int walkingTicks;
    private int ticksWithNoHeadway;

    private static Position at(double x, double y, double z) {
        return new Position(WORLD, x, y, z);
    }

    /** The body at the start of a tick: where along the row, how high its feet, and whether it is on the ground. */
    private record Moment(double x, double feet, boolean onTheGround) {
    }

    /** A body the test moves by hand. */
    private static final class Walker implements WalkingBody {
        private Position place = at(0.5, 1.0, 0.5);
        private boolean onTheGround = true;

        void moveTo(double x, double y, double z) {
            place = at(x, y, z);
        }

        void moveTo(Position to) {
            place = to;
        }

        @Override
        public Standing standing() {
            return new Standing(place, new Facing(0.0f, 0.0f));
        }

        @Override
        public boolean isOnTheGround() {
            return onTheGround;
        }
    }

    // The worlds.

    /** A row of floor, cells 0 to 8 along x. */
    private void corridor() {
        blocks.floor(0, 0, 8, 0);
    }

    /** The row, with a fence post where the body stands: its middle is where it cannot stand. */
    private void pressedIntoAFence() {
        corridor();
        blocks.block(0, 1, 0, BlockWorld.FENCE);
    }

    /** As {@link #pressedIntoAFence}, and a block in the next cell: the place to go back to is up on top of it. */
    private void pressedIntoAFenceBesideABlock() {
        pressedIntoAFence();
        blocks.solid(1, 1, 0);
    }

    /** Open floor round the body, 3 blocks each way, and 14 along. */
    private void field() {
        blocks.floor(-3, -3, 14, 3);
    }

    /** As {@link #field}, and 45 along. */
    private void longField() {
        blocks.floor(-3, -3, 45, 3);
    }

    /** One cell of floor, with nothing round it. */
    private void island() {
        blocks.floor(0, 0, 0, 0);
    }

    /**
     * One cell of floor, and a platform of blocks one block high along the next row, 0 to 8 along x: the only way
     * on is up onto it, a jump, and then along.
     */
    private void raised() {
        island();
        blocks.fill(0, 1, 1, 8, 1, 1);
    }

    /**
     * Two drops in a row along x: a platform to stand on at 4, one cell long; a step one block wide at 1, cell
     * (0, 1, 0); the floor after it at -2. The body stood on the platform, and is now off it, over the step.
     */
    private void walksOffThePlatformOverTheStep() {
        blocks.solid(-1, 3, 0);
        walksOffOverTheStepFrom(4.0);
    }

    /** The same from a floor at this height, which stands already. */
    private void walksOffOverTheStepFrom(double floor) {
        blocks.fill(0, 0, 0, 0, 0, 0);
        blocks.fill(1, -3, 0, 8, -3, 0);
        body.moveTo(-0.5, floor, 0.5);
        round.noteWhereItStands();
        body.onTheGround = false;
        body.moveTo(0.3, floor, 0.5);
        round.noteWhereItStands();
    }

    // The calls.

    private Stride walk(Position leader) {
        return stride(leader, false);
    }

    private Stride walkWithNoHeadway(Position leader) {
        return stride(leader, true);
    }

    /** A stride as steering asks for it: only while the leader is further across than the stop distance. */
    private Stride stride(Position leader, boolean blocked) {
        double across = HorizontalDistance.between(body.place.x(), body.place.z(), leader.x(), leader.z());
        assertTrue(across > STOP, () -> "steering asks for no stride at " + across + " from the leader");
        return round.stride(leader, STOP, blocked);
    }

    /**
     * One tick of following, in the order steering takes it ({@link Steering#tick}): the body is where the game
     * moved it, the way round looks at where it stands, steering says whether it made headway since the tick before,
     * and the way round answers with a stride.
     */
    private Stride tickOfSteering(Moment moment, Position leader) {
        double before = body.place.x();
        body.moveTo(moment.x(), moment.feet(), 0.5);
        body.onTheGround = moment.onTheGround();
        round.noteWhereItStands();
        walkingTicks++;
        boolean blocked = walkingTicks > TICKS_BEFORE_BLOCKED && Math.abs(moment.x() - before) < NO_PROGRESS;
        ticksWithNoHeadway += blocked ? 1 : 0;
        return stride(leader, blocked);
    }

    /** It has walked long enough to be blocked, and the last tick left it here. */
    private void walkUpTo(double x, double feet, boolean onTheGround) {
        body.moveTo(x, feet, 0.5);
        body.onTheGround = onTheGround;
        round.noteWhereItStands();
        walkingTicks = TICKS_BEFORE_BLOCKED;
    }

    /** Starts the route along the corridor: no headway on a flat row is a search. Its first cell is cell 1. */
    private Stride startTheRoute() {
        corridor();
        Stride first = walkWithNoHeadway(LEADER);
        assertEquals(Mode.ON_ROUTE, round.mode());
        return first;
    }

    /**
     * Stands still on its route for 41 calls: the first 40 are the 40 ticks it may spend on a cell, the 41st is
     * stuck. Whatever the route it had then, this is the last call's stride.
     */
    private Stride standStillOnTheRoute(Position leader) {
        Stride last = null;
        for (int tick = 1; tick <= 41; tick++) {
            last = walk(leader);
        }
        return last;
    }

    /** On an island, a search that finds no way: the first in a row. */
    private void islandWithNoWay() {
        island();
        walk(FAR_LEADER);
        assertEquals(Mode.NO_WAY, round.mode());
        assertEquals(1, round.searches());
    }

    /** How many calls it takes, from the last search, to search again; the leader stays where it is. */
    private int callsUntilItSearchesAgain(Position leader) {
        int before = round.searches();
        for (int calls = 1; calls <= 1_000; calls++) {
            walk(leader);
            if (round.searches() > before) {
                return calls;
            }
        }
        throw new AssertionError("it did not search again in 1,000 calls");
    }

    /**
     * Without a way at all, then out of every reach, or asked afresh: neither is a search that found none. Catches a
     * copy that keeps the last search's answer.
     */
    @Test
    void whatASearchFoundIsNotKeptWhenItIsLeftBehindOrStartsAfresh() {
        islandWithNoWay();
        assertTrue(round.hasNoWayAtAll());

        round.forget();
        assertFalse(round.hasNoWayAtAll());

        walk(FAR_LEADER);
        assertTrue(round.hasNoWayAtAll());

        round.leftBehind("its owner is in another world");
        assertFalse(round.hasNoWayAtAll());
    }

    /**
     * Without a way at all, then a floor all round and a route, then stuck on five: stuck is what it is now. Catches a
     * copy that keeps the first search's answer.
     */
    @Test
    void stuckAfterASearchThatFoundNoneIsStuck() {
        islandWithNoWay();
        field();
        callsUntilItSearchesAgain(FAR_LEADER);
        assertEquals(Mode.ON_ROUTE, round.mode());

        for (int stuck = 1; stuck <= 5; stuck++) {
            standStillOnTheRoute(FAR_LEADER);
        }

        assertEquals(Mode.NO_WAY, round.mode());
        assertTrue(round.reason().startsWith("stuck on 5 routes in a row"), round.reason());
        assertFalse(round.hasNoWayAtAll());
    }

    // S: straight at the leader.

    /**
     * S1. Catches a copy that jumps with headway, aims anywhere but at the leader, or searches while the step is
     * open.
     */
    @Test
    void walksAtTheLeaderWithNoJumpWhenTheStepAheadIsOpenAndItMakesHeadway() {
        corridor();

        Stride stride = walk(LEADER);

        assertEquals(LEADER, stride.aim());
        assertFalse(stride.jump());
        assertEquals(Mode.STRAIGHT, round.mode());
        assertEquals(0, round.searches());
    }

    /**
     * S2. In the air, nowhere to land within 4 cells below. Catches a copy that searches, or stands, as it would on
     * the ground; one that jumps because the walker says no headway; and one that aims at where the leader was.
     */
    @Test
    void inTheAirWithNowhereToLandItWalksAtTheLeaderWhereTheyAreNowAndDoesNotJump() {
        corridor();
        body.moveTo(0.5, 20.0, 0.5);
        body.onTheGround = false;

        Stride first = walkWithNoHeadway(LEADER);
        Position leaderNow = at(4.5, 1.0, 0.5);
        Stride second = walkWithNoHeadway(leaderNow);

        assertEquals(LEADER, first.aim());
        assertFalse(first.jump());
        assertEquals(leaderNow, second.aim());
        assertFalse(second.jump());
        assertEquals(Mode.STRAIGHT, round.mode());
        assertEquals(0, round.searches());
    }

    /**
     * S2a. Off a platform and falling, more than a block above a step one block wide with another drop after it: it
     * walks at the middle of the step, with headway or without. Catches a copy that walks at the leader (it is
     * carried past the step and falls both drops), jumps, or searches.
     */
    @Test
    void fallingOntoANarrowStepItWalksAtTheMiddleOfTheStep() {
        walksOffThePlatformOverTheStep();
        body.moveTo(0.3, 3.5, 0.5);

        Stride first = walk(LEADER);
        Stride second = walkWithNoHeadway(LEADER);

        assertEquals(at(0.5, 1.0, 0.5), first.aim());
        assertFalse(first.jump());
        assertEquals(at(0.5, 1.0, 0.5), second.aim());
        assertFalse(second.jump());
        assertEquals(0, round.searches());
    }

    /**
     * S2a, its end: less than a block above the step it walks at the leader again, so a drop of one block, as on
     * stairs, is walked as before. Catches a copy that walks at the middle until it stands.
     */
    @Test
    void lessThanABlockAboveTheStepItWalksAtTheLeaderAgain() {
        walksOffThePlatformOverTheStep();
        body.moveTo(0.3, 1.9, 0.5);

        Stride stride = walk(LEADER);

        assertEquals(LEADER, stride.aim());
        assertFalse(stride.jump());
    }

    /**
     * S2a and S6 on the whole passage: a straight walk off a platform onto a step one block wide, and off the step onto
     * the floor, tick by tick as steering takes it. On the way down to the step, aiming back at its middle stops it for
     * one tick in the air (HAL-DEF-7): that is no obstacle, and nothing else on the way is one. Catches a copy that
     * searches on no headway in the air, and one that tells a fall by the floor it last stood on: less than a block
     * above the step its middle is in the step's cell already, and that floor is the step's.
     */
    @Test
    void walkingStraightDownTwoDropsItNeverSearches() {
        blocks.fill(-6, 3, 0, -1, 3, 0);
        blocks.solid(0, 0, 0);
        blocks.fill(1, -3, 0, 12, -3, 0);
        Position leader = at(10.5, -2.0, 0.5);

        for (Moment moment : DOWN_TWO_DROPS) {
            Stride stride = tickOfSteering(moment, leader);

            assertEquals(0, round.searches(), () -> "searched at " + moment);
            assertEquals(Mode.STRAIGHT, round.mode(), () -> "went round at " + moment);
            assertFalse(stride.jump(), () -> "jumped at " + moment);
        }
        assertEquals(1, ticksWithNoHeadway, "the passage has its tick of no headway");
    }

    /**
     * S6, a fall only: a swimmer is off the ground too. Sinking a little against no headway, it searches. Catches a
     * copy that takes any body off the ground, or any that comes down, for falling.
     */
    @Test
    void swimmingWithNoHeadwayItSearches() {
        corridor();
        blocks.water(0, 1, 0).water(1, 1, 0).water(2, 1, 0);
        walkUpTo(0.5, 1.5, false);

        tickOfSteering(new Moment(0.5, 1.4, false), LEADER);

        assertEquals(1, round.searches());
    }

    /**
     * S6, a fall only: down on the step it fell onto, and there with no headway, it searches on the tick it landed.
     * Catches a copy that stops searching for good once it has fallen, or that asks only whether it came down.
     */
    @Test
    void landedOnTheStepWithNoHeadwayItSearches() {
        walksOffThePlatformOverTheStep();
        walkUpTo(0.5, 1.9, false);

        tickOfSteering(new Moment(0.5, 1.3, false), LEADER);
        assertEquals(0, round.searches());
        tickOfSteering(new Moment(0.5, 1.0, true), LEADER);

        assertEquals(1, round.searches());
    }

    /**
     * S6, a fall only: going up in a jump over a flat floor with no headway, it searches. Catches a copy that takes any
     * body off the ground for falling.
     */
    @Test
    void goingUpInAJumpWithNoHeadwayItSearches() {
        corridor();
        walkUpTo(0.5, 1.0, true);

        tickOfSteering(new Moment(0.5, 2.1, false), LEADER);

        assertEquals(1, round.searches());
    }

    /**
     * S6: coming down from a jump is a fall like any other, so no headway is judged on the tick it lands. Catches a
     * copy that tells a fall by the floor it last stood on (it is above that floor until it lands), and one that never
     * searches after a jump.
     */
    @Test
    void comingDownFromAJumpWithNoHeadwayItSearchesOnceItLands() {
        corridor();
        walkUpTo(0.5, 2.2, false);

        tickOfSteering(new Moment(0.5, 2.1, false), LEADER);
        tickOfSteering(new Moment(0.5, 1.5, false), LEADER);
        assertEquals(0, round.searches());
        tickOfSteering(new Moment(0.5, 1.0, true), LEADER);

        assertEquals(1, round.searches());
    }

    /**
     * S6: put somewhere lower, it did not fall there. Off the ground with no headway on its first tick there, it
     * searches. Catches a copy that measures from the height it had before it was put.
     */
    @Test
    void putLowerDownItIsNotTakenToHaveFallenThere() {
        corridor();
        walkUpTo(0.5, 9.0, true);
        round.put();

        tickOfSteering(new Moment(0.5, 1.5, false), LEADER);

        assertEquals(1, round.searches());
    }

    /**
     * S2a is for the air only. Off the platform, its feet have come to rest on the rim of a block beside, its middle
     * still over the step two blocks lower: it stands, so it walks at the leader. Catches a copy that does not ask
     * whether it is in the air: it would press on at the middle of a cell it is not falling into.
     */
    @Test
    void atRestOnARimOverTheStepItWalksAtTheLeader() {
        walksOffThePlatformOverTheStep();
        blocks.solid(0, 2, 1);
        body.moveTo(0.3, 3.0, 0.8);
        body.onTheGround = true;

        Stride stride = walk(LEADER);

        assertEquals(LEADER, stride.aim());
        assertEquals(0, round.searches());
    }

    /**
     * S2a is for a fall only. At the top of a jump, 1.25 up, before a block it climbs, it still walks at the leader.
     * Catches a copy that asks only how high it is: it would turn back to the middle of the cell it jumped from.
     */
    @Test
    void atTheTopOfAJumpItStillWalksAtTheLeader() {
        corridor();
        blocks.solid(1, 1, 0);
        round.noteWhereItStands();
        body.onTheGround = false;
        body.moveTo(0.7, 2.25, 0.5);
        round.noteWhereItStands();

        Stride stride = walk(LEADER);

        assertEquals(LEADER, stride.aim());
        assertFalse(stride.jump());
        assertEquals(0, round.searches());
    }

    /**
     * S2a is for a fall only. Jumping at a block it climbs, it drifts sideways, and its middle is over a lower row
     * while it still rises: it walks at the leader. Catches a copy that asks only for a lower cell below it: it would
     * turn back, off the climb.
     */
    @Test
    void driftingOverALowerRowInAJumpItStillWalksAtTheLeader() {
        island();
        blocks.solid(1, 1, 0);
        blocks.fill(0, -1, 1, 8, -1, 1);
        Position leader = at(6.5, 1.0, 1.55);
        body.moveTo(0.7, 1.0, 0.94);
        round.noteWhereItStands();
        body.onTheGround = false;
        body.moveTo(0.7, 1.8, 1.01);
        round.noteWhereItStands();

        Stride stride = walk(leader);

        assertEquals(leader, stride.aim());
        assertEquals(0, round.searches());
    }

    /**
     * S2a from a floor half a block up in its cell, the top of a fence: it falls from that floor on, not only once it
     * is below the cell. Catches a copy that measures from the cell's own height: it is carried on for the first half
     * block.
     */
    @Test
    void offAFloorHalfABlockUpItFallsFromThatFloorOn() {
        blocks.block(-1, 3, 0, BlockWorld.FENCE);
        walksOffOverTheStepFrom(4.5);
        body.moveTo(0.3, 4.3, 0.5);

        assertEquals(at(0.5, 1.0, 0.5), walk(LEADER).aim());
    }

    /**
     * S3. On the ground, its middle in a fence's cell: it searches, and a search from there walks it back (X2). Catches
     * a copy that goes on straight at the leader from a cell it cannot stand in.
     */
    @Test
    void onTheGroundWithNoStandingCellItSearchesAndWalksBack() {
        pressedIntoAFence();

        Stride stride = walk(LEADER);

        assertEquals(Mode.BACK, round.mode());
        assertEquals(at(1.5, 1.0, 0.5), stride.aim());
    }

    /**
     * S4. The cell ahead has no floor, though the leader is straight along the row. Catches a copy that walks on
     * until its middle is over the edge.
     */
    @Test
    void searchesAtOnceWhenTheStepAheadIsNotOneItCanTake() {
        blocks.floor(0, 0, 0, 2);
        blocks.floor(1, 2, 8, 2);
        Position leader = at(8.5, 1.0, 0.5);

        Stride stride = walk(leader);

        assertEquals(1, round.searches());
        assertEquals(Mode.ON_ROUTE, round.mode());
        assertEquals(at(0.5, 1.0, 1.5), stride.aim());
    }

    /**
     * S5. A block ahead, one block up: no headway is a jump at the leader; with headway it is no jump. Catches a copy
     * that searches here, or one that jumps whenever a climb is ahead.
     */
    @Test
    void jumpsAtTheLeaderWhenItMakesNoHeadwayAndTheStepAheadIsAClimb() {
        corridor();
        blocks.solid(1, 1, 0);

        Stride stuck = walkWithNoHeadway(LEADER);
        Stride moving = walk(LEADER);

        assertEquals(LEADER, stuck.aim());
        assertTrue(stuck.jump());
        assertEquals(LEADER, moving.aim());
        assertFalse(moving.jump());
        assertEquals(0, round.searches());
        assertEquals(Mode.STRAIGHT, round.mode());
    }

    /** S6. Catches a copy that jumps, or stands, on flat ground when it makes no headway. */
    @Test
    void searchesWhenItMakesNoHeadwayAndNoClimbIsAhead() {
        corridor();

        Stride stride = walkWithNoHeadway(LEADER);

        assertEquals(1, round.searches());
        assertEquals(Mode.ON_ROUTE, round.mode());
        assertEquals(at(1.5, 1.0, 0.5), stride.aim());
        assertFalse(stride.jump());
    }

    // R: on a route.

    /** R1. The edge: 2 blocks is not "more than 2". Catches a copy that searches at 2, or one that counts squares. */
    @Test
    void doesNotSearchAgainWhenTheLeaderHasMovedNoMoreThanTwoBlocks() {
        startTheRoute();

        walk(at(8.5, 1.0, 0.5));

        assertEquals(1, round.searches());
    }

    /**
     * R1. The leader goes 1.1 on, then 1.0 more: 2.1 since the last search, at the second. Catches a copy that never
     * looks at where the leader is, or measures from where they were at the last tick.
     */
    @Test
    void searchesAgainWhenTheLeaderHasMovedMoreThanTwoBlocksSinceTheLastSearch() {
        startTheRoute();

        walk(at(7.6, 1.0, 0.5));
        assertEquals(1, round.searches());
        walk(at(8.6, 1.0, 0.5));

        assertEquals(2, round.searches());
    }

    /** R1. Height counts. Catches a copy that measures across only, as the stride's own distance does. */
    @Test
    void searchesAgainWhenTheLeaderHasMovedMoreThanTwoBlocksUp() {
        startTheRoute();

        walk(at(6.5, 3.5, 0.5));

        assertEquals(2, round.searches());
    }

    /** R1. Catches a copy that compares places without their worlds. */
    @Test
    void searchesAgainWhenTheLeaderIsInAnotherWorldAtTheSameCoordinates() {
        startTheRoute();

        walk(new Position("elsewhere", LEADER.x(), LEADER.y(), LEADER.z()));

        assertEquals(2, round.searches());
    }

    /** R2. Catches a copy that wants a body at least as near as 0.5, not nearer, or nearer than 0.5 to the next. */
    @Test
    void aCellIsReachedWhenItsMiddleIsLessThanHalfABlockAcross() {
        startTheRoute();

        body.moveTo(1.99, 1.0, 0.5);
        Stride near = walk(LEADER);
        assertEquals(at(2.5, 1.0, 0.5), near.aim());

        body.moveTo(2.0, 1.0, 0.5);
        Stride next = walk(LEADER);
        assertEquals(at(2.5, 1.0, 0.5), next.aim());
    }

    /** R2. Half a block exactly is not "less than". Catches a copy that passes the cell at 0.5. */
    @Test
    void aCellHalfABlockAcrossIsNotReached() {
        startTheRoute();

        body.moveTo(2.0, 1.0, 0.5);
        Stride stride = walk(LEADER);

        assertEquals(at(1.5, 1.0, 0.5), stride.aim());
    }

    /**
     * R2. The 40 ticks start over when a cell is reached, and the reaching tick is the first of them for the next
     * cell: after 40 ticks on the first, it is reached; 39 more calls are the ticks 2 to 40 on the next, and the
     * one after is stuck. Catches a copy that does not start the count over (it is stuck at once), and one that does
     * not count the reaching tick (it is not stuck after the 41st).
     */
    @Test
    void theFortyTicksStartOverWhenACellIsReachedAndThatTickIsTheFirst() {
        startTheRoute();
        for (int tick = 1; tick <= 40; tick++) {
            walk(LEADER);
        }
        assertEquals(1, round.searches());

        body.moveTo(1.99, 1.0, 0.5);
        for (int tick = 1; tick <= 40; tick++) {
            walk(LEADER);
        }
        assertEquals(1, round.searches());

        walk(LEADER);
        assertEquals(2, round.searches());
    }

    /**
     * R3. The last cell of a way to the leader: it walks straight in the same tick, as if it made headway though the
     * caller says it makes none. Catches a copy that searches again, that waits a tick, or that hands on "no
     * headway".
     */
    @Test
    void atTheEndOfTheWayToTheLeaderItWalksStraightAtThemInTheSameTick() {
        startTheRoute();
        for (int cell = 1; cell <= 3; cell++) {
            body.moveTo(cell + 0.5, 1.0, 0.5);
            assertEquals(Mode.ON_ROUTE, round.mode());
            walk(LEADER_A_LITTLE_FURTHER);
        }
        body.moveTo(4.5, 1.0, 0.5);

        Stride stride = walkWithNoHeadway(LEADER_A_LITTLE_FURTHER);

        assertEquals(Mode.STRAIGHT, round.mode());
        assertEquals(LEADER_A_LITTLE_FURTHER, stride.aim());
        assertFalse(stride.jump());
        assertEquals(1, round.searches());
    }

    /**
     * R3. With a climb ahead at the end, the stride is S1's, not S5's: no jump, though the caller says there was no
     * headway. Catches a copy that hands on the caller's "no headway".
     */
    @Test
    void atTheEndOfTheWayWithAClimbAheadItDoesNotJump() {
        corridor();
        blocks.solid(5, 1, 0);
        walkWithNoHeadway(LEADER);
        for (int cell = 1; cell <= 3; cell++) {
            body.moveTo(cell + 0.5, 1.0, 0.5);
            walk(LEADER_A_LITTLE_FURTHER);
        }
        body.moveTo(4.5, 1.0, 0.5);

        Stride stride = walkWithNoHeadway(LEADER_A_LITTLE_FURTHER);

        assertEquals(LEADER_A_LITTLE_FURTHER, stride.aim());
        assertFalse(stride.jump());
        assertEquals(Mode.STRAIGHT, round.mode());
    }

    /**
     * R4. The last cell of a leg towards a leader beyond reach: it searches (here it finds the way to them), and the
     * count of stuck routes starts over. Four routes are stuck first; if the count were not started over, the next
     * stuck route would be the fifth and it would say it has no way. Catches a copy that walks straight at the end of
     * a leg towards, or one that keeps the count.
     */
    @Test
    void atTheEndOfALegTowardsTheLeaderItSearchesAndTheStuckRoutesStartOver() {
        longField();
        Stride stride = walkWithNoHeadway(LONG_LEADER);
        assertEquals(Mode.ON_ROUTE, round.mode());
        for (int stuck = 1; stuck <= 4; stuck++) {
            stride = standStillOnTheRoute(LONG_LEADER);
        }
        assertEquals(Mode.ON_ROUTE, round.mode());

        int before = round.searches();
        for (int legs = 0; legs < 100 && round.searches() == before; legs++) {
            body.moveTo(stride.aim());
            stride = walk(LONG_LEADER);
        }
        assertEquals(before + 1, round.searches());
        assertEquals(Mode.ON_ROUTE, round.mode());

        standStillOnTheRoute(LONG_LEADER);
        assertEquals(Mode.ON_ROUTE, round.mode());
        assertEquals(before + 2, round.searches());
    }

    /**
     * R5. More than 40 ticks on one cell: the step is left out of the next search, and the search is made. On the
     * row there is no other way, so it finds none. Catches a copy that stands, that does not search, that leaves
     * nothing out (it finds the same route), and one that is stuck at 40.
     */
    @Test
    void stuckOnACellMoreThanFortyTicksItLeavesThatStepOutAndSearchesAgain() {
        startTheRoute();
        for (int tick = 1; tick <= 40; tick++) {
            walk(LEADER);
        }
        assertEquals(Mode.ON_ROUTE, round.mode());
        assertEquals(1, round.searches());

        walk(LEADER);

        assertEquals(2, round.searches());
        assertEquals(Mode.NO_WAY, round.mode());
        assertFalse(round.hasNoWayAtAll(), "a step was left out: what was in the way may go");
        assertTrue(round.reason().startsWith("no route after looking at 1 cells"), round.reason());
        assertTrue(round.reason().contains(new Step(new Cell(0, 1, 0), new Cell(1, 1, 0)).describe()), round.reason());
    }

    /**
     * R5. The fifth stuck route in a row says it has no way, with the count, and makes no search; the fourth still
     * searches. Catches a copy that counts one too few or too many, or does not count.
     */
    @Test
    void theFifthStuckRouteInARowSaysItHasNoWayWithTheCount() {
        field();
        walkWithNoHeadway(FAR_LEADER);
        for (int stuck = 1; stuck <= 4; stuck++) {
            standStillOnTheRoute(FAR_LEADER);
            assertEquals(Mode.ON_ROUTE, round.mode());
        }
        assertEquals(5, round.searches());

        Stride fifth = standStillOnTheRoute(FAR_LEADER);

        assertTrue(fifth.stands());
        assertEquals(Mode.NO_WAY, round.mode());
        assertFalse(round.hasNoWayAtAll(), "stuck is not without a way");
        assertTrue(round.reason().startsWith("stuck on 5 routes in a row"), round.reason());
        assertEquals(5, round.searches());
    }

    /**
     * R5. The fifth stuck route says it has no way only with a standing cell: in the air with nowhere to land it
     * makes the search (which waits to land) and says nothing. Catches a copy that says it at once.
     */
    @Test
    void theFifthStuckRouteInTheAirWithNoStandingCellDoesNotSayItHasNoWay() {
        field();
        walkWithNoHeadway(FAR_LEADER);
        for (int stuck = 1; stuck <= 4; stuck++) {
            standStillOnTheRoute(FAR_LEADER);
        }
        body.moveTo(0.5, 20.0, 0.5);
        body.onTheGround = false;

        Stride fifth = standStillOnTheRoute(FAR_LEADER);

        assertTrue(fifth.stands());
        assertEquals(Mode.ON_ROUTE, round.mode());
        assertFalse(round.reason().startsWith("stuck on"), round.reason());
    }

    /**
     * R5. A step is left out for {@link StuckSteps#FORGET_AFTER_TICKS} of the game's time, and no longer. Catches a
     * copy that asks no time (the step is never let back in), and one that lets it back in a tick early.
     */
    @Test
    void aStuckStepComesBackOnceItsTimeIsUpByTheGamesTime() {
        startTheRoute();
        standStillOnTheRoute(LEADER);
        assertEquals(Mode.NO_WAY, round.mode());

        now = StuckSteps.FORGET_AFTER_TICKS - 1;
        callsUntilItSearchesAgain(LEADER);
        assertEquals(Mode.NO_WAY, round.mode());

        now = StuckSteps.FORGET_AFTER_TICKS;
        callsUntilItSearchesAgain(LEADER);
        assertEquals(Mode.ON_ROUTE, round.mode());
    }

    /**
     * R6. A step that needs a jump, near its middle (less than 1.2 across): it jumps, with headway too. The way
     * goes up onto the platform. Catches a copy that jumps only with no headway.
     */
    @Test
    void jumpsOntoAStepThatNeedsAJumpWhenItIsLessThan1Point2AcrossFromItsMiddle() {
        raised();
        walk(RAISED_LEADER);

        Stride stride = walk(RAISED_LEADER);

        assertEquals(at(0.5, 2.0, 1.5), stride.aim());
        assertTrue(stride.jump());
    }

    /**
     * R6. A step that needs a jump, 1.4 across from its middle: no jump with headway, a jump with none. Catches a
     * copy that jumps from any distance, or never.
     */
    @Test
    void jumpsFarFromAStepThatNeedsAJumpOnlyWhenItMakesNoHeadway() {
        raised();
        walk(RAISED_LEADER);
        body.moveTo(0.5, 1.0, 0.1);

        Stride moving = walk(RAISED_LEADER);
        Stride stuck = walkWithNoHeadway(RAISED_LEADER);

        assertFalse(moving.jump());
        assertTrue(stuck.jump());
    }

    /**
     * R6. A step that needs no jump, 1.0 across from its middle (near), and no headway: no jump. Being near is not
     * enough. Catches a copy that jumps when it is near, or when it makes no headway, whatever the step.
     */
    @Test
    void doesNotJumpOnAStepThatNeedsNoneNearOrStuck() {
        raised();
        walk(RAISED_LEADER);
        body.moveTo(0.5, 2.0, 1.5);

        Stride near = walk(RAISED_LEADER);
        Stride stuck = walkWithNoHeadway(RAISED_LEADER);

        assertEquals(at(1.5, 2.0, 1.5), near.aim());
        assertFalse(near.jump());
        assertFalse(stuck.jump());
    }

    // B: walking back.

    /**
     * B1. Less than 0.2 across from the middle of the cell, standing: it searches. Catches a copy that waits longer.
     */
    @Test
    void walkingBackItSearchesOnceItStandsLessThanTwoTenthsFromTheMiddleOfTheCell() {
        pressedIntoAFence();
        walk(LEADER);
        assertEquals(Mode.BACK, round.mode());

        body.moveTo(1.29, 1.0, 0.5);
        Stride short_ = walk(LEADER);
        assertEquals(Mode.BACK, round.mode());
        assertEquals(at(1.5, 1.0, 0.5), short_.aim());
        assertEquals(0, round.searches());

        body.moveTo(1.31, 1.0, 0.5);
        walk(LEADER);
        assertEquals(Mode.ON_ROUTE, round.mode());
        assertEquals(1, round.searches());
    }

    /**
     * B2. More than 40 ticks, standing in a cell but not near its middle: it searches, on the 41st call. Catches a
     * copy that gives up with no way, or at 40.
     */
    @Test
    void walkingBackForMoreThanFortyTicksItSearchesIfItStands() {
        pressedIntoAFence();
        walk(LEADER);
        body.moveTo(1.0, 1.0, 0.5);

        for (int tick = 1; tick <= 40; tick++) {
            walk(LEADER);
        }
        assertEquals(Mode.BACK, round.mode());
        assertEquals(0, round.searches());

        walk(LEADER);
        assertEquals(Mode.ON_ROUTE, round.mode());
        assertEquals(1, round.searches());
    }

    /**
     * B3. More than 40 ticks, and its middle still where it cannot stand: no way, with the table's words. Catches a
     * copy that searches from there, or that goes on walking back.
     */
    @Test
    void walkingBackForMoreThanFortyTicksItSaysSoIfItDoesNotStand() {
        pressedIntoAFence();
        walk(LEADER);

        for (int tick = 1; tick <= 40; tick++) {
            walk(LEADER);
        }
        assertEquals(Mode.BACK, round.mode());

        Stride stride = walk(LEADER);

        assertTrue(stride.stands());
        assertEquals(Mode.NO_WAY, round.mode());
        assertFalse(round.hasNoWayAtAll(), "it has not looked for a way");
        assertTrue(round.reason().startsWith("not back where it can stand after 40 ticks"), round.reason());
        assertEquals(0, round.searches());
    }

    /** B4. Walks at the cell's middle, with R6's jump rule: near a step that needs one it jumps. */
    @Test
    void walkingBackItWalksAtTheMiddleOfThatCellAndJumpsOnlyByTheRuleForARoute() {
        pressedIntoAFenceBesideABlock();
        body.moveTo(0.5, 1.0, 0.5);
        walk(LEADER);
        assertEquals(Mode.BACK, round.mode());

        Stride near = walk(LEADER);
        body.moveTo(0.2, 1.0, 0.5);
        Stride far = walk(LEADER);
        Stride farAndStuck = walkWithNoHeadway(LEADER);

        assertEquals(at(1.5, 2.0, 0.5), near.aim());
        assertTrue(near.jump());
        assertFalse(far.jump());
        assertTrue(farAndStuck.jump());
    }

    // W: no way, or behind.

    /**
     * W1. The leader has moved, so the wait goes back to 40 ticks, and the ticks already waited still count: after
     * 50 ticks of an 80 tick wait it searches at once. Catches a copy that does not go back, or starts the count
     * over.
     */
    @Test
    void whenTheLeaderMovesTheWaitGoesBackToFortyAndTheTicksAlreadyWaitedCount() {
        islandWithNoWay();
        assertEquals(40, callsUntilItSearchesAgain(FAR_LEADER));
        for (int tick = 1; tick <= 50; tick++) {
            walk(FAR_LEADER);
        }
        assertEquals(2, round.searches());

        walk(at(14.5, 1.0, 0.5));

        assertEquals(3, round.searches());
    }

    /** W2. Catches a copy that waits one tick more or less than 40. */
    @Test
    void searchesAgainOnTheFortiethTickAfterItsLastSearch() {
        islandWithNoWay();

        assertEquals(40, callsUntilItSearchesAgain(FAR_LEADER));
    }

    /** W3. Catches a copy that searches sooner, or moves, while it waits. */
    @Test
    void standsWhileTheWaitIsNotUp() {
        islandWithNoWay();

        for (int tick = 1; tick <= 39; tick++) {
            assertTrue(walk(FAR_LEADER).stands());
            assertEquals(Mode.NO_WAY, round.mode());
        }
        assertEquals(1, round.searches());
    }

    // X: a search.

    /**
     * X1. In the air with nowhere to land, from a route whose leader has moved: it stands, the mode stays, and no
     * search is counted. Catches a copy that walks back, goes straight, or changes the mode.
     */
    @Test
    void inTheAirWithNowhereToLandASearchStandsAndTheModeStays() {
        startTheRoute();
        body.moveTo(2.5, 20.0, 0.5);
        body.onTheGround = false;

        Stride stride = walk(at(9.5, 1.0, 0.5));

        assertTrue(stride.stands());
        assertEquals(Mode.ON_ROUTE, round.mode());
        assertEquals(1, round.searches());
    }

    /**
     * X2. Walking back goes to the cell it last stood in, if a body can still stand there, though the nearest is
     * another (cell 0, which is as near as cell 2 and has the lower x). Catches a copy that takes the nearest.
     */
    @Test
    void pressedIntoAFenceItWalksBackToTheCellItLastStoodIn() {
        corridor();
        body.moveTo(2.5, 1.0, 0.5);
        round.noteWhereItStands();
        body.moveTo(1.5, 1.0, 0.5);
        blocks.block(1, 1, 0, BlockWorld.FENCE);
        round.noteWhereItStands();

        Stride stride = walk(LEADER);

        assertEquals(Mode.BACK, round.mode());
        assertEquals(at(2.5, 1.0, 0.5), stride.aim());
    }

    /** X2. With no cell remembered it walks to the nearest it can get to. Catches a copy that has no way then. */
    @Test
    void pressedIntoAFenceWithNoCellRememberedItWalksToTheNearestItCanGetTo() {
        corridor();
        body.moveTo(1.5, 1.0, 0.5);
        blocks.block(1, 1, 0, BlockWorld.FENCE);

        Stride stride = walk(LEADER);

        assertEquals(Mode.BACK, round.mode());
        assertEquals(at(0.5, 1.0, 0.5), stride.aim());
    }

    /**
     * X2. The cell it last stood in is no longer one a body can stand in (its floor is gone): the nearest instead.
     * Catches a copy that walks back to the cell without asking.
     */
    @Test
    void pressedIntoAFenceItWalksToTheNearestWhenTheCellItLastStoodInIsNoLongerOne() {
        corridor();
        body.moveTo(2.5, 1.0, 0.5);
        round.noteWhereItStands();
        blocks.remove(2, 0, 0);
        body.moveTo(1.5, 1.0, 0.5);
        blocks.block(1, 1, 0, BlockWorld.FENCE);
        round.noteWhereItStands();

        Stride stride = walk(LEADER);

        assertEquals(at(0.5, 1.0, 0.5), stride.aim());
    }

    /**
     * X2. The first stride back is an entry: with the walker saying no headway, on a step that needs a jump, 1.3
     * across from the cell's middle, it does not jump; on the next tick B4's rule holds and it jumps. Catches a copy
     * that hands on "no headway" at the start.
     */
    @Test
    void theFirstStrideBackIsAnEntryAndDoesNotJumpWhateverTheWalkerSays() {
        pressedIntoAFenceBesideABlock();
        body.moveTo(0.2, 1.0, 0.5);

        Stride first = walkWithNoHeadway(LEADER);
        Stride second = walkWithNoHeadway(LEADER);

        assertEquals(at(1.5, 2.0, 0.5), first.aim());
        assertFalse(first.jump());
        assertTrue(second.jump());
    }

    /**
     * X2. Nowhere to stand within reach: no way, with the table's words, and no search counted. Catches a copy that
     * stands with no reason, or counts a search.
     */
    @Test
    void pressedIntoAFenceWithNowhereToStandWithinReachItSaysSo() {
        island();
        blocks.block(0, 1, 0, BlockWorld.FENCE);

        Stride stride = walk(FAR_LEADER);

        assertTrue(stride.stands());
        assertEquals(Mode.NO_WAY, round.mode());
        assertTrue(round.reason().startsWith("nowhere it can stand within reach"), round.reason());
        assertEquals(0, round.searches());
    }

    /**
     * X2. With nowhere to go the wait's length does not change: it is 80 ticks before, and 80 after, so a search 80
     * ticks later is made, no sooner and no later. Catches a copy that counts it as a search that found nothing (160)
     * or starts the wait over (40).
     */
    @Test
    void withNowhereToGoTheLengthOfTheWaitDoesNotChange() {
        islandWithNoWay();
        assertEquals(40, callsUntilItSearchesAgain(FAR_LEADER));
        blocks.block(0, 1, 0, BlockWorld.FENCE);
        for (int tick = 1; tick <= 79; tick++) {
            walk(FAR_LEADER);
        }
        walk(FAR_LEADER);
        assertTrue(round.reason().startsWith("nowhere it can stand within reach"), round.reason());
        assertEquals(2, round.searches());
        blocks.remove(0, 1, 0);

        for (int tick = 1; tick <= 79; tick++) {
            walk(FAR_LEADER);
        }
        assertEquals(2, round.searches());
        walk(FAR_LEADER);
        assertEquals(3, round.searches());
    }

    /**
     * X3. A leader beyond the search's reach and nothing nearer: behind, with the table's words, one search counted,
     * and a search that found nothing (the waits are 40, then 80). Catches a copy that says no way, or goes straight.
     */
    @Test
    void aLeaderBeyondReachWithNothingNearerLeavesItBehind() {
        island();

        Stride stride = walk(OUT_OF_SEARCH_REACH);

        assertTrue(stride.stands());
        assertEquals(Mode.BEHIND, round.mode());
        assertTrue(round.hasNoWayAtAll());
        assertTrue(round.reason().startsWith("no way nearer after looking at 1 cells"), round.reason());
        assertEquals(1, round.searches());
        assertEquals(40, callsUntilItSearchesAgain(OUT_OF_SEARCH_REACH));
        assertEquals(80, callsUntilItSearchesAgain(OUT_OF_SEARCH_REACH));
    }

    /**
     * X4. The waits after searches in a row that find nothing: 40, 80, 160, 320, and 400 from the fifth. Catches a
     * copy that does not double, or does not stop at 400.
     */
    @Test
    void noRouteIsNoWayAndTheWaitDoublesFromFortyUpToFourHundred() {
        islandWithNoWay();
        assertTrue(round.hasNoWayAtAll());
        assertTrue(round.reason().startsWith("no route after looking at 1 cells"), round.reason());

        List<Integer> waits = List.of(
                callsUntilItSearchesAgain(FAR_LEADER), callsUntilItSearchesAgain(FAR_LEADER),
                callsUntilItSearchesAgain(FAR_LEADER), callsUntilItSearchesAgain(FAR_LEADER),
                callsUntilItSearchesAgain(FAR_LEADER), callsUntilItSearchesAgain(FAR_LEADER));

        assertEquals(List.of(40, 80, 160, 320, 400, 400), waits);
    }

    /**
     * X5. Out of budget: a floor wider than a search looks, and a leader two blocks up on a ledge of 21 by 21 cells, too
     * many to see from there that it is shut in. It looks at as many cells as the budget allows
     * ({@link WayFinder#MOST_EXPANDED}, and {@link WayFinder#MOST_FROM_THE_GOAL} from the leader's side) and says so; one
     * more search that found nothing (40, then 80). Catches a copy that says no route, or does not count the search that
     * found nothing.
     */
    @Test
    void outOfBudgetIsNoWayAndTheWaitDoubles() {
        blocks.floor(-32, -32, 32, 32).fill(6, 1, -10, 26, 2, 10);
        Position onTheLedge = at(16.5, 3.0, 0.5);

        walkWithNoHeadway(onTheLedge);

        assertEquals(Mode.NO_WAY, round.mode());
        int most = WayFinder.MOST_EXPANDED + WayFinder.MOST_FROM_THE_GOAL;
        assertTrue(round.reason().startsWith("out of budget after looking at " + most + " cells"), round.reason());
        assertEquals(1, round.searches());
        assertEquals(40, callsUntilItSearchesAgain(onTheLedge));
        assertEquals(80, callsUntilItSearchesAgain(onTheLedge));
    }

    /**
     * X4, a leader no cell near whom can be stood in, 4 blocks above a wide floor: no way at all, as before, but after
     * 64 cells and not the whole budget. Catches a copy that searches without the look from the leader's side.
     */
    @Test
    void aLeaderInTheAirIsNoWayAfterAFewCells() {
        blocks.floor(-32, -32, 32, 32);

        walkWithNoHeadway(at(4.5, 5.0, 0.5));

        assertEquals(Mode.NO_WAY, round.mode());
        assertTrue(round.hasNoWayAtAll());
        assertTrue(round.reason().startsWith("no route after looking at 64 cells"), round.reason());
    }

    /**
     * X6. The search ends where it stands: it walks straight, to the middle of the cell it is in (not at the leader,
     * not where the body is), with no jump, and the wait goes back to 40. The wait was 80 before; after a search
     * that finds nothing again it is 40, where a wait that had not gone back would be 160. Catches a copy that aims
     * at the leader or at the body, jumps, stands, or leaves the wait as it was.
     */
    @Test
    void aSearchThatEndsWhereItStandsWalksStraightToTheMiddleOfItsCellAndTheWaitGoesBackToForty() {
        blocks.floor(0, 0, 0, 0);
        blocks.floor(8, 0, 9, 0);
        // 2.475 across from the middle of cell 8, within the 2.5 that a search looks for, and 3.04 from the body there.
        // From the middle of cell 0, half a block along that slant is still in cell 0: only no headway makes it search.
        Position leader = at(10.25, 1.0, 2.25);
        walkWithNoHeadway(leader);
        assertEquals(Mode.NO_WAY, round.mode());
        assertEquals(40, callsUntilItSearchesAgain(leader));
        body.moveTo(8.1, 1.0, 0.1);
        for (int tick = 1; tick <= 79; tick++) {
            walk(leader);
        }

        Stride stride = walkWithNoHeadway(leader);

        assertEquals(Mode.STRAIGHT, round.mode());
        assertEquals(at(8.5, 1.0, 0.5), stride.aim());
        assertFalse(stride.jump());
        assertEquals(3, round.searches());
        body.moveTo(0.5, 1.0, 0.5);
        walkWithNoHeadway(leader);
        assertEquals(Mode.NO_WAY, round.mode());
        assertEquals(40, callsUntilItSearchesAgain(leader));
    }

    /**
     * X7. The search finds a way: it is on the route, at its first cell, and the wait goes back to 40 (it was 80;
     * the next search that finds nothing is the first of a row again, 40, not 160). Catches a copy that does not go on
     * the route, or leaves the wait as it was.
     */
    @Test
    void aSearchThatFindsAWayIsOnTheRouteAtItsFirstCellAndTheWaitGoesBackToForty() {
        island();
        walk(RAISED_LEADER);
        assertEquals(40, callsUntilItSearchesAgain(RAISED_LEADER));
        blocks.floor(1, 0, 9, 0);
        for (int tick = 1; tick <= 79; tick++) {
            walk(RAISED_LEADER);
        }

        Stride stride = walk(RAISED_LEADER);

        assertEquals(Mode.ON_ROUTE, round.mode());
        assertEquals(at(1.5, 1.0, 0.5), stride.aim());
        for (int x = 1; x <= 9; x++) {
            blocks.remove(x, 0, 0);
        }
        walk(at(14.5, 1.0, 0.5));
        assertEquals(Mode.NO_WAY, round.mode());
        assertEquals(40, callsUntilItSearchesAgain(at(14.5, 1.0, 0.5)));
    }

    /**
     * X7. The first stride on a route is an entry: it makes no jump on a step that needs one, 1.4 across from the
     * cell's middle, though the walker says no headway; on the next tick R6 holds. Catches a copy that hands on "no
     * headway".
     */
    @Test
    void theFirstStrideOnARouteIsAnEntryAndDoesNotJumpWhateverTheWalkerSays() {
        raised();
        body.moveTo(0.5, 1.0, 0.1);

        Stride first = walkWithNoHeadway(RAISED_LEADER);
        Stride second = walkWithNoHeadway(RAISED_LEADER);

        assertEquals(Mode.ON_ROUTE, round.mode());
        assertEquals(at(0.5, 2.0, 1.5), first.aim());
        assertFalse(first.jump());
        assertTrue(second.jump());
    }

    // E: any mode.

    /** E1. Catches a copy that stays on its route, or loses the reason. */
    @Test
    void toldItsLeaderIsOutOfEveryReachItIsBehindWithThatReason() {
        startTheRoute();

        round.leftBehind("its owner is in another world");

        assertEquals(Mode.BEHIND, round.mode());
        assertEquals("its owner is in another world", round.reason());
    }

    /** E2. Asked for a stride again after E1: straight at the leader, as in Straight. */
    @Test
    void behindBecauseOfE1ItWalksStraightAgainWhenAskedForAStride() {
        corridor();
        round.leftBehind("its owner is far away");

        Stride stride = walk(LEADER);

        assertEquals(Mode.STRAIGHT, round.mode());
        assertEquals(LEADER, stride.aim());
        assertEquals(0, round.searches());
    }

    /** E3. The route is forgotten. Catches a copy that goes on along it. */
    @Test
    void whenTheWalkEndsTheRouteIsForgottenAndItWalksStraight() {
        startTheRoute();

        round.forget();

        assertEquals(Mode.STRAIGHT, round.mode());
        assertEquals(LEADER, walk(LEADER).aim());
    }

    /**
     * E3. The wait starts over, and the step it was last stuck on is forgotten (a reason no longer names it), but
     * the step stays left out. On the row, stuck once, the search finds no way and the reason names the step; after
     * the walk ends the search is made again and finds none (the step is still left out), and the wait is 40, not 80.
     */
    @Test
    void whenTheWalkEndsTheWaitAndTheLastStuckStepStartOverAndTheStepsLeftOutStayLeftOut() {
        startTheRoute();
        standStillOnTheRoute(LEADER);
        String stuckStep = new Step(new Cell(0, 1, 0), new Cell(1, 1, 0)).describe();
        assertTrue(round.reason().contains(stuckStep), round.reason());
        assertEquals(40, callsUntilItSearchesAgain(LEADER));
        assertEquals(Mode.NO_WAY, round.mode());

        round.forget();
        walkWithNoHeadway(LEADER);

        assertEquals(Mode.NO_WAY, round.mode());
        assertTrue(round.reason().startsWith("no route after looking at 1 cells"), round.reason());
        assertFalse(round.reason().contains(stuckStep), round.reason());
        assertEquals(40, callsUntilItSearchesAgain(LEADER));
    }

    /**
     * E3. The count of stuck routes starts over: four are stuck, the walk ends, and the next stuck route is the first
     * again, not the fifth. Catches a copy that keeps the count.
     */
    @Test
    void whenTheWalkEndsTheCountOfStuckRoutesStartsOver() {
        field();
        walkWithNoHeadway(FAR_LEADER);
        for (int stuck = 1; stuck <= 4; stuck++) {
            standStillOnTheRoute(FAR_LEADER);
        }

        round.forget();
        walkWithNoHeadway(FAR_LEADER);
        standStillOnTheRoute(FAR_LEADER);

        assertEquals(Mode.ON_ROUTE, round.mode());
    }

    /**
     * E4. Put somewhere: where it last stood is forgotten, so it walks to the nearest cell (0) and not back to the
     * one it stood in (2). Catches a copy that keeps the cell.
     */
    @Test
    void putSomewhereItForgetsWhereItLastStood() {
        corridor();
        body.moveTo(2.5, 1.0, 0.5);
        round.noteWhereItStands();
        body.moveTo(1.5, 1.0, 0.5);
        blocks.block(1, 1, 0, BlockWorld.FENCE);

        round.put();
        round.noteWhereItStands();
        Stride stride = walk(LEADER);

        assertEquals(at(0.5, 1.0, 0.5), stride.aim());
    }

    /** E4. And then as E3: the route is forgotten. */
    @Test
    void putSomewhereItForgetsItsRouteToo() {
        startTheRoute();

        round.put();

        assertEquals(Mode.STRAIGHT, round.mode());
    }

    // N1: where it last stood.

    /**
     * N1. In a cell where it cannot stand the memory stays: it stood in cell 2, then 1.0 across in cell 1, which has
     * a fence now. Catches a copy that remembers the cell it cannot stand in (it would go to the nearest, cell 0).
     */
    @Test
    void inACellWhereItCannotStandItKeepsTheCellItLastStoodIn() {
        corridor();
        body.moveTo(2.5, 1.0, 0.5);
        round.noteWhereItStands();
        body.moveTo(1.5, 1.0, 0.5);
        blocks.block(1, 1, 0, BlockWorld.FENCE);
        round.noteWhereItStands();

        Stride stride = walk(LEADER);

        assertEquals(at(2.5, 1.0, 0.5), stride.aim());
    }

    /**
     * N1. Moved more than 1 block across since the last look, it was put there and the memory is forgotten, before
     * the look at its own cell. Catches a copy that does not forget (it would walk back to cell 2).
     */
    @Test
    void movedMoreThanABlockBetweenTwoLooksItWasPutThereAndForgetsWhereItStood() {
        corridor();
        body.moveTo(2.5, 1.0, 0.5);
        round.noteWhereItStands();
        body.moveTo(0.5, 1.0, 0.5);
        blocks.block(0, 1, 0, BlockWorld.FENCE);
        round.noteWhereItStands();

        Stride stride = walk(LEADER);

        assertEquals(at(1.5, 1.0, 0.5), stride.aim());
    }

    // T: turns for the search among companions (docs/search-cost-design.md, section 6; WayTurns).

    /** This round shares the server's turns with five others who have asked on this tick already. */
    private WayTurns turnsWithFiveAheadOnThisTick() {
        WayTurns turns = new WayTurns(serverTick::get);
        round = new WayRound(body, ground, () -> now, turns);
        return turns;
    }

    private static void fiveAskedAlready(WayTurns turns) {
        for (int i = 0; i < WayTurns.MOST_AT_ONCE; i++) {
            assertTrue(turns.take(new Object()));
        }
    }

    /**
     * T1. Its turn does not come on this tick: no search is made, it is not "no way" (an island has none) and not
     * "behind", it is still walking, and the next tick it searches and finds the island has none. Catches a copy that
     * searches anyway, or says "no way" for the wait.
     */
    @Test
    void whenItIsNotItsTurnItDoesNotSearchAndIsNotWithoutAWay() {
        island();
        WayTurns turns = turnsWithFiveAheadOnThisTick();
        fiveAskedAlready(turns);

        Stride stride = walk(FAR_LEADER);

        assertTrue(stride.stands());
        assertTrue(round.isWaitingForATurn());
        assertEquals(0, round.searches());
        assertEquals(Mode.STRAIGHT, round.mode());
        assertFalse(round.hasNoWayAtAll());
        serverTick.incrementAndGet();
        walk(FAR_LEADER);
        assertFalse(round.isWaitingForATurn());
        assertEquals(1, round.searches());
        assertEquals(Mode.NO_WAY, round.mode());
    }

   /** Bodies of others that asked before this one and keep asking each tick, as companions waiting for a search do. */
    private static final class Crowd {
        private final java.util.List<Object> waiting = new java.util.ArrayList<>();
        private final WayTurns turns;

        Crowd(WayTurns turns, int size) {
            this.turns = turns;
            for (int i = 0; i < size; i++) {
                waiting.add(new Object());
            }
        }

        void ask() {
            waiting.removeIf(turns::take);
        }

        boolean isDone() {
            return waiting.isEmpty();
        }
    }

    /**
     * T2. A wait is no failed search: refused for 50 ticks or more when its wait was due, it does not double the wait
     * that doubles after each search that found nothing: the second search's wait is 80 ticks, not 160 or more.
     * Catches a copy that counts a refusal as a search that found nothing.
     */
    @Test
    void aRefusalIsNoSearchThatFoundNothingAndTheWaitDoesNotDouble() {
        island();
        WayTurns turns = new WayTurns(serverTick::get);
        round = new WayRound(body, ground, () -> now, turns);
        walk(FAR_LEADER); // the first search: nothing; the next wait is 40 ticks
        Crowd crowd = new Crowd(turns, 300);
        crowd.ask();
        for (int tick = 0; tick < 39; tick++) {
            walk(FAR_LEADER);
        }
        int refused = 0;
        while (round.searches() == 1) {
            serverTick.incrementAndGet();
            crowd.ask();
            walk(FAR_LEADER);
            if (round.isWaitingForATurn()) {
                refused++;
                assertEquals(Mode.NO_WAY, round.mode());
            }
        }
        assertTrue(refused >= 50, "refused ticks: " + refused);
        assertEquals(2, round.searches());
        for (int tick = 0; tick < 79; tick++) {
            walk(FAR_LEADER);
        }
        assertEquals(2, round.searches());
        walk(FAR_LEADER);
        assertEquals(3, round.searches());
    }

    /**
     * T3. A stuck route that is refused is charged once, when its turn comes: ten refused ticks or more after three
     * stuck routes, and the one that is let in, make the fourth, not the fifth. Catches a copy that counts each
     * refusal.
     */
    @Test
    void aStuckRouteThatWaitsForItsTurnIsCountedOnceWhenTheTurnComes() {
        field();
        WayTurns turns = new WayTurns(serverTick::get);
        round = new WayRound(body, ground, () -> now, turns);
        walkWithNoHeadway(FAR_LEADER);
        for (int stuck = 1; stuck <= 3; stuck++) {
            serverTick.incrementAndGet();
            standStillOnTheRoute(FAR_LEADER);
        }
        serverTick.incrementAndGet();
        for (int tick = 0; tick < 40; tick++) { // the 40 ticks a cell may take
            walk(FAR_LEADER);
        }
        Crowd crowd = new Crowd(turns, 80);
        int searches = round.searches();
        int refused = 0;
        while (round.searches() == searches) {
            serverTick.incrementAndGet();
            crowd.ask();
            walk(FAR_LEADER);
            if (round.isWaitingForATurn()) {
                refused++;
                assertEquals(Mode.ON_ROUTE, round.mode());
            }
        }
        assertTrue(refused >= 10, "refused ticks: " + refused);
        assertEquals(Mode.ON_ROUTE, round.mode());

        serverTick.incrementAndGet();
        standStillOnTheRoute(FAR_LEADER); // the fifth stuck route in all: now it has no way
        assertEquals(Mode.NO_WAY, round.mode());
        assertTrue(round.reason().startsWith("stuck on 5 routes in a row"), round.reason());
    }

    /** T4. Leaving frees its place at once. */
    @Test
    void forgettingGivesUpItsPlaceInTheQueue() {
        island();
        WayTurns turns = turnsWithFiveAheadOnThisTick();
        fiveAskedAlready(turns);
        walk(FAR_LEADER);
        assertEquals(1, turns.waiting());

        round.forget();

        assertEquals(0, turns.waiting());
        assertFalse(round.isWaitingForATurn());
    }

    /**
     * T5. On a route, with its leader moved, and not its turn: no search, and it walks on along its route (a stride
     * onto the next cell, not standing), the mode still the route's. Catches a copy that searches anyway, or one that
     * stands.
     */
    @Test
    void onARouteWithItsLeaderMovedAndNotItsTurnItWalksOnAlongTheRoute() {
        field();
        WayTurns turns = new WayTurns(serverTick::get);
        round = new WayRound(body, ground, () -> now, turns);
        walkWithNoHeadway(FAR_LEADER);
        assertEquals(Mode.ON_ROUTE, round.mode());
        int searches = round.searches();
        serverTick.incrementAndGet();
        new Crowd(turns, 80).ask();

        Stride stride = walk(at(13.5, 1.0, 0.5)); // 3 blocks from where the way was searched for: moved

        assertTrue(round.isWaitingForATurn());
        assertFalse(stride.stands());
        assertEquals(Mode.ON_ROUTE, round.mode());
        assertEquals(searches, round.searches());
    }

    /**
     * T6. Walking back, at the end of its 40 ticks, short of its cell, with a full queue ahead: refused, it asks again
     * on the very next tick and each tick after, so it keeps its place before one that asks later, and searches when
     * its turn comes. Catches a copy that restarts its count (it does not ask for 41 ticks and its place lapses).
     */
    @Test
    void refusedWhileWalkingBackItAsksAgainOnTheNextTickAndKeepsItsPlace() {
        pressedIntoAFence();
        WayTurns turns = new WayTurns(serverTick::get);
        round = new WayRound(body, ground, () -> now, turns);
        walk(LEADER);
        body.moveTo(1.0, 1.0, 0.5);
        for (int tick = 1; tick <= 40; tick++) {
            walk(LEADER);
        }
        Crowd crowd = new Crowd(turns, 80);
        Object later = new Object();
        boolean laterStarted = false;
        int refused = 0;
        while (round.searches() == 0) {
            serverTick.incrementAndGet();
            crowd.ask();
            walk(LEADER);
            if (round.searches() == 0) {
                assertTrue(round.isWaitingForATurn(), "asks on every tick");
                refused++;
            }
            laterStarted |= turns.take(later) && round.searches() == 0;
            assertFalse(laterStarted, "one that asked later started first");
            assertTrue(refused < 40, "never let in");
        }
        assertTrue(refused >= 10, "refused ticks: " + refused);
        assertEquals(Mode.ON_ROUTE, round.mode());
    }

    /**
     * T7. The fifth stuck route in a row takes no turn: it says it has no way though it is not its turn, and makes no
     * search. Catches a copy that asks first and waits.
     */
    @Test
    void theGiveUpAfterTheLastStuckRouteTakesNoTurn() {
        field();
        WayTurns turns = new WayTurns(serverTick::get);
        round = new WayRound(body, ground, () -> now, turns);
        walkWithNoHeadway(FAR_LEADER);
        for (int stuck = 1; stuck <= 4; stuck++) {
            serverTick.incrementAndGet();
            standStillOnTheRoute(FAR_LEADER);
        }
        assertEquals(Mode.ON_ROUTE, round.mode());
        int searches = round.searches();
        serverTick.incrementAndGet();
        for (int tick = 0; tick < 40; tick++) {
            walk(FAR_LEADER);
        }
        new Crowd(turns, 80).ask();

        walk(FAR_LEADER);

        assertFalse(round.isWaitingForATurn());
        assertEquals(Mode.NO_WAY, round.mode());
        assertTrue(round.reason().startsWith("stuck on 5 routes in a row"), round.reason());
        assertEquals(searches, round.searches());
    }

    /** T8. Out of every reach, its place is freed at once. Catches a copy that keeps it. */
    @Test
    void leftBehindGivesUpItsPlaceInTheQueue() {
        island();
        WayTurns turns = turnsWithFiveAheadOnThisTick();
        fiveAskedAlready(turns);
        walk(FAR_LEADER);
        assertEquals(1, turns.waiting());

        round.leftBehind("its owner is in another world");

        assertEquals(0, turns.waiting());
        assertFalse(round.isWaitingForATurn());
    }

    /**
     * T9. One companion with a limited queue does stride for stride, and search for search, what it does with no
     * limit: across a field, with its leader moved on the way. Catches a copy that makes a lone body wait.
     */
    @Test
    void oneCompanionWithALimitedQueueDoesWhatItDoesWithNoLimit() {
        field();
        Walker other = new Walker();
        WayRound limited = new WayRound(body, ground, () -> now, new WayTurns(serverTick::get));
        WayRound unlimited = new WayRound(other, ground, () -> now);
        Position leader = FAR_LEADER;
        for (int tick = 0; tick < 150; tick++, serverTick.incrementAndGet()) {
            if (tick == 70) {
                leader = at(2.5, 1.0, 3.0);
            }
            other.moveTo(body.place);
            limited.noteWhereItStands();
            unlimited.noteWhereItStands();
            boolean blocked = tick % 25 == 24;
            Stride a = limited.stride(leader, STOP, blocked);
            Stride b = unlimited.stride(leader, STOP, blocked);
            assertEquals(b, a, "tick " + tick);
            assertEquals(unlimited.mode(), limited.mode(), "tick " + tick);
            assertEquals(unlimited.searches(), limited.searches(), "tick " + tick);
            assertFalse(limited.isWaitingForATurn());
            if (!a.stands()) {
                double dx = a.aim().x() - body.place.x();
                double dz = a.aim().z() - body.place.z();
                double length = Math.max(Math.sqrt(dx * dx + dz * dz), 1.0E-9);
                double step = Math.min(0.2, length);
                body.moveTo(body.place.x() + dx / length * step, body.place.y(), body.place.z() + dz / length * step);
            }
        }
        assertTrue(limited.searches() > 0);
    }
}
