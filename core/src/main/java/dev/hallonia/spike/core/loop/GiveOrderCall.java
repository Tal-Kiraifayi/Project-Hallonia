package dev.hallonia.spike.core.loop;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/**
 * A {@code give_order} call's inputs as the AI sent them (loop contract, section 1), split into what the core checks
 * and what the game's entry point checks: the event it answers, the word, the word's own arguments (every other input,
 * each checked by the entry point), and the model the AI says it is.
 *
 * @param eventId the event the order answers; {@code null} if none was given as text. The loop checks the order by
 *     this one
 * @param word the order word, or empty for a word outside the list (open point c)
 * @param arguments every input but {@code event_id}, {@code word} and {@code model}
 * @param model the model the AI says it is, cut at 64 characters; empty if not given as text. It never refuses an
 *     order (contract, section 5, Proposed)
 * @param givenWord the {@code word} input as the AI sent it, for the decision log's {@code order_received} line
 *     (section 5); {@code null} if none was sent
 * @param givenEventId the {@code event_id} input as the AI sent it, for the decision log's lines (section 5: a value
 *     that is not text is written as it was sent); {@code null} if none was sent
 */
public record GiveOrderCall(String eventId, Optional<OrderWord> word, Map<String, Object> arguments,
                            Optional<String> model, Object givenWord, Object givenEventId) {
    public static final String EVENT_ID = "event_id";
    public static final String WORD = "word";
    public static final String MODEL = "model";

    public static GiveOrderCall read(Map<String, ?> inputs) {
        Map<String, Object> arguments = new HashMap<>(inputs);
        Object eventId = arguments.remove(EVENT_ID);
        Object word = arguments.remove(WORD);
        Object model = arguments.remove(MODEL);
        return new GiveOrderCall(eventId instanceof String id ? id : null, OrderWord.of(word), arguments,
                model instanceof String self ? Optional.of(TextCut.person(self, TextCut.NAME)) : Optional.empty(),
                word, eventId);
    }
}
