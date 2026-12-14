package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * Expectations from Hallonia's own rule: a step it was stuck on is left out of its searches for 200 ticks, in the
 * world it was stuck in. A step names only cells, and the same cells in another world are another place.
 */
class StuckStepsTest {
    private static final String WORLD = "world";
    private static final String OTHER_WORLD = "world_nether";
    private static final Step ONE = new Step(new Cell(0, 1, 0), new Cell(1, 1, 0));
    private static final Step TWO = new Step(new Cell(1, 1, 0), new Cell(1, 1, 1));

    @Test
    void theNumber() {
        assertEquals(200, StuckSteps.FORGET_AFTER_TICKS);
    }

    @Test
    void aStepIsLeftOutForTwoHundredTicks() {
        StuckSteps stuck = new StuckSteps();
        stuck.remember(WORLD, ONE, 1_000);
        assertEquals(Set.of(ONE), stuck.leftOutAt(WORLD, 1_000));
        assertEquals(Set.of(ONE), stuck.leftOutAt(WORLD, 1_199));
        assertEquals(Set.of(), stuck.leftOutAt(WORLD, 1_200));
    }

    @Test
    void eachStepHasItsOwnTime() {
        StuckSteps stuck = new StuckSteps();
        stuck.remember(WORLD, ONE, 0);
        stuck.remember(WORLD, TWO, 100);
        assertEquals(Set.of(ONE, TWO), stuck.leftOutAt(WORLD, 150));
        assertEquals(Set.of(TWO), stuck.leftOutAt(WORLD, 250));
    }

    @Test
    void stuckAgainItIsLeftOutForLonger() {
        StuckSteps stuck = new StuckSteps();
        stuck.remember(WORLD, ONE, 0);
        stuck.remember(WORLD, ONE, 150);
        assertEquals(Set.of(ONE), stuck.leftOutAt(WORLD, 300));
    }

    @Test
    void nothingRememberedLeavesNothingOut() {
        assertEquals(Set.of(), new StuckSteps().leftOutAt(WORLD, 0));
    }

    @Test
    void aStepStuckOnInOneWorldIsNotLeftOutInAnother() {
        StuckSteps stuck = new StuckSteps();
        stuck.remember(WORLD, ONE, 0);
        assertEquals(Set.of(), stuck.leftOutAt(OTHER_WORLD, 50));
    }

    @Test
    void backInTheWorldItWasStuckInTheStepIsStillLeftOut() {
        StuckSteps stuck = new StuckSteps();
        stuck.remember(WORLD, ONE, 0);
        stuck.remember(OTHER_WORLD, TWO, 20);
        assertEquals(Set.of(TWO), stuck.leftOutAt(OTHER_WORLD, 50));
        assertEquals(Set.of(ONE), stuck.leftOutAt(WORLD, 100));
    }

    @Test
    void aStepSaysWhereItWasForTheLog() {
        assertEquals("0 1 0 to 1 1 0", ONE.describe());
    }
}
