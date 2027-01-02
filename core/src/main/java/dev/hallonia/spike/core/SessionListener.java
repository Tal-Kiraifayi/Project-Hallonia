package dev.hallonia.spike.core;

import java.util.UUID;

/**
 * Told when an owner has a companion and when that companion ends: each made is followed by one ended, and no ended
 * comes without a made. One made fresh whose arrival throws is not told of, though it stays in the session
 * ({@link CompanionSession#fresh}). A throw from it is logged by the session, and the companion carries on.
 */
public interface SessionListener<O extends Owner, M extends SessionMember> {
    /** How a companion came. */
    enum Made { JOINED, FRESH, REPLACED }

    /**
     * How a companion ended; a companion taken out by a trouble on joining or leaving counts as left. A replaced one is
     * ended with {@code REPLACED} and its replacement made with {@code REPLACED}, in that order.
     */
    enum Ended { LEFT, FRESH, REPLACED, SERVER_STOP }

    /** They have arrived, or wait for ground; their owner has not been told the welcome line yet. */
    void made(UUID id, M member, OwnerSeat<O> owner, Made how);

    /**
     * They end now; their body is still in the world. On a leave and at the stop they have left the session already;
     * one about to be replaced is still in it.
     */
    void ended(UUID id, Ended how);

    /**
     * Their owner left because a second login of the same account took their place: they stay, body and all, and wait
     * for the owner's new login ({@link CompanionSession#leftForSecondLogin}). Told only for a companion this listener
     * was told of, and not ended: not {@link #ended}, not {@link #made}. By default nothing is done.
     */
    default void waits(UUID id) {
    }

    /** Their owner's new login joined in time: they wait no more. Told only after {@link #waits}. Default: nothing. */
    default void isBack(UUID id) {
    }

    /**
     * They left by themselves and are put away ({@link CompanionSession#putAway}): no body, not ticked, not ended. Told
     * only for a companion this listener was told of. By default nothing is done.
     *
     * @param number the number of this putting away ({@link CompanionSession#putAwayNumber}): a return names it
     */
    default void isPutAway(UUID id, long number) {
    }

    /** They come back after {@link #isPutAway} ({@link CompanionSession#comeBack}). Default: nothing. */
    default void cameBack(UUID id) {
    }

    /**
     * An owner has joined and has no companion, for this reason: its join threw, or waits for the body of an earlier one
     * to be out of the world. It may come after all ({@link #made}). Default: nothing.
     */
    default void didNotCome(UUID id, O owner, KnownError why) {
    }

    /** An owner of whom {@link #didNotCome} was told left, and no companion had come. Default: nothing. */
    default void leftWithNobody(UUID id) {
    }

    /** For a platform with nobody to tell. */
    static <O extends Owner, M extends SessionMember> SessionListener<O, M> none() {
        return new SessionListener<>() {
            @Override
            public void made(UUID id, M member, OwnerSeat<O> owner, Made how) {
            }

            @Override
            public void ended(UUID id, Ended how) {
            }
        };
    }
}
