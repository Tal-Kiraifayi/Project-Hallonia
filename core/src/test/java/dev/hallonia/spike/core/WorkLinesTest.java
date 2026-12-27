package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** Expectations: the owner's decision of 2026-12-26 ("Yes, like gather") and the wording of the lines beside these. */
class WorkLinesTest {
    @Test
    void aCraftNamesTheCompanionTheCountAndTheItemAsTheGameShowsIt() {
        assertEquals("Ranger will craft 4 \u00d7 Stick.", WorkLines.willCraft("Ranger", "stick", 4));
        assertEquals("Wren will craft 1 \u00d7 Wooden Pickaxe.", WorkLines.willCraft("Wren", "wooden_pickaxe", 1));
    }

    @Test
    void aSmeltWithACountNamesIt() {
        assertEquals("Ranger will smelt 2 \u00d7 Charcoal.", WorkLines.willSmelt("Ranger", "charcoal", 2));
    }

    @Test
    void aSmeltWithNoCountSmeltsAllItCan() {
        assertEquals("Ranger will smelt all the Iron Ingot they can.", WorkLines.willSmeltAll("Ranger", "iron_ingot"));
    }

    @Test
    void theLinesCallTheCompanionTheyAndStayShort() {
        assertFalse(WorkLines.willSmeltAll("Ranger", "charcoal").contains(" it "));
        assertTrue(WorkLines.willCraft("Ranger", "stick", 4).length() < 60);
    }
}
