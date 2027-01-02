package dev.hallonia.spike.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Where a search may end: a test on a cell, and an estimate of what is left to walk that never says more
 * than the walk really is. A* needs the second to stay shortest-first (it is admissible).
 */
public interface Destination {
    boolean isReachedAt(Cell cell);

    /** Blocks still to walk from this cell, at least. Never more than the shortest walk that is left. */
    double estimateFrom(Cell cell);

    /**
     * Every cell {@link #isReachedAt} accepts, each once, whether or not a body can stand there; empty when it does not
     * say, because they are too many to list or not known. A search looks back from them for a goal that is shut in.
     */
    default Optional<List<Cell>> cells() {
        return Optional.empty();
    }

    /**
     * Any cell whose middle is within {@code radius} blocks across of a point, and no more than
     * {@code heightSlack} whole blocks above or below the block that point is in. The estimate is the straight line
     * to the nearest such a cell could be: what is left across to that circle and what is left up or down to those
     * heights, together. A walk there is never shorter than that line, so it is never too much; and it is measured
     * as {@link WayFinder}'s reach is, so a destination high above is not taken to be within reach when no cell of
     * it is.
     */
    static Destination near(double x, double y, double z, double radius, int heightSlack) {
        int pointY = (int) Math.floor(y);
        return new Destination() {
            /** Hallonia's own: in a box of more cells than this round the point, it does not say which are there. */
            private static final double MOST_IN_THE_BOX = 1_000;

            @Override
            public boolean isReachedAt(Cell cell) {
                return across(cell) <= radius && Math.abs(cell.y() - pointY) <= heightSlack;
            }

            @Override
            public double estimateFrom(Cell cell) {
                return Math.hypot(Math.max(0.0, across(cell) - radius), Math.max(0, Math.abs(cell.y() - pointY) - heightSlack));
            }

            /** The cells of a box a little larger than the circle that {@link #isReachedAt} accepts: one rule for both. */
            @Override
            public Optional<List<Cell>> cells() {
                double side = 2.0 * radius + 3.0;
                if (side * side * (2.0 * heightSlack + 1.0) > MOST_IN_THE_BOX) {
                    return Optional.empty();
                }
                List<Cell> cells = new ArrayList<>();
                for (int cellX = (int) Math.floor(x - radius) - 1; cellX <= Math.floor(x + radius) + 1; cellX++) {
                    for (int cellY = pointY - heightSlack; cellY <= pointY + heightSlack; cellY++) {
                        for (int cellZ = (int) Math.floor(z - radius) - 1; cellZ <= Math.floor(z + radius) + 1; cellZ++) {
                            Cell cell = new Cell(cellX, cellY, cellZ);
                            if (isReachedAt(cell)) {
                                cells.add(cell);
                            }
                        }
                    }
                }
                return Optional.of(cells);
            }

            private double across(Cell cell) {
                return Math.hypot(cell.middleX() - x, cell.middleZ() - z);
            }
        };
    }
}
