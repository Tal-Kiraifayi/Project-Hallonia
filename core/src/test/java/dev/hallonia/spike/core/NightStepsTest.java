package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.hallonia.spike.core.WayRound.Mode;
import dev.hallonia.spike.core.WayRound.Stride;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * {@link NightSteps}, the rule of issue 458 (docs/search-cost-design.md, section 5): a step that made a search is the
 * last of its tick, unless it said the tick was enough. The expected values are the design's: with a wall that cuts two
 * beds and four posts off from a large floor, one search a tick, six ticks, each place tried once; the real {@link
 * WayRound} makes the searches. A test that says "catches" names the broken copy that would make it fail.
 */
class NightStepsTest {
    private static final String WORLD = "world";
    private static final double STOP = 3.0;
    /** The steps of a tick, as {@code Sleep.MOST_STEPS_A_TICK}. */
    private static final int EIGHT = 8;
    /**
     * Two beds, then four posts, all behind the wall, in the row of the body and 4 blocks or more beyond the last cell
     * before the wall: no cell it can reach is nearer to any of them than the one it stands in, so a search finds no
     * way (a place off the row would let a search find a way towards it, along the wall).
     */
    private static final List<Position> PLACES = List.of(at(8.5, 1.0, 0.5), at(9.5, 1.0, 0.5),
            at(10.5, 1.0, 0.5), at(11.5, 1.0, 0.5), at(12.5, 1.0, 0.5), at(13.5, 1.0, 0.5));

    private final BlockWorld blocks = new BlockWorld();
    private final FakeGround ground = new FakeGround().with(WORLD, blocks);
    private final Standing[] standing = {new Standing(at(4.5, 1.0, 0.5), new Facing(0.0f, 0.0f))};
    private final WalkingBody body = new WalkingBody() {
        @Override
        public Standing standing() {
            return standing[0];
        }

        @Override
        public boolean isOnTheGround() {
            return true;
        }
    };
    private final WayRound round = new WayRound(body, ground, () -> 0L);

    private static Position at(double x, double y, double z) {
        return new Position(WORLD, x, y, z);
    }

    /**
     * The night's walk as {@code Sleep} takes it, reduced to its searches: a step with nothing chosen chooses the next
     * place and asks nothing of the way; a step with a place walks to it, which searches, and a place with no way is
     * tried and left. When all are tried the step is enough for the tick.
     */
    private final class Night {
        private int next;
        private Position goal;
        private final List<Position> tried = new ArrayList<>();
        private final List<Integer> searchesInATick = new ArrayList<>();

        boolean step() {
            if (goal == null) {
                if (next >= PLACES.size()) {
                    return true;
                }
                goal = PLACES.get(next++);
                round.forget();
                return false;
            }
            round.noteWhereItStands();
            round.stride(goal, STOP, false);
            if (round.mode() == Mode.NO_WAY || round.mode() == Mode.BEHIND) {
                tried.add(goal);
                goal = null;
                return false;
            }
            return true;
        }

        /** One tick as {@code Sleep.tick} takes it: the steering is stopped, and forgets its way, when not enough. */
        void tick() {
            int before = round.searches();
            if (!NightSteps.take(EIGHT, round::searches, this::step)) {
                round.forget();
            }
            searchesInATick.add(round.searches() - before);
        }
    }

    /** A large floor, 25 across and 41 deep, a wall of stone across it with no gap, and floor behind the wall. */
    private void wallAcrossALargeFloor() {
        blocks.floor(-20, -20, 4, 20);
        blocks.fill(5, 1, -20, 5, 3, 20);
        blocks.floor(6, -20, 14, 20);
    }

    /**
     * The design's first unit case: a wall cuts two beds and four posts off from a large floor. One search a tick, six
     * ticks, each place tried once, in the order chosen. Catches a loop that goes on after a search (the first tick
     * would make several), and one that skips a place (fewer than six places tried).
     */
    @Test
    void aWallCutsSixPlacesOffAndEachTickMakesOneSearch() {
        wallAcrossALargeFloor();
        Night night = new Night();

        for (int tick = 1; tick <= 6; tick++) {
            night.tick();
        }

        assertEquals(List.of(1, 1, 1, 1, 1, 1), night.searchesInATick);
        assertEquals(PLACES, night.tried);
        assertEquals(6, round.searches());
        night.tick();
        assertEquals(0, night.searchesInATick.get(6));
        assertEquals(6, round.searches());
    }

    /**
     * The design's second unit case: a step with no search does not end the tick. Three steps without one, then one
     * that is enough: all four are taken in one tick. Catches a loop that ends the tick after every step (each step
     * would cost a tick).
     */
    @Test
    void aStepWithoutASearchDoesNotEndTheTick() {
        int[] taken = {0};

        boolean enough = NightSteps.take(EIGHT, () -> 0, () -> ++taken[0] == 4);

        assertTrue(enough);
        assertEquals(4, taken[0]);
    }

    /** With no step enough and none searching, all eight are taken and the caller stops the steering. */
    @Test
    void stepsWithNoSearchRunOutAtEight() {
        int[] taken = {0};

        boolean enough = NightSteps.take(EIGHT, () -> 0, () -> {
            taken[0]++;
            return false;
        });

        assertFalse(enough);
        assertEquals(EIGHT, taken[0]);
    }

    /** A step that searched and failed is the last: the second is not taken, and the caller stops the steering. */
    @Test
    void aStepThatSearchedAndSaidNotEnoughIsTheLast() {
        int[] searches = {0};
        int[] taken = {0};

        boolean enough = NightSteps.take(EIGHT, () -> searches[0], () -> {
            taken[0]++;
            searches[0]++;
            return false;
        });

        assertFalse(enough);
        assertEquals(1, taken[0]);
    }

    /**
     * Ysera's reading: a step that searched and said the tick was enough ends it as it always did, with no stop. A
     * successful detour that needs a jump: the route is live after the tick and the first search is not made again.
     * Catches a rule that stops the steering after every search: the stop forgets the route and its jump. It does
     * not cover the call in {@code Sleep.tick}: this test plays the caller itself; the server check
     * {@code sleep_found_way_with_a_jump_keeps_its_route} runs the real {@code Sleep}.
     */
    @Test
    void aSuccessfulDetourWithAJumpKeepsItsRouteAndDoesNotSearchAgain() {
        blocks.floor(0, 0, 0, 0);
        blocks.fill(0, 1, 1, 8, 1, 1);
        standing[0] = new Standing(at(0.5, 1.0, 0.5), new Facing(0.0f, 0.0f));
        Position leader = at(9.5, 1.0, 0.5);
        round.noteWhereItStands();
        boolean[] stopped = {false};
        Stride[] first = {null};

        boolean enough = NightSteps.take(EIGHT, round::searches, () -> {
            first[0] = round.stride(leader, STOP, false);
            return round.mode() == Mode.ON_ROUTE;
        });
        if (!enough) {
            round.forget();
            stopped[0] = true;
        }

        assertFalse(stopped[0]);
        assertEquals(at(0.5, 2.0, 1.5), first[0].aim());
        assertTrue(first[0].jump());
        assertEquals(1, round.searches());
        assertEquals(Mode.ON_ROUTE, round.mode());
        Stride next = round.stride(leader, STOP, false);
        assertEquals(1, round.searches());
        assertEquals(at(0.5, 2.0, 1.5), next.aim());
        assertTrue(next.jump());
    }
}
