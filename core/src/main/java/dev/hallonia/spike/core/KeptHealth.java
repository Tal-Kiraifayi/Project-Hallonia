package dev.hallonia.spike.core;

/**
 * The health a companion keeps while its body is gone with its area, with no game class. The owner, 2026-12-08: a hurt
 * companion stays hurt when its area unloads and loads again. The health its body had on the tick the companion found
 * it gone is kept; its next body starts at that health, never more than that body's maximum, and then it is forgotten.
 * With nothing kept, a body starts at its maximum: the first body, a fresh companion's, and the return after death,
 * which is at full health as a respawned player is (the owner, 2026-12-08).
 */
public final class KeptHealth {
    /** The health kept; 0 while nothing is kept. */
    private double kept;

    /**
     * Keeps the health of a body that has gone with its area. A later one replaces it. A health of 0 or less counts as
     * nothing kept: the next body is never made dead.
     */
    public void keep(double health) {
        kept = health;
    }

    /** The health kept for the next body, read without using it up; empty while nothing is kept. */
    public java.util.OptionalDouble peek() {
        return kept <= 0.0 ? java.util.OptionalDouble.empty() : java.util.OptionalDouble.of(kept);
    }

    /** The health kept, 0 if none; read to put it back when the body made with it is rolled back. */
    public double kept() {
        return kept;
    }

    /** What was kept is forgotten, as a body that stands has used it, whatever its own health step did. */
    public void forget() {
        kept = 0.0;
    }

    /** The health the next body starts at, given that body's maximum; what was kept is forgotten. */
    public double startingHealth(double maximum) {
        double starting = kept <= 0.0 ? maximum : Math.min(kept, maximum);
        kept = 0.0;
        return starting;
    }
}
