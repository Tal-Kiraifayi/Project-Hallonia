package dev.hallonia.spike.core;

/** A companion's body as the presence rule sees it: whether it is in the world and alive, and its health. */
public interface BodyLife {
    /**
     * True while the game holds the body in the world: it has not been taken out, killed and removed, or gone with its
     * chunk. A body in a chunk that is full but not ticking still counts, on both platforms (Read in the game's
     * and both platforms' source, not tested).
     */
    boolean isInTheWorld();

    boolean isDead();

    double health();

    /** The most health this body can have. */
    double greatestHealth();

    /** Sets its health, as no damage or healing would: nothing that watches the body is told. */
    void setHealth(double health);

    /** Takes the body out of the world, wherever it is; one the game has already taken out stays as it was. */
    void takeOutOfTheWorld();
}
