package dev.hallonia.spike.core;

import java.util.HashSet;
import java.util.Set;
import java.util.function.Consumer;

/**
 * The causes a run of tries has thrown, each told once and no more than {@link #MOST} of them, so that a step that
 * throws at every try is not logged at every try (issue 432). A cause is the exception's class and the line that threw
 * it, not its message, which may name the new body and so be new at each try. Used by the return after a death
 * ({@link Resurrection}) and by the making of a body ({@link BodyPresence}).
 */
final class ThrownCauses {
    /** How many causes are told apart; what throws after that is not told. */
    static final int MOST = 10;

    private final Set<String> told = new HashSet<>();

    /** True if nothing has been told of yet. */
    boolean isEmpty() {
        return told.isEmpty();
    }

    /** True, and counted, if this cause is new and there is room for it; false if it was told or the room is used. */
    boolean isNew(RuntimeException threw) {
        return told.size() < MOST && told.add(causeOf(threw));
    }

    /**
     * What a try that threw is told as: the first of a run goes on to the caller, a later one with a new cause has its
     * line in the log, {@code line} and the throw, and one with a cause told already is dropped. A log that throws
     * changes nothing.
     */
    void tell(RuntimeException threw, String line, Consumer<String> say) {
        boolean isTheFirst = told.isEmpty();
        if (!isNew(threw)) {
            return;
        }
        if (isTheFirst) {
            throw threw;
        }
        new TickParts().run(() -> say.accept(line + threw));
    }

    /** A new run: nothing is told of yet. */
    void clear() {
        told.clear();
    }

    private static String causeOf(RuntimeException threw) {
        StackTraceElement[] trace = threw.getStackTrace();
        return threw.getClass().getName() + (trace.length == 0 ? "" : " at " + trace[0]);
    }
}
