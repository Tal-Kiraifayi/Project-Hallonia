package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashMap;
import java.util.Map;
import java.util.OptionalDouble;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** What {@link RememberedTerrain} keeps, for how long, and under which key. */
class RememberedTerrainTest {
    private static final Cell START = new Cell(0, 1, 0);

    private static Destination cell(int x, int y, int z) {
        return Destination.near(x + 0.5, y, z + 0.5, 0.0, 0);
    }

    /** Passes every question to a world and counts each one, by the question's own words. */
    private static final class Counting implements Terrain {
        final Terrain world;
        final Map<String, Integer> asked = new HashMap<>();

        Counting(Terrain world) {
            this.world = world;
        }

        private void count(String question) {
            asked.merge(question, 1, Integer::sum);
        }

        int mostAskedOfOne() {
            return asked.values().stream().mapToInt(Integer::intValue).max().orElse(0);
        }

        @Override
        public OptionalDouble standingHeight(int x, int y, int z) {
            count("standing " + x + " " + y + " " + z);
            return world.standingHeight(x, y, z);
        }

        @Override
        public boolean hasRoom(int x, int y, int z) {
            count("room " + x + " " + y + " " + z);
            return world.hasRoom(x, y, z);
        }

        @Override
        public boolean hasRoomAcross(int x, int z, int dx, int dz, double feet) {
            count("across " + x + " " + z + " " + dx + " " + dz + " " + feet);
            return world.hasRoomAcross(x, z, dx, dz, feet);
        }

        @Override
        public boolean hasRoomFrom(double x, double z, Cell to, double feet) {
            return world.hasRoomFrom(x, z, to, feet);
        }

        @Override
        public int lowestHeight() {
            return world.lowestHeight();
        }

        @Override
        public boolean isWater(int x, int y, int z) {
            return world.isWater(x, y, z);
        }

        @Override
        public boolean isHarmful(int x, int y, int z) {
            return world.isHarmful(x, y, z);
        }

        @Override
        public boolean isInTheWay(int x, int y, int z) {
            return world.isInTheWay(x, y, z);
        }

        @Override
        public boolean hasRoomAt(int x, int z, double feet) {
            return world.hasRoomAt(x, z, feet);
        }
    }

    /** Fault: nothing remembered. Without memory the same open ground asks some questions many times over. */
    @Test
    void oneSearchAsksTheWorldForEachAnswerOnce() {
        BlockWorld world = new BlockWorld().floor(-6, -6, 6, 6);
        Counting without = new Counting(world);
        WayFinder.findWithoutMemory(without, START, cell(5, 1, 5), Set.of());
        assertTrue(without.mostAskedOfOne() > 1, "the premise: without memory a question is asked again");
        Counting with = new Counting(world);
        WayFinder.find(with, START, cell(5, 1, 5), Set.of());
        assertEquals(1, with.mostAskedOfOne(), with.asked.toString());
    }

    /** Fault: memory kept too long, from one search to the next. */
    @Test
    void aBlockChangedBetweenTwoSearchesChangesTheSecond() {
        BlockWorld world = new BlockWorld().floor(-2, -4, 12, 4);
        Route before = WayFinder.find(world, START, cell(10, 1, 0));
        assertEquals(10, before.steps().size());
        world.wall(5, -4, 5, 4);
        Route after = WayFinder.find(world, START, cell(10, 1, 0));
        assertEquals(Route.Outcome.NO_ROUTE, after.outcome());
        assertNotEquals(before, after);
    }

    /** Answers each edge by the parity below, "empty" and "no" to the rest; counts what it is asked. */
    private static class Edges implements Terrain {
        int asked;
        int standingAsked;
        int roomAsked;
        boolean throwOnce;

        @Override
        public boolean hasRoomAcross(int x, int z, int dx, int dz, double feet) {
            asked++;
            if (throwOnce) {
                throwOnce = false;
                throw new IllegalStateException("the world failed once");
            }
            return answer(x, z, dx, dz, feet);
        }

        @Override
        public OptionalDouble standingHeight(int x, int y, int z) {
            standingAsked++;
            return OptionalDouble.empty();
        }

        @Override
        public boolean hasRoom(int x, int y, int z) {
            roomAsked++;
            return false;
        }

        @Override
        public boolean hasRoomFrom(double x, double z, Cell to, double feet) {
            return false;
        }

        @Override
        public int lowestHeight() {
            return 0;
        }

        @Override
        public boolean isWater(int x, int y, int z) {
            return false;
        }

        @Override
        public boolean isHarmful(int x, int y, int z) {
            return false;
        }

        @Override
        public boolean isInTheWay(int x, int y, int z) {
            return false;
        }

        @Override
        public boolean hasRoomAt(int x, int z, double feet) {
            return false;
        }
    }

    /**
     * Fault: any part of the key left out (the column along x or z, the sign of either direction, the height, even to
     * the next double). The answer is the parity of five choices, so two edges that differ in one choice only always
     * answer differently. Each of the 32 is asked twice; the world must be asked 32 times, not more, not fewer.
     */
    @Test
    void oneEdgeInEveryMirroredFormAndAtNeighbouringHeightsIsThirtyTwoQuestions() {
        Edges world = new Edges();
        RememberedTerrain remembered = new RememberedTerrain(world);
        double[] heights = {1.0, Math.nextUp(1.0)};
        for (int round = 0; round < 2; round++) {
            for (int x : new int[] {0, 1}) {
                for (int z : new int[] {0, 1}) {
                    for (int dx : new int[] {1, -1}) {
                        for (int dz : new int[] {1, -1}) {
                            for (double feet : heights) {
                                assertEquals(answer(x, z, dx, dz, feet), remembered.hasRoomAcross(x, z, dx, dz, feet),
                                        "x " + x + " z " + z + " dx " + dx + " dz " + dz + " feet " + feet);
                            }
                        }
                    }
                }
            }
        }
        assertEquals(32, world.asked);
    }

    /** Fault: an empty answer or a "no" taken for "not asked yet", so the world is asked again every time. */
    @Test
    void anEmptyStandingHeightAndANoOfRoomAreAnswersToo() {
        Edges world = new Edges();
        RememberedTerrain remembered = new RememberedTerrain(world);
        for (int i = 0; i < 3; i++) {
            assertTrue(remembered.standingHeight(new Cell(1, 2, 3)).isEmpty());
            assertTrue(remembered.standingHeight(1, 2, 3).isEmpty());
            assertFalse(remembered.hasRoom(new Cell(1, 2, 3)));
            assertFalse(remembered.hasRoom(1, 2, 3));
        }
        assertEquals(1, world.standingAsked);
        assertEquals(1, world.roomAsked);
    }

    /** Fault: a failed question remembered, or the failure swallowed. The second try asks the world again. */
    @Test
    void aQuestionThatThrewIsAskedAgainAndThenRemembered() {
        Edges world = new Edges();
        world.throwOnce = true;
        RememberedTerrain remembered = new RememberedTerrain(world);
        assertThrows(IllegalStateException.class, () -> remembered.hasRoomAcross(0, 0, 1, 0, 1.0));
        assertEquals(answer(0, 0, 1, 0, 1.0), remembered.hasRoomAcross(0, 0, 1, 0, 1.0));
        assertEquals(answer(0, 0, 1, 0, 1.0), remembered.hasRoomAcross(0, 0, 1, 0, 1.0));
        assertEquals(2, world.asked);
    }

    private static boolean answer(int x, int z, int dx, int dz, double feet) {
        return (x == 1) ^ (z == 1) ^ (dx == 1) ^ (dz == 1) ^ (feet != 1.0);
    }
}
