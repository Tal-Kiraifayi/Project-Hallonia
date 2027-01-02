package dev.hallonia.spike.core;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.PriorityQueue;
import java.util.Set;

/**
 * Finds a way a body can walk from a cell to any cell a {@link Destination} accepts: A* (Hart, Nilsson and
 * Raphael, 1968) over the steps {@link Steps} allows, shortest first, with the destination's estimate as the
 * admissible distance to go. A step costs the straight-line distance between the two cells, so a corner costs
 * more than a side and a climb or a drop more than a level step.
 *
 * <p>Capped, as a search that could run on must be: it looks beyond no more than {@link #MOST_EXPANDED} cells,
 * and never at a cell more than {@link #FURTHEST} blocks from the start. Past either it answers that there is
 * no route it can vouch for, never a part of one. Ties are broken the same way every time, so the same world
 * gives the same route.
 *
 * <p>A destination beyond reach (its estimate from the start is more than {@link #FURTHEST}) cannot be found by
 * any route within it. The estimate counts height as the reach does, so a leader high up a stair is beyond reach,
 * and gone towards up the stair, when every cell near them is. Then the search answers with a route towards it: to the cell it looked at that is nearest
 * the destination by the estimate. It stops as soon as it has looked at a cell within {@link #NEAR_ENOUGH} of the
 * nearest any cell within reach could be, or at its budget, or when it has looked at every cell it can reach. A
 * body walks such a leg and searches again from its end.
 */
public final class WayFinder {
    /** Hallonia's own budget: the most cells one search looks beyond from the start. */
    public static final int MOST_EXPANDED = 2_000;
    /** Hallonia's own reach: no cell further than this from the start, in blocks, is looked at. */
    public static final int FURTHEST = 32;
    /**
     * Hallonia's own: a leg towards a destination beyond reach ends at a cell no more than this many blocks further
     * from it than the nearest a cell within reach could be.
     */
    public static final double NEAR_ENOUGH = 1.0;
    /**
     * Hallonia's own: {@link #findUnlessShutIn} looks from the goal's side only once it has looked beyond this many
     * cells from the start, so a shorter search costs nothing more. A way just longer than this pays most for its length:
     * about 2.5 times {@link #MOST_FROM_THE_GOAL} keeps it within a quarter more time, by what the look cost on uneven
     * ground.
     */
    static final int BEFORE_THE_GOAL_SIDE = 384;
    /**
     * Hallonia's own: the most cells a shut-in place is seen to have, wall tops counted where a body could drop in from
     * them. In a closed place every cell found is looked beyond in the end, so once more than this are found the look
     * ends, and the search goes on as without it. So it never looks beyond more cells than this either.
     */
    static final int MOST_FROM_THE_GOAL = 150;

    private WayFinder() {
    }

    public static Route find(Terrain terrain, Cell start, Destination destination) {
        return find(terrain, start, destination, Set.of());
    }

    /**
     * As {@link #find(Terrain, Cell, Destination)}, never taking any of the steps left out ({@link StuckSteps}).
     *
     * <p>The search remembers what the world answers ({@link RememberedTerrain}) for as long as it runs, so the
     * world, the destination and the steps left out must not change during one call. Both callers (the way round
     * and the core route) search synchronously and keep that. The main thread alone does not prove it: another
     * {@link Terrain} or a mod's block could break it.
     */
    public static Route find(Terrain terrain, Cell start, Destination destination, Set<Step> leftOut) {
        return new Search(new RememberedTerrain(terrain), start, destination, leftOut, false).run();
    }

