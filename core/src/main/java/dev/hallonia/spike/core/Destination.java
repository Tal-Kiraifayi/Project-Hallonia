package dev.hallonia.spike.core;

/**
 * Where a search may end: a test on a cell, and an estimate of what is left to walk that never says more
 * than the walk really is. A* needs the second to stay shortest-first (it is admissible).
 */
public interface Destination {
    boolean isReachedAt(Cell cell);

    /** Blocks still to walk from this cell, at least. Never more than the shortest walk that is left. */
    double estimateFrom(Cell cell);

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
            @Override
            public boolean isReachedAt(Cell cell) {
                return across(cell) <= radius && Math.abs(cell.y() - pointY) <= heightSlack;
            }

            @Override
            public double estimateFrom(Cell cell) {
                return Math.hypot(Math.max(0.0, across(cell) - radius), Math.max(0, Math.abs(cell.y() - pointY) - heightSlack));
            }

            private double across(Cell cell) {
                return Math.hypot(cell.middleX() - x, cell.middleZ() - z);
            }
        };
    }
}
