package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/** The line about what was left of a meal as a companion leaves with a full pack: it says where the item is. */
class PutAwayLinesTest {
    @Test
    void theOwnerIsToldWhereTheRestOfTheMealIs() {
        assertEquals("Ranger's pack is full: what was left of their meal is in your inventory.",
                PutAwayLines.mealGivenToYou("Ranger", false));
        assertEquals("Ranger's pack is full: what was left of their meal is on the ground beside you.",
                PutAwayLines.mealGivenToYou("Ranger", true));
    }
}
