package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.hallonia.spike.core.WorkLines.InDoubt;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Expectations: the owner's decision of 2026-12-26 ("Yes, like gather"), the wording of the lines beside these, and for
 * items in doubt the wording of issue 450, Confirmed by the owner on 2026-12-27 ("Yes, finish (Recommended)").
 */
class WorkLinesTest {
    @Test
    void aCraftNamesTheCompanionTheCountAndTheItem() {
        assertEquals(List.of(new ItemLine.Text("Ranger will craft "), new ItemLine.Text("4 \u00d7 "),
                new ItemLine.Item("stick"), new ItemLine.Text(".")), WorkLines.willCraft("Ranger", "stick", 4).parts());
        assertEquals(new ItemLine.Item("wooden_pickaxe"), WorkLines.willCraft("Wren", "wooden_pickaxe", 1).parts().get(2));
    }

    @Test
    void aSmeltWithACountNamesIt() {
        assertEquals(List.of(new ItemLine.Text("Ranger will smelt "), new ItemLine.Text("2 \u00d7 "),
                new ItemLine.Item("charcoal"), new ItemLine.Text(".")), WorkLines.willSmelt("Ranger", "charcoal", 2).parts());
    }

    @Test
    void aSmeltWithNoCountSmeltsAllItCan() {
        assertEquals(List.of(new ItemLine.Text("Ranger will smelt all the "), new ItemLine.Item("iron_ingot"),
                new ItemLine.Text(" they can.")), WorkLines.willSmeltAll("Ranger", "iron_ingot").parts());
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
        assertEquals("I can't save this: bone. Something went wrong as I moved items, so I can't hand it back when you"
                + " log out, and you can lose it if it is still in my pack then. Please take it out now.",
                WorkLines.cannotSaveOrHandBack("bone"));
    }

    @Test
    void theLineForItemsInDoubtSaysWhatStopsWhatGoesOnAndWhatEndsIt() {
        assertEquals("Something went wrong as Wren moved items, so some may be missing or doubled. Wren has stopped"
                + " work and moves no more items; they still follow and fight. Take what you need from their pack. If"
                + " you are an operator, /companion fresh ends this and keeps the pack, once it says \"Wren is as"
                + " new\". Logging out and back in ends it too, and keeps the pack as it was last saved; after a second"
                + " login, once the server stops waiting for you (45 seconds).",
                WorkLines.itemsInDoubt("Wren", InDoubt.HERE, Duration.ofSeconds(45)));
    }

    @Test
    void ofADeadOneItPromisesNoFollowingAndNoFighting() {
        assertEquals("Something went wrong as Wren moved items, so some may be missing or doubled. Wren is dead, and"
                + " moves no more items when they are back. Take what you need from their pack. If you are an operator,"
                + " /companion fresh ends this and keeps the pack, once it says \"Wren is as new\". Logging out"
                + " and back in ends it too, and keeps the pack as it was last saved; after a second login, once the"
                + " server stops waiting for you (120 seconds).",
                WorkLines.itemsInDoubt("Wren", InDoubt.DEAD, Duration.ofSeconds(120)));
    }

    @Test
    void asTheyLeaveItPromisesNoFollowingAndNoPackToTakeFrom() {
        assertEquals("Something went wrong as Wren moved items, so some may be missing or doubled. Wren is leaving with"
                + " what is in their pack, and moves no items when they are back either. If you are an operator,"
                + " /companion fresh ends this and keeps the pack, once it says \"Wren is as new\". Logging out"
                + " and back in ends it too, and keeps the pack as it was last saved; after a second login, once the"
                + " server stops waiting for you (1 second).",
                WorkLines.itemsInDoubt("Wren", InDoubt.LEAVING, Duration.ofSeconds(1)));
    }

    @Test
    void withNoWaitForASecondLoginItNamesNone() {
        for (InDoubt who : InDoubt.values()) {
            String line = WorkLines.itemsInDoubt("Wren", who, Duration.ZERO);
            assertTrue(line.endsWith(" Logging out and back in ends it too, and keeps the pack as it was last saved."),
                    line);
        }
    }

    @Test
    void theLinesCallTheCompanionTheyAndNoIdIsInTheWords() {
        for (ItemLine line : List.of(WorkLines.willCraft("Ranger", "charcoal", 4),
                WorkLines.willSmelt("Ranger", "charcoal", 2), WorkLines.willSmeltAll("Ranger", "charcoal"))) {
            assertTrue(line.parts().contains(new ItemLine.Item("charcoal")), line.toString());
            assertFalse(line.parts().stream().anyMatch(part -> part instanceof ItemLine.Text text
                    && (text.words().contains("charcoal") || text.words().contains(" it "))), line.toString());
        }
    }
}
