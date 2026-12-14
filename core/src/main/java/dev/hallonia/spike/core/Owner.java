package dev.hallonia.spike.core;

/**
 * What the standing-place rules ask of the player a companion belongs to, and nothing else. Each adapter answers it
 * for its own player; what else a platform asks of an owner stays on that platform's side.
 */
public interface Owner {
    /** Where they are. A sleeping owner is in the head block of their bed. */
    Position position();

    /** Which way they look. */
    Facing facing();
}
