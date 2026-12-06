package dev.hallonia.spike.core;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/**
 * Steps a body was stuck on, kept out of the next searches for a while. The blocks did not show why it could not
 * take the step (another body in the way, a shape the terrain reads wrong), so the step is not trusted again
 * until {@link #FORGET_AFTER_TICKS} have passed, by when whatever was in the way may have gone.
 */
public final class StuckSteps {
    /** Hallonia's own: how long a step it was stuck on is left out of its searches, in ticks (10 seconds). */
    public static final int FORGET_AFTER_TICKS = 200;

    private final Map<Step, Long> leftOutUntil = new HashMap<>();

    /** It was stuck on this step at tick {@code now}. */
    public void remember(Step step, long now) {
        leftOutUntil.put(step, now + FORGET_AFTER_TICKS);
    }

    /** The steps still left out at tick {@code now}; those whose time is up are forgotten. */
    public Set<Step> leftOutAt(long now) {
        leftOutUntil.values().removeIf(until -> until <= now);
        return Set.copyOf(leftOutUntil.keySet());
    }
}
