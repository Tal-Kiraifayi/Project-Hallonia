package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/** The line about what was left of a meal as a companion leaves with a full pack: it says where the item is. */
class PutAwayLinesTest {
    @Test
    void theOwnerIsToldWhereTheRestOfTheMealIs() {
        assertEquals("Ranger's pack is full: what was left of their meal is in your inventory.",
                PutAwayLines.mealWent("Ranger", PutAwayLines.Place.INVENTORY));
        assertEquals("Ranger's pack is full: what was left of their meal is on the ground beside you.",
                PutAwayLines.mealWent("Ranger", PutAwayLines.Place.GROUND));
        assertEquals("Ranger's pack is full: what was left of their meal could not be put anywhere: they keep it.",
                PutAwayLines.mealWent("Ranger", PutAwayLines.Place.KEPT));
    }
}
