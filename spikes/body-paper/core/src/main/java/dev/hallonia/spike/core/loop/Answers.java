package dev.hallonia.spike.core.loop;

import java.util.Map;

/** The tools' answers, each one JSON object in the tool result's text (loop contract, section 1), built in one place. */
public final class Answers {
    public static final String HERE = "here";
    public static final String NONE = "none";
    public static final String NO_COMPANION = "no_companion";
    public static final String MORE_THAN_ONE_COMPANION = "more_than_one_companion";
    /** Contract, section 6: the main server thread did not answer within 2 seconds. */
    public static final String SERVER_BUSY = "server_busy";

    private Answers() {
    }

    static Map<String, Object> event(QueuedEvent event) {
        return Map.of("event", event.toMap());
    }

    /** The wait timer ran out; {@code companion} says whether one candidate is there ({@link #HERE}) or none ({@link #NONE}). */
    static Map<String, Object> nothingYet(String companion) {
        return Map.of("nothing_yet", true, "companion", companion);
    }

    static Map<String, Object> sessionEnded() {
        return Map.of("session_ended", true);
    }

    static Map<String, Object> replaced() {
        return Map.of("replaced", true);
    }

    static Map<String, Object> refused(String why) {
        return Map.of("refused", why);
    }

    static Map<String, Object> snapshot(Snapshot snapshot) {
        return Map.of("snapshot", snapshot.toMap());
    }
}
