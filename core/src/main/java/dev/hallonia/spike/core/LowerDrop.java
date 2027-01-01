package dev.hallonia.spike.core;

/**
 * A drop lying lower than the pickup reaches down (known issue HAL-DEF-12, case 1). The pickup reaches {@code reach}
 * below the body's feet; a walk round that stops at a distance across only leaves the body on the higher ground beside
 * such a drop. For it the body walks to the middle of the drop's column, where the drop is within reach wherever in its
 * column it lies, and the way round looks for a cell in that column.
 */
public final class LowerDrop {
    /** How close to the middle of the drop's column the body walks: the way round's own search radius is 0.5. */
    public static final double STOP_DISTANCE = 0.1;
    /** Where a standing body starts again: twice the stop, so it never starts and stops on the same distance. */
    public static final double START_DISTANCE = 0.2;

    private LowerDrop() {
    }

    /** True if the drop lies more than {@code reach} below the body's feet. */
    public static boolean isLowerThan(double dropY, double feetY, double reach) {
        return dropY < feetY - reach;
    }

    /** The middle of the column that the coordinate lies in. */
    public static double middleOfColumn(double coordinate) {
        return Math.floor(coordinate) + 0.5;
    }
}
