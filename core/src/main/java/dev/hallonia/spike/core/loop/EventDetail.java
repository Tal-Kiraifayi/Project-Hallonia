package dev.hallonia.spike.core.loop;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/** The fields an event carries for its kind (loop contract, section 2), with each text cut to its limit when made. */
public sealed interface EventDetail {
    EventKind kind();

    /** The kind's own fields, in the form they go on the wire. */
    Map<String, Object> fields();

    /**
     * The kind's own fields as they go on the wire with the snapshot the event carries, for a kind whose words
     * depend on it. By default the same as {@link #fields()}.
     */
    default Map<String, Object> fields(Snapshot snapshot) {
        return fields();
    }

    /** True for a kind that is always delivered with a snapshot taken then, not the one it was made with. */
    default boolean needsFreshSnapshot() {
        return false;
    }

    /** The owner typed {@code /companion ask <words>}. */
    record Request(PersonText words) implements EventDetail {
        @Override
        public EventKind kind() {
            return EventKind.REQUEST;
        }

        @Override
        public Map<String, Object> fields() {
            return Map.of("words", words.toMap());
        }
    }

    /** Why an errand ended, as a code the AI can read without the English text (contract N12). */
    enum ReasonCode {
        COUNT_REACHED, PACK_FULL, NOTHING_IN_REACH, OWNER_FAR, OTHER;

        String wire() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    /** E-06 row 6: an errand ended and nothing waits. {@code reason} and {@code tally} are the words the owner is told. */
    record GoalFinished(String errand, ReasonCode reasonCode, String reason, String tally) implements EventDetail {
        public GoalFinished {
            errand = TextCut.game(errand, TextCut.NAME);
            reason = TextCut.game(reason, TextCut.GAME_TEXT);
            tally = TextCut.game(tally, TextCut.GAME_TEXT);
        }

        @Override
        public EventKind kind() {
            return EventKind.GOAL_FINISHED;
        }

        @Override
        public Map<String, Object> fields() {
            Map<String, Object> map = new LinkedHashMap<>();
            map.put("errand", errand);
            map.put("reason_code", reasonCode.wire());
            map.put("reason", reason);
            map.put("tally", tally);
            return map;
        }
    }

    /** E-06 row 13: no event delivered for the interval of open point e. */
    record Timer() implements EventDetail {
        @Override
        public EventKind kind() {
            return EventKind.TIMER;
        }

        @Override
        public Map<String, Object> fields() {
            return Map.of();
        }
    }

    /**
     * E-06 row 14: a condition no row of the table matches; {@code what} is a short code from the game. This is the wire
     * type and nothing more: who row 14 asks when no AI is attached is not here, but is kept by the loop with the queued
     * event ({@link Escalation.Asked.TheAi}, {@link QueuedEvent}; loop contract, N7 and section 6).
     */
    record NoRowMatches(String what) implements EventDetail {
        public NoRowMatches {
            what = TextCut.game(what, TextCut.NAME);
        }

        @Override
        public EventKind kind() {
            return EventKind.NO_ROW_MATCHES;
        }

        @Override
        public Map<String, Object> fields() {
            return Map.of("what", what);
        }
    }

    /**
     * Slice 1b (Proposed; contract, section 2): a companion that left because its AI app stayed away has returned. Made
     * once for each return, whoever asked for it, and delivered once the telling is queued, on the first eligible
     * wait call, with the version and snapshot that are current at delivery. N7 can make the telling again, so it is one
     * delivery, not one {@code event_made}. It says why they left and that their job and waiting jobs were dropped; {@code beside_owner} is true
     * only if the snapshot shows a live body, so a dead or held one, or one with no ground yet, is read from the
     * snapshot's {@code state} as what it is.
     */
    record Returned() implements EventDetail {
        /** The distance within which a live body counts as beside its owner: the checks' 16 horizontal blocks. */
        static final double BESIDE_BLOCKS = 16.0;

        @Override
        public EventKind kind() {
            return EventKind.RETURNED;
        }

        @Override
        public Map<String, Object> fields() {
            Map<String, Object> map = new LinkedHashMap<>();
            map.put("left_because", "ai_app_silent");
            map.put("jobs_dropped", true);
            return map;
        }

        @Override
        public Map<String, Object> fields(Snapshot snapshot) {
            Map<String, Object> map = fields();
            map.put("beside_owner", snapshot.companion() != null
                    && snapshot.companion().presence() == dev.hallonia.spike.core.Presence.HERE
                    && snapshot.owner() != null && snapshot.owner().blocksAway() != null
                    && snapshot.owner().blocksAway() <= BESIDE_BLOCKS);
            return map;
        }

        @Override
        public boolean needsFreshSnapshot() {
            return true;
        }
    }
}
