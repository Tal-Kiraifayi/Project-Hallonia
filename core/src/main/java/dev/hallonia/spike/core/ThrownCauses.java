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

    /** True, and counted, if this cause is new and there is room for it; false if it was told or the room is used. */
    boolean isNew(RuntimeException threw) {
        return told.size() < MOST && told.add(fingerprint(threw));
    }

    /**
     * What a try that threw is told as: each new cause has its line of an unknown error in the log
     * ({@link KnownError#unknownLine}); the first of a run then goes on to the caller, who logs its stack trace, a later
     * one has a second line, {@code line} and the throw, and one with a cause told already is dropped. A log that
     * throws changes nothing.
     *
     * @param where what was tried, for the error's line
     */
    void tell(RuntimeException threw, String where, String line, Consumer<String> say) {
        boolean isTheFirst = told.isEmpty();
        if (!isNew(threw)) {
            return;
        }
        new TickParts().run(() -> say.accept(KnownError.unknownLine(where, threw)));
        if (isTheFirst) {
            throw threw;
        }
        new TickParts().run(() -> say.accept(line + threw));
    }

    /** A new run: nothing is told of yet. */
    void clear() {
        told.clear();
    }

    /** The cause of a throw in one line: its class and the line that threw it, never its message. */
    static String fingerprint(RuntimeException threw) {
        StackTraceElement[] trace = threw.getStackTrace();
        return threw.getClass().getName() + (trace.length == 0 ? "" : " at " + trace[0]);
    }
}
