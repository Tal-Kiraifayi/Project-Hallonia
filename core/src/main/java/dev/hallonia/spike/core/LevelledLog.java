package dev.hallonia.spike.core;

import java.util.function.BiConsumer;
import java.util.function.Consumer;

/**
 * A server's own log as the session's: an error's line ({@link KnownError#isLine}) is a warning, so that it is seen
 * where information is filtered out; any other line is information; and a trouble is an error with its stack trace.
 *
 * @param error takes the line and what was thrown, which the server's log writes as a stack trace
 */
public record LevelledLog(Consumer<String> information, Consumer<String> warning,
                          BiConsumer<String, RuntimeException> error) implements SessionLog {
    @Override
    public void line(String line) {
        (KnownError.isLine(line) ? warning : information).accept(line);
    }

    @Override
    public void trouble(String line, RuntimeException trouble) {
        error.accept(line, trouble);
    }
}
