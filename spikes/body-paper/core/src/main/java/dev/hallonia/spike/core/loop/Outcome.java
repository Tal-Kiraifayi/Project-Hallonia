package dev.hallonia.spike.core.loop;

import java.util.Locale;

/**
 * The one code an order's answer names (loop contract, section 3): first the checks every order meets, in their order,
 * each a refusal that applies nothing; then each word's own outcomes, which are the typed command's.
 */
public enum Outcome {
    // ---- the checks every order meets, in this order ----
    REFUSED_NO_COMPANION,
    REFUSED_MORE_THAN_ONE_COMPANION,
    REFUSED_UNKNOWN_EVENT,
    REFUSED_SECOND_ORDER,
    REFUSED_STALE,
    REFUSED_UNKNOWN_WORD,
    REFUSED_BAD_ARGUMENT,
    REFUSED_NOT_ARRIVED,
    // ---- each word's own ----
    /** {@code follow} or {@code hold}: the order is set. */
    DONE,
    /** {@code gather}, started at once. */
    STARTED,
    /** {@code gather}, starting when the unit in hand is done. */
    STARTS_AFTER_UNIT,
    /** {@code gather}: no room on the backlog for what would be set aside. Nothing moves. */
    REFUSED_BACKLOG_FULL,
    /** {@code resume}: the oldest waiting job near the owner is taken up. */
    RESUMED,
    NOTHING_WAITING,
    /** {@code resume} with an errand in hand: waiting jobs come after it. */
    BUSY,
    /** {@code resume}: every waiting job is more than 16 blocks from the owner. */
    WAITING_OUT_OF_RANGE,
    NO_CHANGE;

    public String wire() {
        return name().toLowerCase(Locale.ROOT);
    }

    /**
     * A refusal applies nothing and raises no version (contract, sections 1 and 6). Every refusal's code starts
     * {@code refused_}.
     */
    public boolean isRefusal() {
        return name().startsWith("REFUSED_");
    }
}
