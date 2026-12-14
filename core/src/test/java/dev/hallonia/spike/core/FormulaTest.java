package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * Expectations: Formula Javadoc (the grid is 2 by 2; the most particular kind first; the shared ending of
 * ids) and the refusal text "planks of any kind" in CraftChecks.
 */
class FormulaTest {
    private static Formula grid(int width, int height) {
        return new Formula("x", 1, width, height, List.of());
    }

    @Test
    void aTwoByTwoRecipeFitsThePlayersOwnGrid() {
        assertFalse(grid(2, 2).needsTable());
    }

    @Test
    void aOneByOneRecipeFitsThePlayersOwnGrid() {
        assertFalse(grid(1, 1).needsTable());
    }

    @Test
    void aThreeWideRecipeNeedsATable() {
        assertTrue(grid(3, 1).needsTable());
    }

    @Test
    void aThreeHighRecipeNeedsATable() {
        assertTrue(grid(1, 3).needsTable());
    }

    @Test
    void aThreeByThreeRecipeNeedsATable() {
        assertTrue(Recipes.woodenPickaxe().needsTable());
    }

    @Test
    void emptyCellsAreNotCounted() {
        assertEquals(Map.of(Set.of("stick"), 2, Recipes.PLANKS, 3), Recipes.woodenPickaxe().cellsByKind());
    }

    @Test
    void cellsOfTheSameKindAreCountedTogether() {
        assertEquals(3, Recipes.woodenPickaxe().cellsByKind().get(Recipes.PLANKS));
    }

    @Test
    void theMostParticularKindComesFirst() {
        assertEquals(List.of(Set.of("stick"), Recipes.PLANKS), List.copyOf(Recipes.woodenPickaxe().cellsByKind().keySet()));
    }

    @Test
    void aRecipeWithNoFilledCellHasNoKinds() {
        assertTrue(grid(2, 2).cellsByKind().isEmpty());
    }

    @Test
    void oneIdIsDescribedByItself() {
        assertEquals("oak_log", Formula.describe(Set.of("oak_log")));
    }

    @Test
    void idsThatShareTheirLastWordAreDescribedByIt() {
        assertEquals("planks of any kind", Formula.describe(Recipes.PLANKS));
    }

    @Test
    void theSharedEndingIsWholeWords() {
        assertEquals("boat of any kind", Formula.describe(Set.of("acacia_boat", "oak_boat")));
    }

    @Test
    void theSharedEndingIsTheLongestRunOfWholeWords() {
        assertEquals("stripped_log of any kind", Formula.describe(Set.of("oak_stripped_log", "birch_stripped_log")));
    }

    @Test
    void idsWithNoSharedWordAreDescribedStartingWithTheFirstInAlphabeticalOrder() {
        assertTrue(Formula.describe(Set.of("sugar", "coal", "stick")).startsWith("coal"));
    }

    @Test
    void idsWithNoSharedWordAreNotDescribedAsAnyKind() {
        assertFalse(Formula.describe(Set.of("sugar", "coal")).contains("of any kind"));
    }
}
