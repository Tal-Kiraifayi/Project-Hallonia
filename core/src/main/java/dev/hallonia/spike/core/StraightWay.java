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
 * <p>The body is 0.6 wide, so the question is asked along three lines, its middle's and the two parallel to it at the
 * two sides of the body (known issue HAL-DEF-12, cases 2 and 3): a solid block that only a side of the body meets
 * closes the way, and so does the corner where two solid columns meet, which the middle's line crosses in one step.
 * The side lines are asked as far as the middle line is, up to the spot's own column, which is not asked on any of
 * them.
 *
 * <p>Hallonia's own rule (known issue HAL-DEF-10): a drop whose straight way this calls closed is walked round to. It
 * finds no way and plans nothing; it answers yes or no, for the one drop being fetched.
 */
public final class StraightWay {
    /**
     * How far from the middle of the line the two more lines run, one at each side: half the body's width of 0.6, less
     * a hundredth, so that a body pressed against a wall (its side on the wall's face, and the face is the edge of the
     * next column) does not read as meeting the wall's column.
     */
    private static final double SIDE = 0.3 - 0.01;

    /** The answer of {@link #alongOneLine} for a closed way; otherwise it answers a fraction of the line, 0 to 1. */
    private static final double CLOSED = -1.0;

    private static boolean isClosed(double answer) {
        return answer == CLOSED;
    }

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
        double middleEnds = alongOneLine(terrain, start, fromX, fromZ, toX, toZ, solid, endX, endZ, 1.0);
        if (isClosed(middleEnds)) {
            return true;
        }
        double length = Math.hypot(toX - fromX, toZ - fromZ);
        if (length == 0.0) {
            return false;
        }
        double acrossX = -(toZ - fromZ) / length * SIDE;
        double acrossZ = (toX - fromX) / length * SIDE;
        return isClosed(alongOneLine(terrain, start, fromX + acrossX, fromZ + acrossZ, toX + acrossX,
                toZ + acrossZ, solid, endX, endZ, middleEnds))
                || isClosed(alongOneLine(terrain, start, fromX - acrossX, fromZ - acrossZ, toX - acrossX,
                toZ - acrossZ, solid, endX, endZ, middleEnds));
    }

    /**
     * Follows one line, as the class comment says, up to the fraction {@code until} of its length. Answers {@link
     * #CLOSED}
     * if the way is closed on it; otherwise the fraction at which it enters the spot's column, or 1 if it does
     * not. A line that starts in another column than the body's (a side of the body reaches over a column's edge) first
     * steps into that column, and asks the same question of that step.
     */
    private static double alongOneLine(Terrain terrain, Cell start, double fromX, double fromZ, double toX, double toZ,
                                       Predicate<Cell> solid, int endX, int endZ, double until) {
        Cell at = start;
        int firstX = (int) Math.floor(fromX);
        int firstZ = (int) Math.floor(fromZ);
        if (firstX == endX && firstZ == endZ && (firstX != start.x() || firstZ != start.z())) {
            return 0.0;
        }
        if (firstX != start.x() || firstZ != start.z()) {
            at = stepOver(terrain, at, firstX - at.x(), firstZ - at.z(), solid);
            if (at == null) {
                return CLOSED;
            }
        }
        Crossings alongX = new Crossings(fromX, toX - fromX);
        Crossings alongZ = new Crossings(fromZ, toZ - fromZ);
        while (Math.min(alongX.next, alongZ.next) < until) {
            boolean crossesX = alongX.next <= alongZ.next;
            boolean crossesZ = alongZ.next <= alongX.next;
            int dx = crossesX ? alongX.direction : 0;
            int dz = crossesZ ? alongZ.direction : 0;
            if (at.x() + dx == endX && at.z() + dz == endZ) {
                return Math.min(alongX.next, alongZ.next);
            }
            at = stepOver(terrain, at, dx, dz, solid);
            if (at == null) {
                return CLOSED;
            }
            if (crossesX) {
                alongX.passOne();
            }
            if (crossesZ) {
                alongZ.passOne();
            }
        }
        return 1.0;
    }

    /** The cell the body comes to by the step, or null if it cannot step and something solid stands where it would. */
    private static Cell stepOver(Terrain terrain, Cell at, int dx, int dz, Predicate<Cell> solid) {
        Optional<Cell> stepped = Steps.next(terrain, at, dx, dz);
        Cell ahead = at.offset(dx, 0, dz);
        if (stepped.isEmpty() && solid.test(ahead)) {
            return null;
        }
        return stepped.orElse(ahead);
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
