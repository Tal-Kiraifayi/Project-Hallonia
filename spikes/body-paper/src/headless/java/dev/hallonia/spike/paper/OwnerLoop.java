package dev.hallonia.spike.paper;

/**
 * Where a scripted owner is, tick by tick, on a loop of corners: it walks each side at a fixed step a tick, then
 * stands for a pause at the corner. Pure arithmetic, no game type (own numbers of the server-time measurement, step 2,
 * the scene "Following"; Hypothesis until it has run).
 *
 * <p>Tick 0 is corner 0. Tick k of a side of length L is at {@code min(k * step, L)} along it; the side takes
 * {@code ceil(L / step)} ticks; the pause follows. The loop then starts over at corner 0.
 */
final class OwnerLoop {
    private final double[][] corners;
    private final double step;
    private final int pause;
    private final int[] walkTicks;
    private final int cycle;

    /** {@code corners} are {dx, dz} pairs, at least two; the way back from the last to the first is a side too. */
    OwnerLoop(double[][] corners, double step, int pause) {
        this.corners = corners;
        this.step = step;
        this.pause = pause;
        this.walkTicks = new int[corners.length];
        int total = 0;
        for (int i = 0; i < corners.length; i++) {
            walkTicks[i] = (int) Math.ceil(length(i) / step);
            total += walkTicks[i] + pause;
        }
        this.cycle = total;
    }

    /** The ticks of one whole loop, pauses included. */
    int cycleTicks() {
        return cycle;
    }

    /** {dx, dz} after {@code tick} ticks of the script, 0 or more. */
    double[] at(int tick) {
        int remaining = tick % cycle;
        for (int i = 0; i < corners.length; i++) {
            int span = walkTicks[i] + pause;
            if (remaining < span) {
                double along = Math.min(Math.min(remaining, walkTicks[i]) * step, length(i));
                double[] from = corners[i];
                double[] to = corners[(i + 1) % corners.length];
                double side = length(i);
                return new double[] {from[0] + (to[0] - from[0]) * along / side,
                        from[1] + (to[1] - from[1]) * along / side};
            }
            remaining -= span;
        }
        return corners[0].clone();
    }

    private double length(int side) {
        double[] from = corners[side];
        double[] to = corners[(side + 1) % corners.length];
        return Math.hypot(to[0] - from[0], to[1] - from[1]);
    }
}
