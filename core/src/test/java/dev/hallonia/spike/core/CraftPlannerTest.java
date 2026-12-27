package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Expectations: the Crafts cases in CraftChecks (craft_own_grid, craft_table_missing, craft_at_table,
 * craft_intermediate, craft_two_levels, craft_missing_ingredient) with the stock each leaves behind, and the
 * CraftPlanner Javadoc (direct recipe first, two levels, never an item used up to make itself).
 */
class CraftPlannerTest {
    private final CraftPlanner planner = new CraftPlanner(Recipes.woodBook());

    private CraftPlan.Step lastStep(CraftPlan plan) {
        return plan.steps().getLast();
    }

    @Test
    void eightPlanksFromThreeLogsTakeTwoCraftsOfOneLogEach() {
        CraftPlan plan = planner.plan("oak_planks", 8, Recipes.stock("oak_log", 3));
        assertEquals(2, plan.steps().getFirst().crafts());
    }

    @Test
    void eightPlanksFromThreeLogsLeaveOneLogAndEightPlanks() {
        Stock held = Recipes.stock("oak_log", 3);
        CraftPlan plan = planner.plan("oak_planks", 8, held);
        assertEquals("1 oak_log, 8 oak_planks", Recipes.afterRunning(held, plan).toString());
    }

    @Test
    void aRecipeOfTheOwnGridNeedsNoTable() {
        assertFalse(planner.plan("oak_planks", 8, Recipes.stock("oak_log", 3)).needsTable());
    }

    @Test
    void aWoodenPickaxeFromPlanksAndSticksIsOneStepAtATable() {
        CraftPlan plan = planner.plan("wooden_pickaxe", 1, Recipes.stock("oak_planks", 3, "stick", 2));
        assertTrue(plan.needsTable());
    }

    @Test
    void aWoodenPickaxeFromPlanksAndSticksUsesThreePlanksAndTwoSticks() {
        CraftPlan plan = planner.plan("wooden_pickaxe", 1, Recipes.stock("oak_planks", 3, "stick", 2));
        assertEquals("3 oak_planks, 2 stick", lastStep(plan).uses().toString());
    }

    @Test
    void aWoodenPickaxeFromPlanksAndSticksLeavesOnlyThePickaxe() {
        Stock held = Recipes.stock("oak_planks", 3, "stick", 2);
        CraftPlan plan = planner.plan("wooden_pickaxe", 1, held);
        assertEquals("1 wooden_pickaxe", Recipes.afterRunning(held, plan).toString());
    }

    @Test
    void aRecipeTheStockSatisfiesAsItIsNeedsNoIntermediateCrafting() {
        CraftPlan plan = planner.plan("wooden_pickaxe", 1, Recipes.stock("oak_planks", 3, "stick", 2, "oak_log", 5));
        assertEquals(1, plan.steps().size());
    }

    @Test
    void sticksFromOneLogAreCraftedFromPlanksMadeFirst() {
        Stock held = Recipes.stock("oak_log", 1);
        CraftPlan plan = planner.plan("stick", 4, held);
        assertEquals("oak_planks", plan.steps().getFirst().formula().makes());
    }

    @Test
    void sticksFromOneLogEndWithTheSticksMade() {
        CraftPlan plan = planner.plan("stick", 4, Recipes.stock("oak_log", 1));
        assertEquals("stick", lastStep(plan).formula().makes());
    }

    @Test
    void sticksFromOneLogLeaveTwoPlanksAndFourSticks() {
        Stock held = Recipes.stock("oak_log", 1);
        CraftPlan plan = planner.plan("stick", 4, held);
        assertEquals("2 oak_planks, 4 stick", Recipes.afterRunning(held, plan).toString());
    }

    @Test
    void aPickaxeFromTwoLogsIsCraftedThroughPlanksAndSticks() {
        CraftPlan plan = planner.plan("wooden_pickaxe", 1, Recipes.stock("oak_log", 2));
        assertEquals("wooden_pickaxe", lastStep(plan).formula().makes());
    }

