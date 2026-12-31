package dev.hallonia.spike.core;

import java.util.Optional;

/** Makes a companion's body: the entity, with its tag, name plate, skin and attributes. */
public interface BodyMaker<B> {
    /**
     * A new body at this standing place, facing as it says. Empty: the world refused it, as when a plugin or a mod
     * cancels its spawn; no body stands then, and there is nothing to take out. Anything else that goes wrong is
     * thrown.
     */
    Optional<B> make(Standing at);
}
