package dev.hallonia.spike.core;

/**
 * Which blocks a companion can reach from where it stands: the game's rule for a player, with no game
 * classes. A player reaches a block when the nearest point of the block's cube is less than 4.5 blocks from
 * their eyes ({@code Player.isWithinBlockInteractionRange} and the block-interaction-range attribute, read
 * from the 26.1.2 source; the server allows one block more to forgive lag).
 *
 * <p>Left out: line of sight. A player also has to see the block; this rule does not look for what is in
 * the way.
 */
public final class Reach {
    public static final double BLOCK_REACH = 4.5;

    private Reach() {
    }

    public static boolean covers(double eyeX, double eyeY, double eyeZ, int blockX, int blockY, int blockZ) {
        double dx = gap(eyeX, blockX);
        double dy = gap(eyeY, blockY);
        double dz = gap(eyeZ, blockZ);
        return dx * dx + dy * dy + dz * dz < BLOCK_REACH * BLOCK_REACH;
    }

    /**
     * True if the block is in reach from every spot up to {@code radius} blocks sideways of these eyes, at the
     * same height: from wherever a companion that stops within that distance of a spot ends up standing.
     * Conservative: the farthest such spot is taken to be {@code radius} further sideways from the block than
     * the eyes are, which it can be but never more.
     */
    public static boolean coversFromAnywhereWithin(double radius, double eyeX, double eyeY, double eyeZ,
            int blockX, int blockY, int blockZ) {
        double sideways = Math.hypot(gap(eyeX, blockX), gap(eyeZ, blockZ)) + radius;
        double dy = gap(eyeY, blockY);
        return sideways * sideways + dy * dy < BLOCK_REACH * BLOCK_REACH;
    }

    /** How far a point is outside the one-block span that starts at {@code blockMin}; 0 inside it. */
    private static double gap(double point, int blockMin) {
        return gap(point, blockMin, blockMin + 1);
    }

    /** How far a point is outside the span from {@code min} to {@code max}; 0 inside it. */
    static double gap(double point, double min, double max) {
        return Math.max(0.0, Math.max(min - point, point - max));
    }
}