    /**
     * As {@link #find(Terrain, Cell, Destination, Set)}, and it gives up early when the goal is shut in: no way leads
     * out to it from anywhere but a small place round it (a closed room, a shut pen, inside a block, in the air). It
     * looks once from the goal's side too, backwards ({@code GoalSide}), when it has looked beyond
     * {@link #BEFORE_THE_GOAL_SIDE} cells from the start. The search itself isn't changed by that, so a way it finds is
     * the one {@code find} finds.
     *
     * <p>Two things differ, both only when there is no way: {@link Route#lookedAt} isn't all the start can get to, so
     * who needs that asks {@code find}; and a search that would run out of its budget can say there is no route.
     */
    public static Route findUnlessShutIn(Terrain terrain, Cell start, Destination destination, Set<Step> leftOut) {
        return new Search(new RememberedTerrain(terrain), start, destination, leftOut, true).run();
    }

    /**
     * As {@link #find(Terrain, Cell, Destination, Set)} but asking the world every time. For tests and the
     * measurement, which compare the two; the product calls {@code find}.
     */
    public static Route findWithoutMemory(Terrain terrain, Cell start, Destination destination, Set<Step> leftOut) {
        return new Search(terrain, start, destination, leftOut, false).run();
    }

    private record Open(Cell cell, double walked, double estimate, long order) {
        double total() {
            return walked + estimate;
        }
    }

    private static final class Search {
        private static final Comparator<Open> SHORTEST_FIRST = Comparator.comparingDouble(Open::total)
                .thenComparingDouble(Open::estimate)
                .thenComparingLong(Open::order);

        private final Terrain terrain;
        private final Cell start;
        private final Destination destination;
        private final Set<Step> leftOut;
        private final boolean looksFromTheGoalToo;
        private final PriorityQueue<Open> open = new PriorityQueue<>(SHORTEST_FIRST);
        private final Map<Cell, Double> shortest = new HashMap<>();
        private final Map<Cell, Cell> cameFrom = new HashMap<>();
        private final Set<Cell> done = new HashSet<>();
        private long order;
        /** Made when it is first looked from: most searches end before. */
        private GoalSide goalSide;

        Search(Terrain terrain, Cell start, Destination destination, Set<Step> leftOut, boolean looksFromTheGoalToo) {
            this.terrain = terrain;
            this.start = start;
            this.destination = destination;
            this.leftOut = leftOut;
            this.looksFromTheGoalToo = looksFromTheGoalToo;
        }

        Route run() {
            double fromStart = destination.estimateFrom(start);
            boolean beyondReach = fromStart > FURTHEST;
            double nearEnough = fromStart - FURTHEST + NEAR_ENOUGH;
            Open nearest = new Open(start, 0.0, fromStart, -1);
            offer(start, 0.0);
            while (!open.isEmpty()) {
                // A goal beyond reach is walked towards, shut in or not.
                if (!beyondReach && isGoalShutIn()) {
                    return none(Route.Outcome.NO_ROUTE);
                }
                Open next = open.poll();
                if (done.contains(next.cell())) {
                    continue;
                }
                if (destination.isReachedAt(next.cell())) {
                    return Route.found(stepsTo(next.cell()), cellsLookedBeyond());
                }
                if (beyondReach && next.estimate() < nearest.estimate()) {
                    nearest = next;
                }
                if (beyondReach && nearest.estimate() <= nearEnough) {
                    return Route.towards(stepsTo(nearest.cell()), done);
                }
                if (done.size() == MOST_EXPANDED) {
                    return beyondReach ? Route.towards(stepsTo(nearest.cell()), done)
                            : none(Route.Outcome.OUT_OF_BUDGET);
                }
                done.add(next.cell());
                expand(next);
            }
            return beyondReach ? Route.towards(stepsTo(nearest.cell()), done)
                    : none(Route.Outcome.NO_ROUTE);
        }

        private Route none(Route.Outcome outcome) {
            return Route.none(outcome, cellsLookedBeyond(), done);
        }

        private int cellsLookedBeyond() {
            return done.size() + (goalSide == null ? 0 : goalSide.lookedBeyond);
        }

