package dev.hallonia.spike.core;

/** A body of a session's companion as its hunger and its meals see it; the platform's adapter answers. */
public interface EatingBody<I> extends HungryBody, Eater<I> {
    /** What a player would pay in exhaustion for the last hit it took, by the kind of damage; 0 if none is known. */
    float costOfTheLastHit();
}
