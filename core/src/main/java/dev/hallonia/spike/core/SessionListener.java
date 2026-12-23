package dev.hallonia.spike.core;

import java.util.UUID;

/**
 * Told when an owner has a companion and when that companion ends: each made is followed by one ended, and no ended
 * comes without a made. One made fresh whose arrival throws is not told of, though it stays in the session
 * ({@link CompanionSession#fresh}). A throw from it is logged by the session, and the companion carries on.
 */
public interface SessionListener<O extends Owner, M extends SessionMember> {
    /** How a companion came. */
    enum Made { JOINED, FRESH }

    /** How a companion ended; a companion taken out by a trouble on joining or leaving counts as left. */
    enum Ended { LEFT, FRESH, SERVER_STOP }

    /** They have arrived, or wait for ground; their owner has not been told the welcome line yet. */
    void made(UUID id, M member, OwnerSeat<O> owner, Made how);

    /**
     * They end now; their body is still in the world. On a leave and at the stop they have left the session already;
     * one about to be replaced is still in it.
     */
    void ended(UUID id, Ended how);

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
