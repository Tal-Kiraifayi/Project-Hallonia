package dev.hallonia.spike.core;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/**
 * Works out how to craft a wanted item from what a pack holds. It prefers a recipe the pack satisfies as
 * it is. Failing that it makes what is missing first ("needed" items: planks on the way to sticks), at
 * most {@link #INTERMEDIATE_LEVELS} levels deep.
 *
 * <p>The recipes come in as plain {@link Formula} data, so this class knows no game types and can move
 * into the core as it is.
 */
public final class CraftPlanner {
    /** Deep enough for logs to planks to sticks to a tool. The limit also stops block-to-ingot-to-block loops. */
    public static final int INTERMEDIATE_LEVELS = 2;

    private final Function<String, List<Formula>> formulasFor;

    /** {@code formulasFor} gives every recipe that makes an item, in a fixed order. */
    public CraftPlanner(Function<String, List<Formula>> formulasFor) {
        this.formulasFor = formulasFor;
    }

    /** A plan for at least {@code count} of the wanted item. {@code held} is not changed. */
    public CraftPlan plan(String wanted, int count, Stock held) {
        return plan(wanted, count, held, INTERMEDIATE_LEVELS);
    }

    /** As {@link #plan(String, int, Stock)}, with no intermediate crafting: the stock has to satisfy a recipe as it is. */
    public CraftPlan planDirect(String wanted, int count, Stock held) {
        return plan(wanted, count, held, 0);
    }

    private CraftPlan plan(String wanted, int count, Stock held, int levels) {
        Attempt attempt = make(wanted, count, held, levels, Set.of(wanted));
        return attempt.worked() ? CraftPlan.of(attempt.steps)
                : CraftPlan.refused(attempt.reason, attempt.reasonForPlayer);
    }

    /** Tries every recipe for the item as the stock stands, and only then with intermediate crafting. */
    private Attempt make(String wanted, int count, Stock stock, int levels, Set<String> beingMade) {
        Attempt closest = Attempt.failed("no crafting recipe makes " + wanted,
                ItemLine.of("no crafting recipe makes ").item(wanted), Integer.MAX_VALUE);
        for (int allowed : levels == 0 ? List.of(0) : List.of(0, levels)) {
            for (Formula formula : formulasFor.apply(wanted)) {
                Attempt attempt = follow(formula, count, stock.copy(), allowed, beingMade);
                if (attempt.worked()) {
                    return attempt;
                }
                closest = attempt.missing < closest.missing ? attempt : closest;
            }
        }
        return closest;
    }

    /** Follows one recipe, filling each kind of cell from the stock and crafting what the stock is short of. */
    private Attempt follow(Formula formula, int count, Stock stock, int levels, Set<String> beingMade) {
        int crafts = Math.ceilDiv(count, formula.yield());
        List<CraftPlan.Step> steps = new ArrayList<>();
        Map<Set<String>, Stock> picked = new LinkedHashMap<>();
        for (Map.Entry<Set<String>, Integer> kind : formula.cellsByKind().entrySet()) {
            Set<String> usable = without(kind.getKey(), beingMade);
            Stock pick = new Stock();
            int lacking = kind.getValue() * crafts - stock.takeAny(usable, kind.getValue() * crafts, pick);
            if (lacking > 0 && levels > 0) {
                Attempt made = makeOneOf(usable, lacking, stock, levels - 1, beingMade);
                if (made != null) {
                    stock = made.stockAfter;
                    steps.addAll(made.steps);
                    lacking -= stock.takeAny(usable, lacking, pick);
                }
            }
            if (lacking > 0) {
                return Attempt.failed("they need " + lacking + " more " + Formula.describe(kind.getKey()),
                        ItemLine.of("they need " + lacking + " more ").kind(kind.getKey()), lacking);
            }
            picked.put(kind.getKey(), pick);
        }
        stock.add(formula.makes(), crafts * formula.yield());
        steps.add(new CraftPlan.Step(formula, crafts, picked));
        return Attempt.worked(steps, stock);
    }

    /** The first of the acceptable items that can be crafted in the amount that is short, or null. */
    private Attempt makeOneOf(Set<String> acceptable, int amount, Stock stock, int levels, Set<String> beingMade) {
        for (String id : acceptable.stream().sorted().toList()) {
            Set<String> nowBeingMade = new HashSet<>(beingMade);
            nowBeingMade.add(id);
            Attempt attempt = make(id, amount, stock, levels, nowBeingMade);
            if (attempt.worked()) {
                return attempt;
            }
        }
        return null;
    }

    /** An item is never used up to make itself again, however the recipes loop. */
    private static Set<String> without(Set<String> kind, Set<String> beingMade) {
        Set<String> usable = new HashSet<>(kind);
        usable.removeAll(beingMade);
        return usable;
    }

    /** The outcome of trying one route: the steps and what is left afterwards, or why not and by how much. */
    private static final class Attempt {
        private final List<CraftPlan.Step> steps;
        private final Stock stockAfter;
        private final String reason;
        private final ItemLine reasonForPlayer;
        private final int missing;

        private Attempt(List<CraftPlan.Step> steps, Stock stockAfter, String reason, ItemLine reasonForPlayer, int missing) {
            this.steps = steps;
            this.stockAfter = stockAfter;
            this.reason = reason;
            this.reasonForPlayer = reasonForPlayer;
            this.missing = missing;
        }

        static Attempt worked(List<CraftPlan.Step> steps, Stock stockAfter) {
            return new Attempt(steps, stockAfter, null, null, 0);
        }

        static Attempt failed(String reason, ItemLine reasonForPlayer, int missing) {
            return new Attempt(List.of(), null, reason, reasonForPlayer, missing);
        }

        boolean worked() {
            return reason == null;
        }
    }
}
