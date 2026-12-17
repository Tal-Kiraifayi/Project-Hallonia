package dev.hallonia.spike.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/** The hunger command's lines that need no companion to read. The owner, 2026-12-10: "Fix all four (Recommended)". */
class HungerCommandTest {
    @Test
    void theAnswerWhileTheyAreDeadHasNoColon() {
        assertEquals("Wren is away until they return.", HungerCommand.awayLine("Wren"));
    }

    @Test
    void theGiveLineNamesAndCountsOneFood() {
        assertEquals("Wren has 1 more golden apple in their pack.", HungerCommand.gaveLine("Wren", 1, "golden_apple"));
    }

    @Test
    void theGiveLineNamesAndCountsTwoFoods() {
        assertEquals("Wren has 2 more golden apples in their pack.", HungerCommand.gaveLine("Wren", 2, "golden_apple"));
    }
}
