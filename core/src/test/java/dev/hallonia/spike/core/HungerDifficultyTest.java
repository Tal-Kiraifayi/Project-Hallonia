package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** Expectations: HungerDifficulty Javadoc, and the starvation cases in HungerChecks. */
class HungerDifficultyTest {
    @Test
    void easyStarvesJustAbove10Health() {
        assertTrue(HungerDifficulty.EASY.starves(10.5F));
    }

    @Test
    void easyStopsAtHalfHealth() {
        assertFalse(HungerDifficulty.EASY.starves(10.0F));
    }

    @Test
    void normalStarvesJustAboveOneHealthPoint() {
        assertTrue(HungerDifficulty.NORMAL.starves(1.5F));
    }

    @Test
    void normalStopsAtOneHealthPoint() {
        assertFalse(HungerDifficulty.NORMAL.starves(1.0F));
    }

    @Test
    void hardStarvesAtOneHealthPoint() {
        assertTrue(HungerDifficulty.HARD.starves(1.0F));
    }

    @Test
    void hardStarvesAtHalfAHealthPoint() {
        assertTrue(HungerDifficulty.HARD.starves(0.5F));
    }

    @Test
    void peacefulStopsAtTheSameHealthAsEasy() {
        assertFalse(HungerDifficulty.PEACEFUL.starves(10.0F));
        assertTrue(HungerDifficulty.PEACEFUL.starves(10.5F));
    }
}
