package dev.hallonia.spike.paper;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The crafts that turn a stock into a wanted item, in the order they have to be done, or the reason there
 * is no way. The last step makes the wanted item; any step before it makes something a later step needs.
 */
record CraftPlan(List<Step> steps, String refusal) {
    /**
     * One recipe, made a number of times. {@code picked} says which items fill each kind of cell, summed
     * over all the crafts.
     */
    record Step(Formula formula, int crafts, Map<Set<String>, Stock> picked) {
        int made() {
            return crafts * formula.yield();
        }

        /** Everything the step uses up. */
        Stock uses() {
            Stock all = new Stock();
            picked.values().forEach(all::addAll);
            return all;
        }
    }

    static CraftPlan of(List<Step> steps) {
        return new CraftPlan(List.copyOf(steps), null);
    }

    static CraftPlan refused(String reason) {
        return new CraftPlan(List.of(), reason);
    }

    boolean isRefused() {
        return refusal != null;
    }

    /** True if any step is too large for a player's own grid. */
    boolean needsTable() {
        return steps.stream().anyMatch(step -> step.formula().needsTable());
    }
}
