package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.util.List;
import org.junit.jupiter.api.Test;

/** Expectations: the owner's decision of 2026-12-26 ("Yes, like gather"), and the lines that end the job beside these. */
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

    @Test
    void theLinesCallTheCompanionTheyAndNoIdIsInTheWords() {
        assertFalse(WorkLines.willSmeltAll("Ranger", "charcoal").parts().contains(new ItemLine.Text("charcoal")));
        assertFalse(WorkLines.willSmeltAll("Ranger", "charcoal").parts().stream()
                .anyMatch(part -> part instanceof ItemLine.Text text && text.words().contains(" it ")));
    }
}
