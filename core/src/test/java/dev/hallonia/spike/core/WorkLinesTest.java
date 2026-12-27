package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** Expectations: the owner's decision of 2026-12-26 ("Yes, like gather") and the wording of the lines beside these. */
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

    /** The words proposed for the owner's ruling of 2026-12-26: it stands still and says so until saving works. */
    @Test
    void aPackThatCannotBeSavedIsSaidWithTheStandstill() {
        assertEquals("I can't save my pack right now, so I'm standing still until I can.", WorkLines.packNotSaved());
    }

    /** With no saving at all, waiting ends nothing: the line names the new login that does. */
    @Test
    void aServerThatSavesNoPlayersIsSaidWithWhatEndsIt() {
        assertEquals("This server doesn't save its players, so I can't save my pack. I'm standing still until you log"
                + " out and back in.", WorkLines.playersNotSaved());
    }

    /** The words proposed with the task of the slice that hands over what is in no record. */
    @Test
    void aPieceThatCannotBeSavedIsNamedWithWhatToDo() {
        assertEquals("I can't save this: bone. Please take it out before you log out.", WorkLines.cannotSave("bone"));
    }

    @Test
    void theLinesCallTheCompanionTheyAndStayShort() {
        assertFalse(WorkLines.willSmeltAll("Ranger", "charcoal").contains(" it "));
        assertTrue(WorkLines.willCraft("Ranger", "stick", 4).length() < 60);
    }
}
