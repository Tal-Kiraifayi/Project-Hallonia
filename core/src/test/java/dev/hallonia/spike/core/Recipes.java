package dev.hallonia.spike.core;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/** Recipe and stock fixtures for the tests: the recipes the in-server craft checks use, as plain data. */
final class Recipes {
    static final Set<String> PLANKS = Set.of("oak_planks", "spruce_planks");
    static final Set<String> NONE = Set.of();

    private Recipes() {
    }

    static Formula oakPlanks() {
        return new Formula("oak_planks", 4, 1, 1, List.of(Set.of("oak_log")));
    }

    static Formula sprucePlanks() {
        return new Formula("spruce_planks", 4, 1, 1, List.of(Set.of("spruce_log")));
    }

    static Formula sticks() {
        return new Formula("stick", 4, 1, 2, List.of(PLANKS, PLANKS));
    }

    static Formula woodenPickaxe() {
        Set<String> stick = Set.of("stick");
        return new Formula("wooden_pickaxe", 1, 3, 3, List.of(PLANKS, PLANKS, PLANKS, NONE, stick, NONE, NONE, stick, NONE));
    }

    static Formula torch() {
        return new Formula("torch", 4, 1, 2, List.of(Set.of("coal"), Set.of("stick")));
    }

    static Formula fermentedSpiderEye() {
        return new Formula("fermented_spider_eye", 1, 2, 2,
                List.of(Set.of("brown_mushroom"), Set.of("spider_eye"), Set.of("sugar"), NONE));
    }

    static Smelting charcoal() {
        return new Smelting("charcoal", Set.of("oak_log", "spruce_log"));
    }

    /** Looks recipes up by the item they make, in the order given. */
    static Function<String, List<Formula>> book(Formula... formulas) {
        Map<String, List<Formula>> byResult = new HashMap<>();
        for (Formula formula : formulas) {
            byResult.computeIfAbsent(formula.makes(), id -> new java.util.ArrayList<>()).add(formula);
        }
        return id -> byResult.getOrDefault(id, List.of());
    }

    static Function<String, List<Formula>> woodBook() {
        return book(oakPlanks(), sprucePlanks(), sticks(), woodenPickaxe());
    }

    static Stock stock(Object... idsAndCounts) {
        Stock stock = new Stock();
        for (int i = 0; i < idsAndCounts.length; i += 2) {
            stock.add((String) idsAndCounts[i], (Integer) idsAndCounts[i + 1]);
        }
        return stock;
    }

    /** What is left of a stock after a plan's steps are carried out one by one. */
    static Stock afterRunning(Stock start, CraftPlan plan) {
        Stock left = start.copy();
        for (CraftPlan.Step step : plan.steps()) {
            Stock uses = step.uses();
            for (String id : uses.ids()) {
                int taken = left.take(id, uses.count(id));
                if (taken != uses.count(id)) {
                    throw new AssertionError("step " + step.formula().makes() + " uses " + uses.count(id) + " " + id
                            + " but only " + taken + " were left");
                }
            }
            left.add(step.formula().makes(), step.made());
        }
        return left;
    }
}
