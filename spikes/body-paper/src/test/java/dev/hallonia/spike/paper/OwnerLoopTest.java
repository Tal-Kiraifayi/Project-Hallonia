package dev.hallonia.spike.paper;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/** Expected values worked out by hand from the rule in {@link OwnerLoop}, not from running it. */
class OwnerLoopTest {
    private static final double[][] RECTANGLE = {{0, 0}, {4, 0}, {4, 2}, {0, 2}};

    @Test
    void aWholeLoopTakesTheWalkingTicksAndFourPauses() {
        // Sides 4, 2, 4, 2 at step 1: 4 + 2 + 4 + 2 walking ticks, plus 4 pauses of 3.
        assertEquals(24, new OwnerLoop(RECTANGLE, 1.0, 3).cycleTicks());
    }

    @Test
    void itWalksAtTheStepStandsInThePauseAndTurnsTheCorner() {
        OwnerLoop loop = new OwnerLoop(RECTANGLE, 1.0, 3);
        assertArrayEquals(new double[] {0, 0}, loop.at(0), 1e-9);
        assertArrayEquals(new double[] {4, 0}, loop.at(4), 1e-9);
        assertArrayEquals(new double[] {4, 0}, loop.at(7), 1e-9);
        assertArrayEquals(new double[] {4, 1}, loop.at(8), 1e-9);
        assertArrayEquals(new double[] {4, 2}, loop.at(9), 1e-9);
        assertArrayEquals(new double[] {3, 2}, loop.at(13), 1e-9);
        assertArrayEquals(new double[] {0, 1}, loop.at(20), 1e-9);
    }

    @Test
    void theLoopStartsOverAfterTheLastPause() {
        OwnerLoop loop = new OwnerLoop(RECTANGLE, 1.0, 3);
        assertArrayEquals(new double[] {0, 0}, loop.at(24), 1e-9);
        assertArrayEquals(new double[] {1, 0}, loop.at(25), 1e-9);
    }

    @Test
    void aStepThatDoesNotDivideTheSideStopsOnTheCorner() {
        // Side 4 at step 1.5 takes 3 ticks: 1.5, 3, then the corner at 4.
        OwnerLoop loop = new OwnerLoop(RECTANGLE, 1.5, 0);
        assertArrayEquals(new double[] {1.5, 0}, loop.at(1), 1e-9);
        assertArrayEquals(new double[] {3, 0}, loop.at(2), 1e-9);
        assertArrayEquals(new double[] {4, 0}, loop.at(3), 1e-9);
    }
}
