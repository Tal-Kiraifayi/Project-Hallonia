package dev.hallonia.spike.core.loop;

import dev.hallonia.spike.core.WorkLines;

/**
 * Why a companion stands still: it does no work, fights nobody, eats nothing and gives nothing away, nothing goes into
 * its pack or out of it, and it takes no order. Its jobs are kept and go on afterwards. It is one question with one
 * answer, whatever the reason; a reason has what the owner is told and what an AI's order is answered with.
 *
 * <p>The reasons so far are those of a stored record that is frozen (the stored-record page of bug #434, section 3; the
 * owner, 2026-12-26: it stands still and says so until saving works).
 *
 * @param line what the owner is told, once as it begins and again when they ask for something it refuses
 * @param refusal the outcome of an order it refuses
 */
public record Standstill(String line, Outcome refusal) {
    /** A write of the record threw, and the player's file is not yet known to have a mended one. */
    public static Standstill packNotSaved() {
        return new Standstill(WorkLines.packNotSaved(), Outcome.REFUSED_PACK_NOT_SAVED);
    }

    /** The same on a server that saves no players: no try can lift it, only a new login. */
    public static Standstill playersNotSaved() {
        return new Standstill(WorkLines.playersNotSaved(), Outcome.REFUSED_PACK_NOT_SAVED);
    }
}
