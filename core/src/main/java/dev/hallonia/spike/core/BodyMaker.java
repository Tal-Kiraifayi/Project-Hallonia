package dev.hallonia.spike.core;

/** Makes a companion's body: the entity, with its tag, name plate, skin and attributes. */
public interface BodyMaker<B> {
    /** A new body at this standing place, facing as it says. */
    B make(Standing at);
}