    @Test
    void aPickaxeFromTwoLogsLeavesThreePlanksTwoSticksAndThePickaxe() {
        Stock held = Recipes.stock("oak_log", 2);
        CraftPlan plan = planner.plan("wooden_pickaxe", 1, held);
        assertEquals("3 oak_planks, 2 stick, 1 wooden_pickaxe", Recipes.afterRunning(held, plan).toString());
    }

    @Test
    void aPickaxeFromTwoLogsNeedsATable() {
        assertTrue(planner.plan("wooden_pickaxe", 1, Recipes.stock("oak_log", 2)).needsTable());
    }

    @Test
    void aRequestThePackCannotMeetIsRefused() {
        assertTrue(planner.plan("stick", 1, Recipes.stock("cobblestone", 5)).isRefused());
    }

    @Test
    void theRefusalSaysWhatIsMissing() {
        assertEquals("they need 2 more planks of any kind", planner.plan("stick", 1, Recipes.stock("cobblestone", 5)).refusal());
    }

    @Test
        assertEquals(java.util.List.of(new ItemLine.Text("they need 2 more "), new ItemLine.Text("planks of any kind")),
        assertEquals(java.util.List.of(new ItemLine.Text("they need 2 more planks of any kind")),
                planner.plan("stick", 1, Recipes.stock("cobblestone", 5)).refusalForPlayer().parts());
        assertEquals(java.util.List.of(new ItemLine.Text("they need 1 more "), new ItemLine.Item("oak_log")),
                planner.plan("oak_planks", 1, new Stock()).refusalForPlayer().parts());
        assertEquals(java.util.List.of(new ItemLine.Text("no crafting recipe makes "), new ItemLine.Item("unobtainium")),
                planner.plan("unobtainium", 1, Recipes.stock("oak_log", 5)).refusalForPlayer().parts());
    }

    @Test
    void aRefusedPlanHasNoSteps() {
        assertTrue(planner.plan("stick", 1, Recipes.stock("cobblestone", 5)).steps().isEmpty());
    }

    @Test
    void anItemNoRecipeMakesIsRefusedNamingTheItem() {
        CraftPlan plan = planner.plan("unobtainium", 1, Recipes.stock("oak_log", 5));
        assertTrue(plan.isRefused() && plan.refusal().contains("unobtainium"));
    }

    @Test
    void aWantedCountAboveOneCraftTakesMoreCrafts() {
        CraftPlan plan = planner.plan("stick", 5, Recipes.stock("oak_planks", 4));
        assertEquals(2, lastStep(plan).crafts());
    }

    @Test
    void aWantedCountAboveOneCraftMakesAtLeastTheCount() {
        CraftPlan plan = planner.plan("stick", 5, Recipes.stock("oak_planks", 4));
        assertEquals(8, lastStep(plan).made());
    }

    @Test
    void aWantedCountTheStockCannotMeetIsRefused() {
        assertTrue(planner.plan("stick", 5, Recipes.stock("oak_planks", 3)).isRefused());
    }

    @Test
    void planksOfAnyKindAreUsedInAlphabeticalOrder() {
        CraftPlan plan = planner.plan("stick", 4, Recipes.stock("spruce_planks", 1, "oak_planks", 1));
        assertEquals("1 oak_planks, 1 spruce_planks", lastStep(plan).uses().toString());
    }

    @Test
    void anotherKindOfLogMakesTheMissingPlanksWhenTheFirstKindIsAbsent() {
        CraftPlan plan = planner.plan("stick", 4, Recipes.stock("spruce_log", 1));
        assertEquals("spruce_planks", plan.steps().getFirst().formula().makes());
    }

    @Test
    void theHeldStockIsNotChanged() {
        Stock held = Recipes.stock("oak_log", 2);
        planner.plan("wooden_pickaxe", 1, held);
        assertEquals("2 oak_log", held.toString());
    }

    @Test
    void planDirectUsesARecipeTheStockSatisfiesAsItIs() {
        assertFalse(planner.planDirect("stick", 4, Recipes.stock("oak_planks", 2)).isRefused());
    }

    @Test
    void planDirectDoesNoIntermediateCrafting() {
        assertTrue(planner.planDirect("stick", 4, Recipes.stock("oak_log", 1)).isRefused());
    }

