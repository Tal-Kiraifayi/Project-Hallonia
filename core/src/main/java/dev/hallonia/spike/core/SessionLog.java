package dev.hallonia.spike.core;

import java.util.function.Consumer;

/**
 * Where the session's log lines go, each whole ({@link SessionWords#line}). Trusted not to throw. Also a plain consumer
 * of lines, for the parts that have no trouble to log.
 */
@FunctionalInterface
public interface SessionLog extends Consumer<String> {
    void line(String line);

    @Override
    default void accept(String line) {
        line(line);
    }

    /**
     * Something threw, and the session carries on. One line with the trouble at its end, unless the platform logs it in
     * its own way, for example with its stack trace.
     */
    default void trouble(String line, RuntimeException trouble) {
        line(line + ": " + trouble);
    }
}
