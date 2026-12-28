package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class WalkAllowanceTest {
    private static final int MOST = 200;

    private final WalkAllowance allowance = new WalkAllowance(MOST);
    private int age;

    @Test
    void aBodyTickedEveryTickMayWalkForTheWholeAllowanceAndNoLonger() {
        walk(MOST);
        assertFalse(allowance.isSpent());
        walk(1);
        assertTrue(allowance.isSpent());
    }

    @Test
    void ticksInWhichTheBodyDidNotAgeTakeNothingFromTheWalk() {
        walk(1);
        hold(MOST + 60);
        assertFalse(allowance.isSpent(), "held for longer than the walk may take");
        walk(MOST - 1);
        assertFalse(allowance.isSpent(), "the whole allowance walked, the ticks held aside");
        walk(1);
        assertTrue(allowance.isSpent());
    }

    @Test
    void aBodyThatIsNeverTickedEndsTheWalkAfterAMinute() {
        walk(1);
        hold(1200);
        assertFalse(allowance.isSpent());
        hold(1);
        assertTrue(allowance.isSpent());
    }

    @Test
    void aFreshAllowanceForgetsBothTheTicksWalkedAndTheTicksHeld() {
        walk(MOST);
        hold(1200);
        allowance.restart();
        walk(MOST);
        hold(1200);
        assertFalse(allowance.isSpent());
    }

    private void walk(int ticks) {
        for (int tick = 0; tick < ticks; tick++) {
            allowance.count(++age);
        }
    }

    private void hold(int ticks) {
        for (int tick = 0; tick < ticks; tick++) {
            allowance.count(age);
        }
    }
}
