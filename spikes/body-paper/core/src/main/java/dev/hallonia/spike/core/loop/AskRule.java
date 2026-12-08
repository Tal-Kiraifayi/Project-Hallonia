package dev.hallonia.spike.core.loop;

import java.util.Optional;

/**
 * What {@code /companion ask <words>} does (Epic 0 design, open point a): the checks in criterion 14's order, of which
 * the first that applies is all that happens. In none of them is an event raised or the request kept. Only when none
 * applies is the request raised, with no line to the owner: the contract has none for a request taken.
 */
public final class AskRule {
    /** What the owner's request came to. */
    public enum Answer {
        /** No words: the usage line (contract N9). */
        USAGE_LINE,
        /**
         * The typing player's companion is away, their body gone with an unloaded area: the line the other typed words
         * get then, {@code tooFarAway} (the Epic 0 design, decision 37; Proposed for ask).
         */
        TOO_FAR_AWAY,
        /** The typing player's companion has not arrived: the typed command's waiting line (N9). */
        WAITING_LINE,
        /**
         * The typing player's companion is not the one the calls act on (the {@code owner} setting names someone else,
         * or it is empty and more than one player is online): the line of open point a2 (criterion 14, decision 28).
         */
        NOT_DRIVEN,
        /** No AI attached, the loop off included: the line of open point a2 (criterion 10). */
        NO_AI_ATTACHED,
        /** Raised as a {@code request} event. */
        RAISED,
        /**
         * Every check passed, but no event could be made: the companion ended in that instant, or no snapshot of it
         * could be taken. Nothing is kept, and the owner gets the line of open point a2, as with no AI attached: a
         * request is never lost in silence.
         */
        NOT_RAISED
    }

    /** What the checks need to know of the companion's presence; the game answers it from its own. */
    public enum Presence {
        /** No body yet: there has been no ground to put one on. */
        NOT_ARRIVED,
        /** Their body gone with an unloaded area, the tick before their own tick has seen it go included. */
        AWAY,
        /** Here, or dead in the return: the request goes on to the checks after these. */
        THERE
    }

    private AskRule() {
    }

    /** The owner's words, trimmed of spaces at both ends; empty if nothing is left ("no words", N9). */
    public static Optional<String> words(String typed) {
        int start = 0;
        int end = typed.length();
        while (start < end && typed.charAt(start) == ' ') {
            start++;
        }
        while (end > start && typed.charAt(end - 1) == ' ') {
            end--;
        }
        return start == end ? Optional.empty() : Optional.of(typed.substring(start, end));
    }

    /**
     * Criterion 14's order: no words, away (the Epic 0 design, decision 37; Proposed for ask), not arrived, not the one
     * driven, no AI attached.
     */
    public static Answer answer(Optional<String> words, Presence presence, boolean driven, boolean attached) {
        if (words.isEmpty()) {
            return Answer.USAGE_LINE;
        }
        if (presence == Presence.AWAY) {
            return Answer.TOO_FAR_AWAY;
        }
        if (presence == Presence.NOT_ARRIVED) {
            return Answer.WAITING_LINE;
        }
        if (!driven) {
            return Answer.NOT_DRIVEN;
        }
        return attached ? Answer.RAISED : Answer.NO_AI_ATTACHED;
    }
}