    @Test
    void planDoesTheIntermediateCraftingPlanDirectDoesNot() {
        assertFalse(planner.plan("stick", 4, Recipes.stock("oak_log", 1)).isRefused());
    }

    @Test
    void twoIntermediateLevelsAreAllowed() {
        Formula c = new Formula("c", 1, 1, 1, List.of(java.util.Set.of("d")));
        Formula b = new Formula("b", 1, 1, 1, List.of(java.util.Set.of("c")));
        Formula a = new Formula("a", 1, 1, 1, List.of(java.util.Set.of("b")));
        CraftPlanner deep = new CraftPlanner(Recipes.book(a, b, c));
        assertEquals(CraftPlanner.INTERMEDIATE_LEVELS, 2);
        assertFalse(deep.plan("a", 1, Recipes.stock("d", 1)).isRefused());
    }

    @Test
    void threeIntermediateLevelsAreRefused() {
        Formula d = new Formula("d", 1, 1, 1, List.of(java.util.Set.of("e")));
        Formula c = new Formula("c", 1, 1, 1, List.of(java.util.Set.of("d")));
        Formula b = new Formula("b", 1, 1, 1, List.of(java.util.Set.of("c")));
        Formula a = new Formula("a", 1, 1, 1, List.of(java.util.Set.of("b")));
        CraftPlanner deep = new CraftPlanner(Recipes.book(a, b, c, d));
        assertTrue(deep.plan("a", 1, Recipes.stock("e", 1)).isRefused());
    }

    private static CraftPlanner blockAndIngot() {
        Formula ingotFromBlock = new Formula("iron_ingot", 9, 1, 1, List.of(java.util.Set.of("iron_block")));
        Formula blockFromIngots = new Formula("iron_block", 1, 3, 3,
                java.util.Collections.nCopies(9, java.util.Set.of("iron_ingot")));
        return new CraftPlanner(Recipes.book(ingotFromBlock, blockFromIngots));
    }

    @Test
    void anIngotIsNotMadeFromABlockThatNeedsIngotsForNothing() {
        assertTrue(blockAndIngot().plan("iron_ingot", 1, new Stock()).isRefused());
    }

    @Test
    void anIngotIsMadeFromABlockTheStockHolds() {
        assertFalse(blockAndIngot().plan("iron_ingot", 1, Recipes.stock("iron_block", 1)).isRefused());
    }

    @Test
    void aBlockIsMadeFromNineIngotsTheStockHolds() {
        assertFalse(blockAndIngot().plan("iron_block", 1, Recipes.stock("iron_ingot", 9)).isRefused());
    }

    @Test
    void aBlockIsRefusedWhenOnlyEightIngotsAreHeldNoMatterHowTheRecipesLoop() {
        assertTrue(blockAndIngot().plan("iron_block", 1, Recipes.stock("iron_ingot", 8)).isRefused());
    }

    /**
     * CraftPlanner.java:12-13: "It prefers a recipe the pack satisfies as it is. Failing that it makes what is missing
     * first". Two recipes make x, the first needing b (which the pack could craft from c), the second needing d,
     * which the pack holds: the second is the plan, in one step, though the first comes first in the book. It catches
     * a planner that takes the first recipe it can satisfy with intermediate crafting before it tries the others as
     * they are.
     */
    @Test
    void aLaterRecipeTheStockSatisfiesAsItIsBeatsAnEarlierOneThatNeedsIntermediateCrafting() {
        Formula b = new Formula("b", 1, 1, 1, List.of(java.util.Set.of("c")));
        Formula viaB = new Formula("x", 1, 1, 1, List.of(java.util.Set.of("b")));
        Formula fromD = new Formula("x", 1, 1, 1, List.of(java.util.Set.of("d")));
        CraftPlanner both = new CraftPlanner(Recipes.book(viaB, fromD, b));
        CraftPlan plan = both.plan("x", 1, Recipes.stock("c", 1, "d", 1));
        assertEquals(List.of(fromD), plan.steps().stream().map(CraftPlan.Step::formula).toList());
    }
}
