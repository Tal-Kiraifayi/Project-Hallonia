package dev.hallonia.spike.core;

/**
 * How far apart two places are straight across, their height not asked: the one measure for the work area's 16 blocks,
 * for following, and for the rule of where a companion appears when their owner joins ({@link JoinRule}).
 */
public final class HorizontalDistance {
    private HorizontalDistance() {
    }

    /** The distance between ({@code ax}, {@code az}) and ({@code bx}, {@code bz}), in blocks. */
    public static double between(double ax, double az, double bx, double bz) {
        return Math.hypot(ax - bx, az - bz);
    }
}
