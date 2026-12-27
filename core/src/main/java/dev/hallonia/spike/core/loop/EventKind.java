package dev.hallonia.spike.core.loop;

import java.util.Locale;

/** The kinds of event the game hands the AI (loop contract, section 2). */
public enum EventKind {
    REQUEST, GOAL_FINISHED, TIMER, NO_ROW_MATCHES, RETURNED;

    /** The kind's name on the wire, for example {@code goal_finished}. */
    public String wire() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** A goal-finished or timer event says what the game can say again: these go first when the queue is full. */
    boolean isMadeAgainByTheGame() {
        return this == GOAL_FINISHED || this == TIMER;
    }
}
