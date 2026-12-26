package dev.hallonia.spike.core;

/**
 * The beds of the loaded worlds, and the record of a mark kept in the bed's own chunk: a port of {@link BedMarks}. The
 * chunk's save holds the bed and the record together, so neither is ever on disk without the other. Everything but
 * {@link #isLoaded} is asked only of a chunk that is loaded.
 */
public interface MarkedBeds {
    /** True if the bed's chunk is loaded; false in a world that is not loaded. Loads nothing. */
    boolean isLoaded(BedMark mark);

    /** True if the block is the head of a bed that points as the mark says and is marked as taken. */
    boolean isTaken(BedMark mark);

    /** Marks the bed as taken, or as free. */
    void setTaken(BedMark mark, boolean taken);

    /** Adds the mark to the record in the bed's chunk. */
    void record(BedMark mark);

    /** Takes the mark out of the record in the bed's chunk; nothing if it is not in it. */
    void forget(BedMark mark);
}
