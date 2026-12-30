package dev.hallonia.spike.core;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.stream.Collectors;

/**
 * What a job was told when it asked whether its owner may take an item from the ground, kept for the job: a pickup
 * looks every tick, and each item entity is asked about once, a refusal above all. A new job starts with none.
 */
public final class AskedOnce {
    private final Map<UUID, Boolean> answers = new HashMap<>();

    /**
     * The answer for this item: remembered if there is one, else the question is asked now and its answer remembered.
     * A question that throws leaves nothing remembered.
     */
    public boolean allowed(UUID item, BooleanSupplier question) {
        Boolean known = answers.get(item);
        if (known != null) {
            return known;
        }
        boolean answer = question.getAsBoolean();
        answers.put(item, answer);
        return answer;
    }

    public boolean isRefused(UUID item) {
        return Boolean.FALSE.equals(answers.get(item));
    }

    /** The items refused so far. */
    public Set<UUID> refused() {
        return answers.entrySet().stream().filter(answer -> !answer.getValue()).map(Map.Entry::getKey)
                .collect(Collectors.toSet());
    }
}