        private boolean isGoalShutIn() {
            if (!looksFromTheGoalToo || done.size() < BEFORE_THE_GOAL_SIDE) {
                return false;
            }
            if (goalSide == null) {
                goalSide = new GoalSide();
            }
            return goalSide.isShutIn();
        }

        private void expand(Open from) {
            for (int[] direction : Steps.DIRECTIONS) {
                Optional<Cell> step = Steps.next(terrain, from.cell(), direction[0], direction[1]);
                if (step.isEmpty() || done.contains(step.get()) || !isWithinReach(step.get())
                        || leftOut.contains(new Step(from.cell(), step.get()))) {
                    continue;
                }
                double walked = from.walked() + from.cell().distanceTo(step.get());
                if (walked < shortest.getOrDefault(step.get(), Double.MAX_VALUE)) {
                    cameFrom.put(step.get(), from.cell());
                    offer(step.get(), walked);
                }
            }
        }

        private void offer(Cell cell, double walked) {
            shortest.put(cell, walked);
            open.add(new Open(cell, walked, destination.estimateFrom(cell), order++));
        }

        private boolean isWithinReach(Cell cell) {
            return start.squaredDistanceTo(cell) <= FURTHEST * FURTHEST;
        }

        private List<Cell> stepsTo(Cell end) {
            List<Cell> steps = new ArrayList<>();
            for (Cell cell = end; !cell.equals(start); cell = cameFrom.get(cell)) {
                steps.add(cell);
            }
            Collections.reverse(steps);
            return steps;
        }

        /**
         * The cells from which a body can get to the goal, looked for backwards from it, breadth first. A step back is
         * no rule of its own: a cell leads here when {@link Steps#next}, asked from that cell, lands here, and the step
         * is one this search may take. So each way the search could find lies, seen from its end, on this side too, up
         * to its first cell after the start, and the search has reached that cell since its first look.
         *
         * <p>The goal is shut in when every cell of this side was looked beyond and the search has reached none of
         * them. In any doubt it isn't: with more cells found than the limit, or a destination that doesn't say its cells.
         */
        private final class GoalSide {
            private final Set<Cell> found = new HashSet<>();
            private final Deque<Cell> waiting = new ArrayDeque<>();
            private boolean mayBeOpen;
            private int lookedBeyond;

            GoalSide() {
                Optional<List<Cell>> ends = destination.cells();
                mayBeOpen = ends.isEmpty();
                for (Cell end : ends.orElse(List.of())) {
                    if (canBeWalkedTo(end)) {
                        add(end);
                    }
                }
            }

            /** The first call looks, until the answer is known; later calls give the same answer and look at nothing. */
            boolean isShutIn() {
                while (!mayBeOpen && !waiting.isEmpty() && found.size() <= MOST_FROM_THE_GOAL) {
                    lookedBeyond++;
                    lookBackFrom(waiting.remove());
                }
                return !mayBeOpen && waiting.isEmpty();
            }

            private void lookBackFrom(Cell to) {
                for (int[] direction : Steps.DIRECTIONS) {
                    for (int up = -Steps.HIGHEST_CLIMB; up <= Steps.SAFE_DROP; up++) {
                        Cell from = to.offset(-direction[0], up, -direction[1]);
                        if (!found.contains(from) && canBeWalkedTo(from) && isStep(from, to, direction)) {
                            add(from);
                        }
                    }
                }
            }

            private boolean isStep(Cell from, Cell to, int[] direction) {
                return Steps.next(terrain, from, direction[0], direction[1]).filter(to::equals).isPresent()
                        && !leftOut.contains(new Step(from, to));
            }

            /** Every step ends where a body can stand, and the search takes none out of its reach. */
            private boolean canBeWalkedTo(Cell cell) {
                return isWithinReach(cell) && terrain.standingHeight(cell).isPresent();
            }

            private void add(Cell cell) {
                found.add(cell);
                waiting.add(cell);
                mayBeOpen |= shortest.containsKey(cell);
            }
        }
    }
}
