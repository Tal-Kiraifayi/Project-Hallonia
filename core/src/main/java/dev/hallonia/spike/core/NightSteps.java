package dev.hallonia.spike.core;

import java.util.function.BooleanSupplier;
import java.util.function.IntSupplier;

/**
 * The loop of one tick of the night, and its one rule: a step that made a search for a way is the last of the tick
 * (issue 458, {@code docs/search-cost-design.md}, section 5; a rate limit, one search a tick, for one companion).
 * Without it a tick of eight steps could make up to six searches of up to {@link WayFinder#MOST_EXPANDED} cells each:
 * a bed that failed, the choice of the next bed, its failure, the choice of a post, and four posts that failed.
 *
 * <p>The rule is applied in this order, and the order matters:
 * <ol>
 *   <li>A step that answers {@code true} ends the tick as it always did, whether or not it searched. The caller does
 *       not stop the steering then: a search that found a way has just made a route, and stopping the steering
 *       forgets it ({@code WayRound.forget}), which would also cancel the jump that route starts with and make the
 *       same search again on the next tick.</li>
 *   <li>A step that answers {@code false} and searched ends the tick too, and the caller stops the steering, as it
 *       does when the steps run out. What the step changed stays: a failed bed is marked failed and the next bed
 *       is chosen on the next tick; a failed post is closed and the next post is already chosen and claimed by the
 *       step itself, only its walk waits for the next tick. A step that fails a place must have finished its
 *       changes before it answers, so that nothing is half done.</li>
 *   <li>A step that answers {@code false} and did not search goes on to the next step, up to {@code mostSteps}.</li>
 * </ol>
 */
public final class NightSteps {
    private NightSteps() {
    }

    /**
     * Takes steps until one is enough for this tick, one made a search, or {@code mostSteps} are taken.
     *
     * @param searchesMade how many searches the companion has made in all; read just before each step and just after
     * @param step one step of the night, true if there is nothing more to do on this tick
     * @return true if a step said it was enough; false if the tick ended otherwise, and the caller stops the steering
     */
    public static boolean take(int mostSteps, IntSupplier searchesMade, BooleanSupplier step) {
        for (int steps = 0; steps < mostSteps; steps++) {
            int before = searchesMade.getAsInt();
            if (step.getAsBoolean()) {
                return true;
            }
            if (searchesMade.getAsInt() > before) {
                return false;
            }
        }
        return false;
    }
}
