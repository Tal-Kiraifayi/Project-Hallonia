package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Set;
import org.junit.jupiter.api.Test;

/** Expectations from Hallonia's own rule: a step it was stuck on is left out of its searches for 200 ticks. */
class StuckStepsTest {
    private static final Step ONE = new Step(new Cell(0, 1, 0), new Cell(1, 1, 0));
    private static final Step TWO = new Step(new Cell(1, 1, 0), new Cell(1, 1, 1));

    @Test
    void theNumber() {
        assertEquals(200, StuckSteps.FORGET_AFTER_TICKS);
    }

    @Test
    void aStepIsLeftOutForTwoHundredTicks() {
        StuckSteps stuck = new StuckSteps();
        stuck.remember(ONE, 1_000);
        assertEquals(Set.of(ONE), stuck.leftOutAt(1_000));
        assertEquals(Set.of(ONE), stuck.leftOutAt(1_199));
        assertEquals(Set.of(), stuck.leftOutAt(1_200));
    }

    @Test
    void eachStepHasItsOwnTime() {
        StuckSteps stuck = new StuckSteps();
        stuck.remember(ONE, 0);
        stuck.remember(TWO, 100);
        assertEquals(Set.of(ONE, TWO), stuck.leftOutAt(150));
        assertEquals(Set.of(TWO), stuck.leftOutAt(250));
    }

    @Test
    void stuckAgainItIsLeftOutForLonger() {
        StuckSteps stuck = new StuckSteps();
        stuck.remember(ONE, 0);
        stuck.remember(ONE, 150);
        assertEquals(Set.of(ONE), stuck.leftOutAt(300));
    }

    @Test
    void nothingRememberedLeavesNothingOut() {
        assertEquals(Set.of(), new StuckSteps().leftOutAt(0));
    }

    @Test
    void aStepSaysWhereItWasForTheLog() {
        assertEquals("0 1 0 to 1 1 0", ONE.describe());
    }
}
