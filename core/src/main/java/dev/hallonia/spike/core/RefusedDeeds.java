package dev.hallonia.spike.core;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * What one job was refused because its owner may not do it, and when that is enough: other trees or plots are tried,
 * and the third refusal ends the job (owner's ruling of 2026-12-29, issue 511). It counts for the whole job, also over
 * a time set aside, and never starts again. One refused tree, plot or planting is one refusal, whatever its kind.
 *
 * <p>No game types.
 */
public final class RefusedDeeds {
    /** The refusal that ends the job. */
    public static final int LIMIT = 3;

    /** What was refused, as it is told: "cut" and "trees" for "cut 2 of the trees". */
    public record Deed(String verb, String things) {
    }

    private final Map<Deed, Integer> times = new LinkedHashMap<>();

    public void refused(Deed deed) {
        times.merge(deed, 1, Integer::sum);
    }

    public boolean limitReached() {
        return times.values().stream().mapToInt(Integer::intValue).sum() >= LIMIT;
    }

    /**
     * All that was refused, for one sentence: "cut 2 of the trees or plant 1 of the saplings". Empty if nothing was.
     */
    public Optional<String> told() {
        return times.isEmpty() ? Optional.empty() : Optional.of(times.entrySet().stream()
                .map(refused -> phrase(refused.getKey(), refused.getValue()))
                .collect(Collectors.joining(" or ")));
    }

    private static String phrase(Deed deed, int count) {
        return deed.verb() + " " + count + " of the " + deed.things();
    }
}
