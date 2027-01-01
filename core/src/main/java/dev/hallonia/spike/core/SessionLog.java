package dev.hallonia.spike.core;

/** Where the session's log lines go, each whole ({@link SessionWords#line}). Trusted not to throw. */
@FunctionalInterface
public interface SessionLog {
    void line(String line);

    /**
     * Something threw, and the session carries on. One line with the trouble at its end, unless the platform logs it in
     * its own way, for example with its stack trace.
     */
    default void trouble(String line, RuntimeException trouble) {
        line(line + ": " + trouble);
    }
}
