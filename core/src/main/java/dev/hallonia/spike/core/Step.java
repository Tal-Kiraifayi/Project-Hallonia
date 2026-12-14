package dev.hallonia.spike.core;

import java.util.Locale;

/** One step of a route, from a cell to the next: what a body that got stuck was stuck on. */
public record Step(Cell from, Cell to) {
    /**
     * The game's own: a mob following a path is at a node only while its feet are less than this above or below the
     * node's block ({@code PathNavigation.getMaxVerticalDistanceToWaypoint}, 26.1.2 source, 1.0).
     */
    static final double AT_NODE_HEIGHT = 1.0;

    /** True if the step goes down into a lower block: a drop, which the body falls. */
    public boolean isDrop() {
        return to.y() < from.y();
    }

    /**
     * True if a body with its feet at {@code feet} is down at the end of this step. A step that is no drop is at any
     * height: whether it is there is the walker's to say, across. After a drop, only once its feet are within
     * {@link #AT_NODE_HEIGHT} of the block it drops into: until then it is still falling, and still carried across,
     * so it must keep aiming at where it lands.
     */
    public boolean isDownAt(double feet) {
        return !isDrop() || Math.abs(feet - to.y()) < AT_NODE_HEIGHT;
    }

    /** "x y z to x y z", for a log line. */
    public String describe() {
        return String.format(Locale.ROOT, "%d %d %d to %d %d %d", from.x(), from.y(), from.z(), to.x(), to.y(), to.z());
    }
}
