package dev.hallonia.spike.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The rules of the server-time runs that need no game, written once for both platforms (issue #177, S0.5.4): the order
 * of the blocks of a job and the test that the run's clock holds what a task takes. The Python judges
 * ({@code spikes/server_time.py}) read the files these rules shape and hold the same two rules for judging.
 */
public final class ServerTimeRules {
    /** The wait really made, less the idle ticks' own time: 4.9 to 5.5 ms (a hair under 5.0 is sound). */
    public static final double WAIT_LOW_MS = 4.9;
    public static final double WAIT_HIGH_MS = 5.5;
    /** How far the whole tick's growth may lie from the wait really made, in ms. */
    public static final double HOLDS_WITHIN_MS = 0.5;

    private ServerTimeRules() {
    }

    /**
     * Whether a job's four blocks start with the side "with" (the hunting rule, in step 3): odd jobs, and even jobs the
     * reverse, but jobs 5 to 8 the other way round. Jobs 1 to 4 give the count 25 the positions 2, 1, 4, 3 and jobs 5
     * to 12 repeat them, so with the plain parity a position and an order would always go together; now each position
     * has both orders and each order six jobs.
     */
    public static boolean withFirst(int job) {
        return (job % 2 == 1) != (job >= 5 && job <= 8);
    }

    /**
     * Whether a floor cell, as offsets of whole blocks from the owner's cell, has any part farther from the owner than
     * the fight's leash ({@link Stance#LEASH}): a companion that walks there has no opponent and walks back, so the
     * scene of step 3 fills such cells with stone, and a companion on the floor is always within the leash.
     */
    public static boolean beyondTheLeash(int dx, int dz) {
        return Math.hypot(Math.abs(dx) + 0.5, Math.abs(dz) + 0.5) > Stance.LEASH;
    }

    /** The middle value, or the mean of the two middle ones; NaN for no values. */
    public static double median(List<Double> values) {
        if (values.isEmpty()) {
            return Double.NaN;
        }
        List<Double> sorted = new ArrayList<>(values);
        Collections.sort(sorted);
        int middle = sorted.size() / 2;
        return sorted.size() % 2 == 1 ? sorted.get(middle) : (sorted.get(middle - 1) + sorted.get(middle)) / 2;
    }

    /**
     * The clock test: the whole tick must be longer by what the task waited. {@code difference} is the median whole
     * tick of the ticks that waited less that of those that did not; {@code waited} is the wait really made, timed
     * with the run's own clock. The wait must be 4.9 to 5.5 ms, and the difference within 0.5 ms of it.
     */
    public static boolean clockTestPasses(double difference, double waited) {
        if (Double.isNaN(difference) || Double.isNaN(waited)) {
            return false;
        }
        boolean waitIsFive = waited >= WAIT_LOW_MS && waited <= WAIT_HIGH_MS;
        boolean tickHoldsIt = Math.abs(difference - waited) <= HOLDS_WITHIN_MS;
        return waitIsFive && tickHoldsIt;
    }
}
