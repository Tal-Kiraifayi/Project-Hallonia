package dev.hallonia.spike.core.loop;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/** The fields an event carries for its kind (loop contract, section 2), with each text cut to its limit when made. */
public sealed interface EventDetail {
    EventKind kind();

    /** The kind's own fields, in the form they go on the wire. */
    Map<String, Object> fields();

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
     * E-06 row 14: a condition no row of the table matches; {@code what} is a short code from the game.
     * {@code withNoAi} is who row 14 asks when no AI is attached ({@link Escalation#whoIsAsked} with no AI driving the
     * companion), decided when the event is made and never sent: should the AI go before the event is delivered, that
     * is where it goes (loop contract, N7 and section 6).
     *
     * <p>This type and {@link Escalation} name each other on purpose, for now: the escalation makes this event, and the
     * event carries the escalation's no-AI answer, because the event is the one thing the loop keeps from when it is
     * made to when the AI goes. Where that answer is kept is owed to the loop's own record of a queued event (known
     * issue TD-15), not to the wire type.
     */
    record NoRowMatches(String what, Escalation.Asked withNoAi) implements EventDetail {
        public NoRowMatches {
            what = TextCut.game(what, TextCut.NAME);
            Objects.requireNonNull(withNoAi, "withNoAi");
            if (withNoAi instanceof Escalation.Asked.TheAi) {
                throw new IllegalArgumentException("with no AI, row 14 cannot ask the AI");
            }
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
}
