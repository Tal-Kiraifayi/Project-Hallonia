package dev.hallonia.spike.core.loop;

import dev.hallonia.spike.core.KnownError;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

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

    /** {@code stop}'s one answer, whether an AI was attached or not. */
    static Map<String, Object> stopped() {
        return Map.of("stopped", true);
    }

    static Map<String, Object> refused(String why) {
        return Map.of("refused", why);
    }

    static Map<String, Object> snapshot(Snapshot snapshot) {
        return Map.of("snapshot", snapshot.toMap());
    }

    /**
     * {@code give_order}'s answer (contract, section 1): the outcome, the effects in the order they happened, the lines
     * the owner was told, and the companion's version after the order.
     */
    static Map<String, Object> order(Outcome outcome, List<Effect> effects, List<String> saidToOwner, long version) {
        Map<String, Object> answer = orderWithNoVersion(outcome, effects, saidToOwner);
        answer.put("version", version);
        return answer;
    }

    /** The answer when no one companion was selected: {@code version} is left out (contract, section 1). */
    static Map<String, Object> orderRefused(Outcome refusal) {
        return orderWithNoVersion(refusal, List.of(), List.of());
    }

    /** This answer, with the known error behind it if there is one: its code and what to do (contract, section 1). */
    static Map<String, Object> because(Map<String, Object> answer, Optional<KnownError> why) {
        if (why.isEmpty()) {
            return answer;
        }
        Map<String, Object> withWhy = new LinkedHashMap<>(answer);
        withWhy.put("error", Map.of("code", why.get().code(), "do", why.get().action()));
        return withWhy;
    }

    private static Map<String, Object> orderWithNoVersion(Outcome outcome, List<Effect> effects, List<String> saidToOwner) {
        Map<String, Object> answer = new LinkedHashMap<>();
        answer.put("outcome", outcome.wire());
        answer.put("effects", effects.stream().map(Effect::wire).toList());
        answer.put("said_to_owner", List.copyOf(saidToOwner));
        return answer;
    }
}
