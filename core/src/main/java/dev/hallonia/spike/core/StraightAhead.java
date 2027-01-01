package dev.hallonia.spike.core;

/**
 * The column a body walking straight at a point enters next, as (dx, dz), each -1, 0 or 1 from the column its middle
 * is in, and whether that step is one {@link Steps} allows. It is read off the line the body walks, a short way
 * ahead of its middle, not rounded to the nearest of the eight directions: at a slant of less than 22.5 degrees the
 * nearest direction runs along a fence while the line runs into it.
 *
 * <p>Hallonia's own rule (issue 10 in the body test plan): a body walking straight asks this before each stride, so
 * that its middle never crosses into a column it could not step to, such as a fence's, where a search can take no
 * step. A route's legs already answer the same question of {@link Steps}.
 *
 * @param dx the column across, -1, 0 or 1
 * @param dz the column along, -1, 0 or 1; (0, 0) while the point ahead is still in its own column
 */
public record StraightAhead(int dx, int dz) {
    /**
     * Hallonia's own: how far ahead of its middle it looks, in blocks. More than a body walks or sprints in a tick in
     * ordinary conditions (0.283 at most: a sprint in the air, 0.026 times 0.98 over 1 - 0.91 = 0.28311; 0.281 on the
     * ground, measured by the long-walk checks; 0.196 in water), so its middle never crosses into a column before the
     * step into it has been asked; less than a block, so the point ahead is in its own column or one beside it. Not
     * in every condition: with Dolphin's Grace in still water a body keeps 0.96 and settles at 0.0196 / 0.04 = 0.49,
     * which is under this 0.5 by 0.01 only, and a current adds to that. A walking body has the same limit.
     */
    public static final double LOOK_AHEAD = 0.5;

    /** The column the point {@link #LOOK_AHEAD} along the line from (x, z) towards (aimX, aimZ) is in, or the aim's if nearer. */
    public static StraightAhead towards(double x, double z, double aimX, double aimZ) {
        double across = Math.hypot(aimX - x, aimZ - z);
        double ahead = across == 0.0 ? 0.0 : Math.min(LOOK_AHEAD, across) / across;
        double pointX = x + (aimX - x) * ahead;
        double pointZ = z + (aimZ - z) * ahead;
        return new StraightAhead((int) Math.floor(pointX) - (int) Math.floor(x), (int) Math.floor(pointZ) - (int) Math.floor(z));
    }

    /**
     * True if it may walk on: the point ahead is still in its own column, or the step from {@code here}, the cell it
     * stands in, into the column ahead is one {@link Steps} allows.
     */
    public boolean isOpenFrom(Terrain terrain, Cell here) {
        return (dx == 0 && dz == 0) || Steps.next(terrain, here, dx, dz).isPresent();
    }
}
