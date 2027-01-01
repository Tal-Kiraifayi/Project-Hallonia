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

    /** A log for events: each goes on to {@code log} as its whole line ({@link #line}), a trouble as a trouble. */
    public SessionLog linesTo(SessionLog log) {
        return new SessionLog() {
            @Override
            public void line(String event) {
                log.line(SessionWords.this.line(event));
            }

            @Override
            public void trouble(String event, RuntimeException trouble) {
                log.trouble(SessionWords.this.line(event), trouble);
            }
        };
    }
}
