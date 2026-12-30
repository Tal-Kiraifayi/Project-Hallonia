package dev.hallonia.spike.core;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * The items on the ground that a job was refused when it asked whether its owner may take them, kept for the job: a
 * pickup looks every tick, and an item refused once is not asked about again. A yes is never kept: it holds for the
 * moment it was given in, and an item that still lies there later may lie in another place or be another stack. A new
 * job starts with none.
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

    private final Set<UUID> refused = new HashSet<>();

    /**
     * No for an item refused before; else the question is asked now. Only a no is remembered: not a yes, not
     * {@link Answer#NO_ANSWER}, and not a question that throws.
     */
    public Answer ask(UUID item, Supplier<Answer> question) {
        if (refused.contains(item)) {
            return Answer.NO;
        }
        Answer answer = question.get();
        if (answer == Answer.NO) {
            refused.add(item);
        }
        return answer;
    }

    public boolean isRefused(UUID item) {
        return refused.contains(item);
    }

    /** The items refused so far. */
    public Set<UUID> refused() {
        return Set.copyOf(refused);
    }
}
