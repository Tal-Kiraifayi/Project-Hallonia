package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/** Expectations: HungerExertion Javadoc (FoodConstants names) and the action costs in HungerChecks. */
class HungerExertionTest {
    private static final float TOLERANCE = 1e-6F;

    @Test
    void aJumpCosts0Point05() {
        assertEquals(0.05F, HungerExertion.JUMP.exhaustion(), TOLERANCE);
    }

    @Test
    void aSprintJumpCosts0Point2() {
        assertEquals(0.2F, HungerExertion.SPRINT_JUMP.exhaustion(), TOLERANCE);
    }

    @Test
    void aStrikeCosts0Point1() {
        assertEquals(0.1F, HungerExertion.STRIKE.exhaustion(), TOLERANCE);
    }

    @Test
    void aMinedBlockCosts0Point005() {
        assertEquals(0.005F, HungerExertion.MINE_BLOCK.exhaustion(), TOLERANCE);
    }
}
