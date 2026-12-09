package dev.hallonia.spike.core;

/**
 * What a companion's presence is. The game answers it in one place, and every reader takes that answer rather than
 * working it out from the body (the Epic 0 design, decision 37; the loop contract, section 3, the row
 * {@code refused_unloaded}). The ask rule reads it, and the snapshot gives each value a word of the loop contract's
 * section 2.
 */
public enum Presence {
    /** No body yet: there has been no ground beside their owner to put one on. The snapshot's {@code arriving}. */
    NOT_ARRIVED,
    /** A live body in the world. The snapshot's {@code alive}. */
    HERE,
    /** Dead, in the return. The snapshot's {@code dead}. */
    DEAD,
    /**
     * The body gone with an unloaded area, the tick before the companion's own tick has seen it go included. The
     * snapshot's {@code unloaded}.
     */
    AWAY
}
