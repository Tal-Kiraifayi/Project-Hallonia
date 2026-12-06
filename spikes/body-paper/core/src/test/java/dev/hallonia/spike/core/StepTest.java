package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** Expectations: the game's own path following, which takes a mob to be at a node only within 1.0 of its height. */
class StepTest {
    private static final Step LEVEL = new Step(new Cell(0, 10, 0), new Cell(1, 10, 0));
    private static final Step UP = new Step(new Cell(0, 10, 0), new Cell(1, 11, 0));
    private static final Step DROP_OF_THREE = new Step(new Cell(0, 10, 0), new Cell(1, 7, 0));

    @Test
    void onlyAStepIntoALowerBlockIsADrop() {
        assertTrue(DROP_OF_THREE.isDrop());
        assertFalse(LEVEL.isDrop());
        assertFalse(UP.isDrop());
    }

    @Test
    void aDropIsNotDownWhileItsFeetAreStillHighInTheAir() {
        assertFalse(DROP_OF_THREE.isDownAt(10.0));
        assertFalse(DROP_OF_THREE.isDownAt(8.0));
    }

    @Test
    void aDropIsDownOnceItsFeetAreLessThanABlockAboveTheBlockItDropsInto() {
        assertTrue(DROP_OF_THREE.isDownAt(7.99));
        assertTrue(DROP_OF_THREE.isDownAt(7.0));
    }

    @Test
    void aStepThatIsNoDropIsDownAtAnyHeight() {
        assertTrue(LEVEL.isDownAt(10.0));
        assertTrue(UP.isDownAt(10.0));
        assertTrue(LEVEL.isDownAt(13.0));
    }
}
