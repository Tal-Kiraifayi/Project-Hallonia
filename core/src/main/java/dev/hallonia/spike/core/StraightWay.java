package dev.hallonia.spike.core;

import java.util.Optional;
import java.util.function.Predicate;

/**
 * Whether the straight way from where a body stands to a spot is closed by something solid. The one-step question
 * ({@link Steps#next}) is asked along the columns the line to the spot crosses, in the order it crosses them, from the
 * column the body's middle is in up to the spot's own column, which is not asked. The first step the body cannot take
 * decides, unless the game side says nothing solid stands where it would step: what counts as solid is its answer, not
 * this class's (a grown leaf, which the body breaks on its straight way, does not). There the way is open, and the line
 * is followed on at the same height.
 *
 * <p>The spot's own column is not asked, so a drop lying where a body cannot stand, such as on a cut trunk's stump
 * under the logs above, is walked at straight and taken from beside it, within the pickup's reach.
 *
 * <p>Known limit (known issue HAL-DEF-12): a line through the very corner where two solid columns meet is asked as one
 * step across the corner; the step is refused, but the cell it steps into is open, so the answer is "open", and the drop
 * is walked at straight as before this rule.
 *
 * <p>Hallonia's own rule (known issue HAL-DEF-10): a drop whose straight way this calls closed is walked round to. It
 * finds no way and plans nothing; it answers yes or no, for the one drop being fetched.
 */
public final class StraightWay {
    private StraightWay() {
    }

    /**
     * True if, walking the line from (fromX, fromZ), the body's middle, which stands in {@code start}, to (toX, toZ), the
     * body comes to a step it cannot take ({@link Steps#next}) where {@code solid} says that something solid stands in
     * the cell it would step into. {@code solid} is the game side's answer, asked of the cell at the height the body
     * walks at.
     */
    public static boolean isClosedBySomethingSolid(Terrain terrain, Cell start, double fromX, double fromZ, double toX,
                                                   double toZ, Predicate<Cell> solid) {
        int endX = (int) Math.floor(toX);
        int endZ = (int) Math.floor(toZ);
        Crossings alongX = new Crossings(fromX, toX - fromX);
        Crossings alongZ = new Crossings(fromZ, toZ - fromZ);
        Cell at = start;
        while (Math.min(alongX.next, alongZ.next) < 1.0) {
            boolean crossesX = alongX.next <= alongZ.next;
            boolean crossesZ = alongZ.next <= alongX.next;
            int dx = crossesX ? alongX.direction : 0;
            int dz = crossesZ ? alongZ.direction : 0;
            if (at.x() + dx == endX && at.z() + dz == endZ) {
                return false;
            }
            Optional<Cell> stepped = Steps.next(terrain, at, dx, dz);
            Cell ahead = at.offset(dx, 0, dz);
            if (stepped.isEmpty() && solid.test(ahead)) {
                return true;
            }
            at = stepped.orElse(ahead);
            if (crossesX) {
                alongX.passOne();
            }
            if (crossesZ) {
                alongZ.passOne();
            }
        }
        return false;
    }

    /**
     * Where a line crosses from one column into the next along one axis, as fractions of the line's length from its
     * start: {@code next} is the next crossing, and each crossing after it is {@code each} further on.
     */
    private static final class Crossings {
        final int direction;
        final double each;
        double next;

        Crossings(double from, double across) {
            direction = (int) Math.signum(across);
            each = across == 0.0 ? Double.POSITIVE_INFINITY : 1.0 / Math.abs(across);
            double toTheEdge = direction > 0 ? Math.floor(from) + 1.0 - from : from - Math.floor(from);
            next = across == 0.0 ? Double.POSITIVE_INFINITY : toTheEdge / Math.abs(across);
        }

        void passOne() {
            next += each;
        }
    }
}
