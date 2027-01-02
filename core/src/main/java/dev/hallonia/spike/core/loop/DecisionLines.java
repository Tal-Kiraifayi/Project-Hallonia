package dev.hallonia.spike.core.loop;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Every line kind of the decision log, each made in one method with its fields in the order the loop contract's
 * section 5 gives them and its tier from that table (the Epic 0 design, S0.2.5, criterion 1). The loop calls these at
 * the moment the thing a line records is done, with the time it reads then; nothing here reads a clock.
 *
 * <p>Text a player wrote reaches the log only as the owner's {@code words} of a request, on its {@code event_made} line
 * (contract, section 5, "Text written by players in the log"; S0.2.5, criterion 4). No line kind has a field for a
 * secret: decision 6 creates none.
 */
public final class DecisionLines {
    /**
     * {@code companion_made}'s {@code why}: their owner joined, {@code /companion fresh}, or a new companion took the
     * place of one that could not recover.
     */
    public enum Made {
        JOINED, FRESH, REPLACED;

        String wire() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    /**
     * {@code companion_ended}'s {@code why}: their owner left, {@code /companion fresh} replaced them, a new companion
     * took their place because they could not recover, or the server stopped.
     */
    public enum Ended {
        LEFT, FRESH, REPLACED, SERVER_STOP;

        String wire() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    /**
     * {@code event_dropped}'s {@code why}, one for each rule that drops an event (contract, section 6): the queue full
     * ("When full"); an order from the AI that raised the version (N5); an order the owner typed (N11, and N5 for a
     * goal-finished or timer); the AI gone (N7); the companion ended ("Events belong to one companion").
     */
    public enum Dropped {
        QUEUE_FULL, AI_ORDER, TYPED_ORDER, AI_GONE, COMPANION_ENDED;

        String wire() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    private DecisionLines() {
    }

    public static LogLine companionMade(Instant t, String companion, Made why) {
        return line(t, LogLine.Kind.COMPANION_MADE, companion, LogLine.Tier.GAME, "why", why.wire());
    }

    public static LogLine companionEnded(Instant t, String companion, Ended why) {
        return line(t, LogLine.Kind.COMPANION_ENDED, companion, LogLine.Tier.GAME, "why", why.wire());
    }

    /** The app sent {@code initialize}; {@code client} is its name and version as it sent them. */
    public static LogLine clientConnected(Instant t, String companion, Map<String, Object> client) {
        return line(t, LogLine.Kind.CLIENT_CONNECTED, companion, LogLine.Tier.GAME, "client", client);
    }

    /** {@code client}: the last connected, or {@code null} if no app has sent {@code initialize} in this server run. */
    public static LogLine attached(Instant t, String companion, Map<String, Object> client) {
        return line(t, LogLine.Kind.ATTACHED, companion, LogLine.Tier.AI, "client", client);
    }

    /** About the companion the AI drove as it went, or none ({@link WentAway#companion}). */
    public static LogLine gone(Instant t, WentAway wentAway) {
        return line(t, LogLine.Kind.GONE, wentAway.companion().orElse(null), LogLine.Tier.AI, "why",
                wentAway.why().name().toLowerCase(Locale.ROOT));
    }

    public static LogLine waitReplaced(Instant t, String companion) {
        return new LogLine(t, LogLine.Kind.WAIT_REPLACED, companion, LogLine.Tier.GAME, Map.of());
    }

    /**
     * An event queued, or dropped as it arrived: the whole snapshot, so this line is the snapshot reference the AI
     * decision design asks for. Tier {@code owner} for a request, the owner having asked; 1 for every other kind, a row
     * of the table having decided to escalate.
     */
    public static LogLine eventMade(Instant t, String companion, QueuedEvent event) {
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("event_id", event.id());
        fields.put("kind", event.kind().wire());
        fields.put("version", event.version());
        fields.put("snapshot", event.snapshot().toMap());
        fields.putAll(event.detail().fields());
        LogLine.Tier tier = switch (event.kind()) {
            case REQUEST -> LogLine.Tier.OWNER;
            case RETURNED -> LogLine.Tier.GAME;
            default -> LogLine.Tier.TABLE;
        };
        return new LogLine(t, LogLine.Kind.EVENT_MADE, companion, tier, fields);
    }

    /**
     * A wait call returned the event, with the version and snapshot as delivered, the ones the AI decided on; with
     * {@code refreshed: true} when section 6 gave it a fresh snapshot, and no {@code refreshed} otherwise.
     */
    public static LogLine eventSent(Instant t, String companion, QueuedEvent delivered, boolean refreshed) {
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("event_id", delivered.id());
        fields.put("version", delivered.version());
        fields.put("snapshot", delivered.snapshot().toMap());
        if (delivered.kind() == EventKind.RETURNED) {
            // What the AI was told, from the snapshot it was sent with; event_made's snapshot is from before the body.
            fields.put("beside_owner", delivered.detail().fields(delivered.snapshot()).get("beside_owner"));
        }
        if (refreshed) {
            fields.put("refreshed", true);
        }
        return new LogLine(t, LogLine.Kind.EVENT_SENT, companion, LogLine.Tier.AI, fields);
    }

