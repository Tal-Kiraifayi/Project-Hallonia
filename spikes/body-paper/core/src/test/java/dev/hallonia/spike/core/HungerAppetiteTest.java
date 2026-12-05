package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** Expectations: the appetite rules in the Arithmetic check in HungerChecks, and the HungerAppetite Javadoc. */
class HungerAppetiteTest {
    @Test
    void healthyAt15ItEatsBread() {
        assertTrue(HungerAppetite.wantsFood(15, 5, false));
    }

    @Test
    void healthyAt16ItWaitsSoNoFoodIsWasted() {
        assertFalse(HungerAppetite.wantsFood(16, 5, false));
    }

    @Test
    void healthyItEatsWhenTheFoodExactlyFillsTheRoom() {
        assertTrue(HungerAppetite.wantsFood(10, 10, false));
    }

    @Test
    void hurtAt19ItEats() {
        assertTrue(HungerAppetite.wantsFood(19, 5, true));
    }

    @Test
    void hurtAndFullItCannotEat() {
        assertFalse(HungerAppetite.wantsFood(20, 5, true));
    }

    @Test
    void healthyAndFullItDoesNotEat() {
        assertFalse(HungerAppetite.wantsFood(20, 5, false));
    }

    @Test
    void itNeverWantsFoodThatGivesNoNutrition() {
        assertFalse(HungerAppetite.wantsFood(5, 0, true));
    }

    @Test
    void atHalfHealthItTakesMedicine() {
        assertTrue(HungerAppetite.wantsMedicine(10.0F, 20.0F, false));
    }

    @Test
    void aboveHalfHealthItKeepsTheMedicine() {
        assertFalse(HungerAppetite.wantsMedicine(10.5F, 20.0F, false));
    }

    @Test
    void belowHalfHealthItTakesMedicine() {
        assertTrue(HungerAppetite.wantsMedicine(4.0F, 20.0F, false));
    }

    @Test
    void notWhileTheLastOneIsStillWorking() {
        assertFalse(HungerAppetite.wantsMedicine(5.0F, 20.0F, true));
    }
}
