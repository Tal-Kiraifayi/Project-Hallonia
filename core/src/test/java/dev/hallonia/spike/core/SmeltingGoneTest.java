package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** Expectations: SmeltingGone Javadoc (a begun smelt ends when no recipe, or none for the input in the furnace, is left). */
class SmeltingGoneTest {
    private static Optional<Smelting> charcoalFrom(String... inputs) {
        return Optional.of(new Smelting("charcoal", Set.of(inputs)));
    }

    @Test
    void endsWhenNoRecipeMakesTheItemAnyMore() {
        assertTrue(SmeltingGone.hasEnded(Optional.empty(), "oak_log", Set.of("oak_log")));
        assertTrue(SmeltingGone.hasEnded(Optional.empty(), null, Set.of("oak_log")));
    }

    @Test
    void endsWhenAnotherRecipeRemainsButNotForTheInputInTheFurnace() {
        assertTrue(SmeltingGone.hasEnded(charcoalFrom("birch_log"), "oak_log", Set.of("oak_log")));
    }

    @Test
    void goesOnWhileARecipeTakesTheInput() {
        assertFalse(SmeltingGone.hasEnded(charcoalFrom("oak_log", "birch_log"), "oak_log", Set.of("oak_log")));
    }

    @Test
    void goesOnWithAnEmptyInputSlotWhileARecipeRemains() {
        assertFalse(SmeltingGone.hasEnded(charcoalFrom("birch_log"), null, Set.of("oak_log")));
    }

    @Test
    void anInputSomeoneElseAddedNeverEndsIt() {
        assertFalse(SmeltingGone.hasEnded(charcoalFrom("oak_log"), "raw_iron", Set.of("oak_log")));
    }

    @Test
    void onlyAKindTheSmeltTookWhenItBeganIsItsOwn() {
        assertTrue(SmeltingGone.isTheSmeltsOwn("oak_log", Set.of("oak_log")));
        assertFalse(SmeltingGone.isTheSmeltsOwn("raw_iron", Set.of("oak_log")));
        assertFalse(SmeltingGone.isTheSmeltsOwn(null, Set.of("oak_log")));
    }
}