    public static LogLine eventDropped(Instant t, String companion, QueuedEvent event, Dropped why) {
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("event_id", event.id());
        fields.put("why", why.wire());
        return new LogLine(t, LogLine.Kind.EVENT_DROPPED, companion, LogLine.Tier.GAME, fields);
    }

    /**
     * {@code give_order} answered, whatever the outcome. {@code event_id}, {@code word}, {@code kind} and {@code count}
     * as the AI gave them, text cut at 64 characters, {@code null} where it gave none; {@code model} as given, cut at
     * 64 characters, or {@code unknown} (contract, section 5, "Provider and model").
     *
     * @param version the companion's version after the order; {@code null} when no one companion was selected, as the
     *     answer leaves it out (contract, section 1)
     */
    public static LogLine orderReceived(Instant t, String companion, GiveOrderCall call, Outcome outcome,
                                        List<Effect> effects, Long version) {
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("event_id", sent(call.givenEventId()));
        fields.put("word", sent(call.givenWord()));
        fields.put("kind", sent(call.arguments().get(Order.KIND)));
        fields.put("count", sent(call.arguments().get(Order.COUNT)));
        fields.put("outcome", outcome.wire());
        fields.put("effects", effects.stream().map(Effect::wire).toList());
        fields.put("version", version);
        fields.put("model", call.model().orElse("unknown"));
        return new LogLine(t, LogLine.Kind.ORDER_RECEIVED, companion, LogLine.Tier.AI, fields);
    }

    /**
     * A {@code give_order} the main server thread did not take up within 2 seconds: the event and the word as given.
     */
    public static LogLine giveOrderBusy(Instant t, String companion, GiveOrderCall call) {
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("tool", Tool.GIVE_ORDER);
        fields.put("event_id", sent(call.givenEventId()));
        fields.put("word", sent(call.givenWord()));
        return new LogLine(t, LogLine.Kind.SERVER_BUSY, companion, LogLine.Tier.GAME, fields);
    }

    public static LogLine getStatusBusy(Instant t, String companion) {
        return line(t, LogLine.Kind.SERVER_BUSY, companion, LogLine.Tier.GAME, "tool", Tool.GET_STATUS);
    }

    /** A wait call's timer ran out with the fresh snapshot of the event first in the queue not taken. */
    public static LogLine waitBusy(Instant t, String companion, String eventId) {
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("tool", Tool.WAIT_FOR_EVENT);
        fields.put("event_id", eventId);
        return new LogLine(t, LogLine.Kind.SERVER_BUSY, companion, LogLine.Tier.GAME, fields);
    }

    /**
     * An order the owner gave in the game that raised the version: its word, its arguments, its outcome, the version
     * after.
     *
     * @param times how many orders the line stands for, this one the newest: written only if more than one
     */
    static LogLine orderTyped(Instant t, String companion, TypedOrder order, long version, int times) {
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("word", order.word());
        fields.putAll(order.arguments());
        fields.put("outcome", order.outcome().wire());
        fields.put("version", version);
        if (times > 1) {
            fields.put("times", times);
        }
        return new LogLine(t, LogLine.Kind.ORDER_TYPED, companion, LogLine.Tier.OWNER, fields);
    }

    /** A row of the events table decided, without asking anyone; its tier is the table's, 1 (spike E-06, section 5). */
    public static LogLine tableRow(Instant t, String companion, TableRow row) {
        return tableRow(t, companion, row, 1);
    }

    /** @param times how many refused orders the line stands for, this one the newest: written only if more than one */
    static LogLine tableRow(Instant t, String companion, TableRow row, int times) {
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("row", row.row());
        fields.put("decision", row.decision());
        if (times > 1) {
            fields.put("times", times);
        }
        return new LogLine(t, LogLine.Kind.TABLE_ROW, companion, LogLine.Tier.TABLE, fields);
    }

    /** Game code saw it happen; nobody decided it. */
    public static LogLine lifeEvent(Instant t, String companion, LifeEvent event) {
        return new LogLine(t, event.kind(), companion, LogLine.Tier.GAME, event.fields());
    }

    /**
     * Text the AI or the app sent, cut at 64 characters as {@code model} is (contract, section 5, "As built"); a value
     * that is not text, a number among them, as it was sent.
     */
    private static Object sent(Object value) {
        return value instanceof String text ? TextCut.person(text, TextCut.NAME) : value;
    }

    private static LogLine line(Instant t, LogLine.Kind kind, String companion, LogLine.Tier tier, String name,
                                Object value) {
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put(name, value);
        return new LogLine(t, kind, companion, tier, fields);
    }
}
