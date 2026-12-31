package dev.hallonia.spike.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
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
    /** Hallonia's own budget: the most cells one search looks beyond. */
    public static final int MOST_EXPANDED = 2_000;
    /** Hallonia's own reach: no cell further than this from the start, in blocks, is looked at. */
    public static final int FURTHEST = 32;
    /**
     * Hallonia's own: a leg towards a destination beyond reach ends at a cell no more than this many blocks further
     * from it than the nearest a cell within reach could be.
     */
    public static final double NEAR_ENOUGH = 1.0;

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
        return new Search(new RememberedTerrain(terrain), start, destination, leftOut).run();
    }

    /**
     * As {@link #find(Terrain, Cell, Destination, Set)} but asking the world every time. For tests and the
     * measurement, which compare the two; the product calls {@code find}.
     */
    public static Route findWithoutMemory(Terrain terrain, Cell start, Destination destination, Set<Step> leftOut) {
        return new Search(terrain, start, destination, leftOut).run();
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
        private final PriorityQueue<Open> open = new PriorityQueue<>(SHORTEST_FIRST);
        private final Map<Cell, Double> shortest = new HashMap<>();
        private final Map<Cell, Cell> cameFrom = new HashMap<>();
        private final Set<Cell> done = new HashSet<>();
        private long order;

        Search(Terrain terrain, Cell start, Destination destination, Set<Step> leftOut) {
            this.terrain = terrain;
            this.start = start;
            this.destination = destination;
            this.leftOut = leftOut;
        }

        Route run() {
            double fromStart = destination.estimateFrom(start);
            boolean beyondReach = fromStart > FURTHEST;
            double nearEnough = fromStart - FURTHEST + NEAR_ENOUGH;
            Open nearest = new Open(start, 0.0, fromStart, -1);
            offer(start, 0.0);
            while (!open.isEmpty()) {
                Open next = open.poll();
                if (done.contains(next.cell())) {
                    continue;
                }
                if (destination.isReachedAt(next.cell())) {
                    return Route.found(stepsTo(next.cell()), done.size());
                }
                if (beyondReach && next.estimate() < nearest.estimate()) {
                    nearest = next;
                }
                if (beyondReach && nearest.estimate() <= nearEnough) {
                    return Route.towards(stepsTo(nearest.cell()), done.size());
                }
                if (done.size() == MOST_EXPANDED) {
                    return beyondReach ? Route.towards(stepsTo(nearest.cell()), done.size())
                            : Route.none(Route.Outcome.OUT_OF_BUDGET, done);
                }
                done.add(next.cell());
                expand(next);
            }
            return beyondReach ? Route.towards(stepsTo(nearest.cell()), done.size())
                    : Route.none(Route.Outcome.NO_ROUTE, done);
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
    }
}
