package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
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
                + " work and moves no more items; they still follow and fight. Take what you need from their pack. This"
                + " ends when an operator types /companion fresh, which keeps the pack, or when you leave, which loses"
                + " it; if a second login puts you out, only once you are away for 45 seconds.",
                WorkLines.itemsInDoubt("Wren", false, Duration.ofSeconds(45)));
    }

    @Test
    void asTheyLeaveItPromisesNoFollowingAndNoPackToTakeFrom() {
        assertEquals("Something went wrong as Wren moved items, so some may be missing or doubled. Wren is leaving with"
                + " what is in their pack, and moves no items when they are back either. This ends when an operator"
                + " types /companion fresh, which keeps the pack, or when you leave, which loses it; if a second login"
                + " puts you out, only once you are away for 1 second.",
                WorkLines.itemsInDoubt("Wren", true, Duration.ofSeconds(1)));
    }

    @Test
    void withNoWaitForASecondLoginItNamesNone() {
        String end = " which keeps the pack, or when you leave, which loses it.";
        assertTrue(WorkLines.itemsInDoubt("Wren", false, Duration.ZERO).endsWith(end));
        assertTrue(WorkLines.itemsInDoubt("Wren", true, Duration.ZERO).endsWith(end));
    }

    @Test
    void theLinesCallTheCompanionTheyAndStayShort() {
        assertFalse(WorkLines.willSmeltAll("Ranger", "charcoal").contains(" it "));
        assertTrue(WorkLines.willCraft("Ranger", "stick", 4).length() < 60);
    }
}
