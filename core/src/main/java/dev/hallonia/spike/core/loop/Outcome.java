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
    /**
     * The companion's body is away with an unloaded area; asked before {@link #REFUSED_NOT_ARRIVED}, which is then only for
     * a companion that has not yet had a body (the Epic 0 design, decision 37; the loop contract, section 3, the row
     * {@code refused_unloaded}; the owner, 2026-12-08).
     */
    REFUSED_UNLOADED,
    REFUSED_NOT_ARRIVED,
    /**
     * The companion stands still because its pack can't be saved ({@link Standstill}). The code and its place in the
     * order are Proposed.
     */
    REFUSED_PACK_NOT_SAVED,
    // ---- each word's own ----
    /** {@code follow} or {@code hold}: the order is set. */
    DONE,
    /** {@code gather}, started at once. */
    STARTED,
    /** {@code gather}, starting when the unit in hand is done; {@code follow} or {@code hold} once a seed is back. */
    STARTS_AFTER_UNIT,
    /** {@code gather}: no room on the backlog for what would be set aside. Nothing moves. */
    REFUSED_BACKLOG_FULL,
    /**
     * {@code gather}: a move of items failed and could not be undone, so the companion moves no more items until
     * {@code /companion fresh} or until its owner leaves. Nothing moves and the owner is told why. Not
     * {@link #REFUSED_BACKLOG_FULL}, which is true of a full backlog only (loop contract, section 3; the owner,
     * 2026-12-27, issue 450). An app that does not know the code treats it as any refusal (section 6, "Versions").
     */
    REFUSED_ITEMS_IN_DOUBT,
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

    /**
     * True if the order was taken on, which raises the companion's version (contract, section 6) and so drops a queued
     * request when the owner typed it (N11). Not when it comes to nothing: {@code no_change}, {@code nothing_waiting}, or
     * any refusal, {@code refused_backlog_full} among them (loop contract, section 6, "Versions"; Proposed, 2026-12-07).
     */
    public boolean raisesTheVersion() {
        return switch (this) {
            case DONE, STARTED, STARTS_AFTER_UNIT, RESUMED, BUSY, WAITING_OUT_OF_RANGE -> true;
            default -> false;
        };
    }
}
