package dev.hallonia.spike.core;

import java.util.List;

/**
 * What a search came to. A route found lists the cells to walk, in order, after the start; it is empty when the
 * start was already there. Anything else carries no cells at all: a search that ran out never hands over the
 * part it had, as if it were a way.
 *
 * @param expanded how many cells the search looked beyond, for the log and the checks
 */
public record Route(Outcome outcome, List<Cell> steps, int expanded) {
    public enum Outcome {
        /** A way to the destination. */
        FOUND,
        /** Every cell within reach was looked at, and none is the destination. */
        NO_ROUTE,
        /** It stopped at its budget of cells before it could tell. */
        OUT_OF_BUDGET
    }

    public Route {
        steps = List.copyOf(steps);
        if (outcome != Outcome.FOUND && !steps.isEmpty()) {
            throw new IllegalArgumentException("only a route found has steps, not one that is " + outcome);
        }
    }

    static Route found(List<Cell> steps, int expanded) {
        return new Route(Outcome.FOUND, steps, expanded);
    }

    static Route none(Outcome outcome, int expanded) {
        return new Route(outcome, List.of(), expanded);
    }

    public boolean isFound() {
        return outcome == Outcome.FOUND;
    }
}
