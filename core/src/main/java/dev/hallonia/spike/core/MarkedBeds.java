package dev.hallonia.spike.core;

/**
 * The beds of the loaded worlds, and the record of a mark kept in the bed's own chunk: a port of {@link BedMarks}. The
 * chunk's save is to hold the bed and the record together, so that neither is on disk without the other
 * (Hypothesis: read in the platform's source, no check shows it). Everything but {@link #isLoaded} is asked only of a
 * chunk that is loaded.
 */
public interface MarkedBeds {
    /** True if the bed's chunk is loaded; false in a world that is not loaded. Loads nothing. */
    boolean isLoaded(BedMark mark);

    /** True if the block is the head of a bed that points as the mark says and is marked as taken. */
    boolean isTaken(BedMark mark);

    /**
     * True if a player, or anything else that sleeps as the game has it sleep, lies in the bed at that place. A
     * companion does not count: its body only lies there. Looks among what is loaded and loads nothing.
     */
    boolean isSleptIn(BedMark mark);

    /** Marks the bed as taken, or as free. */
    void setTaken(BedMark mark, boolean taken);

    /** Adds the mark to the record in the bed's chunk. */
    void record(BedMark mark);

    /** Takes the mark out of the record in the bed's chunk; nothing if it is not in it. */
    void forget(BedMark mark);
}
