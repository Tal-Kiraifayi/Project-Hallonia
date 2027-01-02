package dev.hallonia.spike.core.loop;

import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * One line of the decision log (loop contract, section 5), as plain data: its time, its kind, the companion it is about
 * (the owner's player ID), its tier, and the kind's own fields in the contract's order. The core makes every line
 * ({@link DecisionLines}); the game turns it into one JSON line with the code that writes the tools' answers, so a
 * snapshot in the log has the form the AI was given.
 *
 * @param companion the key of the companion the line is about; {@code null} for a line about no one companion (a
 *     {@code client_connected} or {@code attached} line with no candidate, a {@code gone} that drove none)
 * @param fields the kind's own fields, in the contract's order; a value may be {@code null}
 */
public record LogLine(Instant t, Kind kind, String companion, Tier tier, Map<String, Object> fields) {
    /** {@code t}: UTC, ISO 8601 with milliseconds, always three digits (contract, sections 2 and 5). */
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'")
            .withZone(ZoneOffset.UTC);

    /** The line kinds of the contract's section 5, in its table's order. */
    public enum Kind {
        COMPANION_MADE, COMPANION_ENDED, CLIENT_CONNECTED, ATTACHED, GONE, WAIT_REPLACED, EVENT_MADE, EVENT_SENT,
        EVENT_DROPPED, ORDER_RECEIVED, SERVER_BUSY, ORDER_TYPED, TABLE_ROW, JOB_ENDED, COMPANION_DIED,
        COMPANION_RETURNED, ERROR;

        /** The kind's name in the log, for example {@code event_made}. */
        public String wire() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    /**
     * A line's tier (contract, section 5, "Tiers"): 0, game code; 1, a row of the table; {@code ai}, the AI, whose tier
     * 2 and tier 3 the server cannot tell apart; {@code owner}, the owner's own order or request.
     */
    public enum Tier {
        GAME(0), TABLE(1), AI("ai"), OWNER("owner");

        private final Object wire;

        Tier(Object wire) {
            this.wire = wire;
        }

        /** The tier as the log writes it: the number 0 or 1, or the text {@code ai} or {@code owner}. */
        public Object wire() {
            return wire;
        }
    }

    public LogLine {
        Objects.requireNonNull(t, "t");
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(tier, "tier");
        fields = Collections.unmodifiableMap(new LinkedHashMap<>(fields));
    }

    /**
     * {@code t}, {@code line}, {@code companion} and {@code tier}, then the kind's fields, each in the contract's
     * order.
     */
    public Map<String, Object> toMap() {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("t", TIME.format(t));
        map.put("line", kind.wire());
        map.put("companion", companion);
        map.put("tier", tier.wire());
        map.putAll(fields);
        return map;
    }
}
