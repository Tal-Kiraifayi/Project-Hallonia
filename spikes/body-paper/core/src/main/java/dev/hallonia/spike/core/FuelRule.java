package dev.hallonia.spike.core;

import java.util.Optional;
import java.util.Set;

/**
 * Which fuel a companion burns next. The owner's rule (proposal section 4.1): always the least expensive
 * fuel. Charcoal first, then saplings or leaf litter, then logs until the first charcoal is made. Nothing
 * else is burnt: coal, sticks and wooden tools are the owner's to spend.
 *
 * <p>The rule is asked again for every piece of fuel, which is what makes "until the first charcoal" work:
 * the moment a charcoal is in the pack it is the answer.
 *
 * <p>This class knows no game types, so it can move into the core as it is.
 */
public final class FuelRule {
    /** The kinds of fuel a companion burns, in the order it burns them. */
    public enum Fuel {
        /** Smelts 8 items a piece. Smelting logs makes more of it than it burns. */
        CHARCOAL,
        /** Saplings and leaf litter: half an item a piece, and no other use to a companion. */
        KINDLING,
        /** One and a half items a piece. */
        PLANKS,
        /** One and a half items a piece as a log, six once it is made into four planks. */
        LOGS
    }

    private final boolean planksFromLogs;

    private FuelRule(boolean planksFromLogs) {
        this.planksFromLogs = planksFromLogs;
    }

    /** The order as the owner gave it: a log is burnt as a log. */
    public static FuelRule asTheOwnerGaveIt() {
        return new FuelRule(false);
    }

    /** The same order, with the refinement proposed in section 4.1: a log is made into planks before it is burnt. */
    public static FuelRule withPlanksBeforeLogs() {
        return new FuelRule(true);
    }

    /** The fuel to burn next out of the kinds the pack holds, or empty if it holds none of them. */
    public Optional<Fuel> next(Set<Fuel> held) {
        for (Fuel fuel : Fuel.values()) {
            if (held.contains(fuel)) {
                return Optional.of(fuel);
            }
        }
        return Optional.empty();
    }

    /** True if this fuel should be crafted into planks first, and the rule asked again. */
    public boolean makesPlanksFirst(Fuel fuel) {
        return planksFromLogs && fuel == Fuel.LOGS;
    }
}
