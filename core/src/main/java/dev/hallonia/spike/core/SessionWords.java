package dev.hallonia.spike.core;

import java.util.function.UnaryOperator;

/**
 * The words a platform gives its session.
 *
 * @param name the one name every companion of the session carries
 * @param linePrefix what each log line starts with, before the name
 * @param welcome the line a joining owner is told, from the name
 */
public record SessionWords(String name, String linePrefix, UnaryOperator<String> welcome) {
    /**
     * A log line, whole: the prefix, the name, "|" and the event (for example "HALLONIA|demo|Ranger|body spawned"). An
     * error's line is whole already ({@link KnownError#withPrefix}).
     */
    public String line(String event) {
        return KnownError.withPrefix(linePrefix + name + "|", event);
    }
}
