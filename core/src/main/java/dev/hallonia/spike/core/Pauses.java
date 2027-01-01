package dev.hallonia.spike.core;

import java.util.function.BooleanSupplier;

/**
 * How often a job has been paused, so that a step which lets other code run can see afterwards whether the job was
 * paused meanwhile. Another plugin's listener runs inside a question asked of the server and may set the job aside; the
 * answer then belongs to a job that is no longer running, and nothing may be done with it.
 *
 * <p>No game types.
 */
public final class Pauses {
    private int count;

    /** The job was paused, set aside or ended. */
    public void note() {
        count++;
    }

    /** Asked later, true once a pause has been noted after this call. */
    public BooleanSupplier sinceNow() {
        int before = count;
        return () -> count != before;
    }
}
