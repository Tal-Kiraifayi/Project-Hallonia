package dev.hallonia.spike.core;

/**
 * How far apart two places are straight across, their height not asked. Following and the work area's leash
 * ({@code FollowSteering.horizontalDistance}) and the rule of where a companion appears when their owner joins
 * ({@link JoinRule}) measure with it. The work area's tree and crop searches ({@code Tree}, {@code Crops}) and the
 * cells round a spot ({@link NearbyCells}) count block columns by the same measure in code of their own.
 */
public final class HorizontalDistance {
    private HorizontalDistance() {
    }

    /** The distance between ({@code ax}, {@code az}) and ({@code bx}, {@code bz}), in blocks. */
    public static double between(double ax, double az, double bx, double bz) {
        return Math.hypot(ax - bx, az - bz);
    }
}
