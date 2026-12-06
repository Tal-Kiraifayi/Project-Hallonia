package dev.hallonia.spike.core;

import java.util.List;

/**
 * What a search came to. A route found lists the cells to walk, in order, after the start; it is empty when the
 * start was already there. A route towards lists the cells to the cell nearest the destination it could reach,
 * when the destination is beyond the search's reach: a leg of the way, never passed off as the way. Anything else
 * carries no cells at all: a search that ran out never hands over the part it had, as if it were a way.
 *
 * @param expanded how many cells the search looked beyond, for the log and the checks
 */
public record Route(Outcome outcome, List<Cell> steps, int expanded) {
    public enum Outcome {
        /** A way to the destination. */
        FOUND,
        /**
         * The destination is beyond the search's reach: a way to the cell nearest it that the search could reach.
         * Empty when no cell it could reach is nearer than the start.
         */
        TOWARDS,
        /** Every cell within reach was looked at, and none is the destination. */
        NO_ROUTE,
        /** It stopped at its budget of cells before it could tell. */
        OUT_OF_BUDGET
    }

    public Route {
        steps = List.copyOf(steps);
        if (outcome != Outcome.FOUND && outcome != Outcome.TOWARDS && !steps.isEmpty()) {
            throw new IllegalArgumentException("only a route found or towards has steps, not one that is " + outcome);
        }
    }

    static Route found(List<Cell> steps, int expanded) {
        return new Route(Outcome.FOUND, steps, expanded);
    }

    static Route towards(List<Cell> steps, int expanded) {
        return new Route(Outcome.TOWARDS, steps, expanded);
    }

    static Route none(Outcome outcome, int expanded) {
        return new Route(outcome, List.of(), expanded);
    }

    /** True only for a way to the destination itself; a route towards it is not one. */
    public boolean isFound() {
        return outcome == Outcome.FOUND;
    }

    /** True for a leg towards a destination beyond reach that gets the body nearer: there are steps to walk. */
    public boolean getsNearer() {
        return outcome == Outcome.TOWARDS && !steps.isEmpty();
    }
}
