package dev.hallonia.spike.core;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Steps a body was stuck on, kept out of the next searches for a while. The blocks did not show why it could not
 * take the step (another body in the way, a shape the terrain reads wrong), so the step is not trusted again
 * until {@link #FORGET_AFTER_TICKS} have passed, by when whatever was in the way may have gone. A step names only
 * cells, so each is kept with the name of the world it was stuck in: the same cells in another world are another
 * place, and are not left out there.
 */
public final class StuckSteps {
    /** Hallonia's own: how long a step it was stuck on is left out of its searches, in ticks (10 seconds). */
    public static final int FORGET_AFTER_TICKS = 200;

    /** A step in the world of this name. */
    private record WorldStep(String world, Step step) {
    }

    private final Map<WorldStep, Long> leftOutUntil = new HashMap<>();

    /** It was stuck on this step, in the world of this name, at tick {@code now}. */
    public void remember(String world, Step step, long now) {
        leftOutUntil.put(new WorldStep(world, step), now + FORGET_AFTER_TICKS);
    }

    /** The steps still left out in the world of this name at tick {@code now}; those whose time is up are forgotten. */
    public Set<Step> leftOutAt(String world, long now) {
        leftOutUntil.values().removeIf(until -> until <= now);
        return leftOutUntil.keySet().stream()
                .filter(stuck -> stuck.world().equals(world))
                .map(WorldStep::step)
                .collect(Collectors.toUnmodifiableSet());
    }
}
