package dev.hallonia.spike.core;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.stream.Collectors;

/**
 * What a job was told when it asked whether its owner may take an item from the ground, kept for the job: a pickup
 * looks every tick, and each item entity is asked about once, a refusal above all. A new job starts with none.
 */
public final class AskedOnce {
    /** What came of a question. */
    public enum Answer {
        YES,
        /** A real refusal: the owner was asked and a plugin said no. */
        NO,
        /** The owner could not be asked (offline, in another world): a no for now, not remembered. */
        NO_ANSWER
    }

    private final Map<UUID, Answer> answers = new HashMap<>();

    /**
     * The answer for this item: remembered if there is one, else the question is asked now. A yes and a no are
     * remembered, {@link Answer#NO_ANSWER} is not, and neither is a question that throws.
     */
    public Answer ask(UUID item, Supplier<Answer> question) {
        Answer known = answers.get(item);
        if (known != null) {
            return known;
        }
        Answer answer = question.get();
        if (answer != Answer.NO_ANSWER) {
            answers.put(item, answer);
        }
        return answer;
    }

    /** Forgets what was answered for this item, so that it is asked about again: a yes for a stack that is no more. */
    public void forget(UUID item) {
        answers.remove(item);
    }

    public boolean isRefused(UUID item) {
        return answers.get(item) == Answer.NO;
    }

    /** The items refused so far. */
    public Set<UUID> refused() {
        return answers.entrySet().stream().filter(answer -> answer.getValue() == Answer.NO).map(Map.Entry::getKey)
                .collect(Collectors.toSet());
    }
}
