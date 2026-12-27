package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * Expectations: the owner's decision of 2026-12-26 ("Yes, like gather"), the wording of the lines beside these, and for
 * items in doubt the wording proposed with issue 450, not yet approved by the owner.
 */
class WorkLinesTest {
    @Test
    void aCraftNamesTheCompanionTheCountAndTheItemAsItsGameId() {
        assertEquals("Ranger will craft 4 stick.", WorkLines.willCraft("Ranger", "stick", 4));
        assertEquals("Wren will craft 1 wooden_pickaxe.", WorkLines.willCraft("Wren", "wooden_pickaxe", 1));
    }

    @Test
    void aSmeltWithACountNamesIt() {
        assertEquals("Ranger will smelt 2 charcoal.", WorkLines.willSmelt("Ranger", "charcoal", 2));
    }

    @Test
    void aSmeltWithNoCountSmeltsAllItCan() {
        assertEquals("Ranger will smelt all the iron_ingot they can.", WorkLines.willSmeltAll("Ranger", "iron_ingot"));
    }

    @Test
    void theLineForItemsInDoubtSaysWhatStopsWhatGoesOnAndWhatEndsIt() {
        assertEquals("Something went wrong as Wren moved items, so some may be missing or doubled. Wren has stopped"
                + " work and moves no more items until you join again or an operator types /companion fresh; they still"
                + " follow and fight. Take what you need from their pack before you leave: it is lost then.",
                WorkLines.itemsInDoubt("Wren"));
    }

    @Test
    void theLinesCallTheCompanionTheyAndStayShort() {
        assertFalse(WorkLines.willSmeltAll("Ranger", "charcoal").contains(" it "));
        assertTrue(WorkLines.willCraft("Ranger", "stick", 4).length() < 60);
    }
}
