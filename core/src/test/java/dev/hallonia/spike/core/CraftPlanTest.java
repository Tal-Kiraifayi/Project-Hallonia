package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** Expectations: CraftPlan Javadoc. */
class CraftPlanTest {
    private static CraftPlan.Step step(Formula formula, int crafts, Stock... picks) {
        Map<Set<String>, Stock> picked = new LinkedHashMap<>();
        Set<String>[] kinds = formula.cellsByKind().keySet().toArray(new Set[0]);
        for (int i = 0; i < picks.length; i++) {
            picked.put(kinds[i], picks[i]);
        }
        return new CraftPlan.Step(formula, crafts, picked);
    }

    @Test
    void aStepMakesCraftsTimesTheYield() {
        assertEquals(8, step(Recipes.oakPlanks(), 2, Recipes.stock("oak_log", 2)).made());
    }

    @Test
    void aStepUsesWhatItPickedForEveryKindOfCell() {
        CraftPlan.Step sticks = step(Recipes.woodenPickaxe(), 1, Recipes.stock("stick", 2), Recipes.stock("oak_planks", 3));
        assertEquals("3 oak_planks, 2 stick", sticks.uses().toString());
    }

    @Test
    void aStepThatPickedNothingUsesNothing() {
        assertTrue(step(Recipes.oakPlanks(), 1).uses().isEmpty());
    }

    @Test
    void aPlanOfStepsIsNotRefused() {
        assertFalse(CraftPlan.of(List.of(step(Recipes.oakPlanks(), 1))).isRefused());
    }

    @Test
    void aPlanOfStepsHasNoRefusal() {
        assertNull(CraftPlan.of(List.of()).refusal());
    }

    @Test
    void aRefusedPlanSaysWhy() {
        assertEquals("no wood", CraftPlan.refused("no wood").refusal());
    }

    @Test
    void aRefusedPlanIsRefused() {
        assertTrue(CraftPlan.refused("no wood").isRefused());
    }

    @Test
    void aRefusedPlanHasNoSteps() {
        assertTrue(CraftPlan.refused("no wood").steps().isEmpty());
    }

    @Test
    void aPlanKeepsItsStepsInOrder() {
        CraftPlan.Step first = step(Recipes.oakPlanks(), 1);
        CraftPlan.Step second = step(Recipes.sticks(), 1);
        assertEquals(List.of(first, second), CraftPlan.of(List.of(first, second)).steps());
    }

    @Test
    void changingTheListAPlanWasMadeFromDoesNotChangeThePlan() {
        List<CraftPlan.Step> steps = new ArrayList<>(List.of(step(Recipes.oakPlanks(), 1)));
        CraftPlan plan = CraftPlan.of(steps);
        steps.clear();
        assertEquals(1, plan.steps().size());
    }

    @Test
    void theStepsOfAPlanCannotBeChanged() {
        CraftPlan plan = CraftPlan.of(List.of(step(Recipes.oakPlanks(), 1)));
        assertThrows(UnsupportedOperationException.class, () -> plan.steps().clear());
    }

    @Test
    void aPlanNeedsATableWhenAnyStepDoes() {
        assertTrue(CraftPlan.of(List.of(step(Recipes.oakPlanks(), 1), step(Recipes.woodenPickaxe(), 1))).needsTable());
    }

    @Test
    void aPlanOfOwnGridStepsNeedsNoTable() {
        assertFalse(CraftPlan.of(List.of(step(Recipes.oakPlanks(), 1), step(Recipes.sticks(), 1))).needsTable());
    }

    @Test
    void aRefusedPlanNeedsNoTable() {
        assertFalse(CraftPlan.refused("no wood").needsTable());
    }
}
