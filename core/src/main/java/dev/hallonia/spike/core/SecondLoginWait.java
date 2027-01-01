package dev.hallonia.spike.core;

import java.util.Collection;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Whether a leaving player's leave is a second login's doing (#270), decided from plain values: the logins the server
 * has in hand, each with the name of its state and the id of its profile, if it has one yet. A login is that player's
 * second login when its profile has their id and its state is one of the states the platform accepts: the one that
 * waits for the old connection to be gone and the one before it, because when the old connection is already closed the
 * logout can come before the new login's state is set. No game class here: the platform reads the logins and names the
 * accepted states from its own constants, so a renamed state stops its build.
 */
public final class SecondLoginWait {
    private SecondLoginWait() {
    }

    /**
     * One login in hand: the name of its state, and its profile's id, empty before there is one.
     *
     * @param state the name of the login's state
     * @param profileId the id of the login's profile, if it has one yet
     */
    public record Login(String state, Optional<UUID> profileId) {
    }

    /** True if one of the logins has the leaving player's id and a state among the accepted ones. */
    public static boolean isSecondLogin(UUID leaving, Collection<Login> logins, Set<String> acceptedStates) {
        return logins.stream().anyMatch(login -> acceptedStates.contains(login.state())
                && login.profileId().filter(leaving::equals).isPresent());
    }
}
