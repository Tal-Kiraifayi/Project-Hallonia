package dev.hallonia.spike.paper;

/**
 * What asking for a write of an owner's record came to. Told apart, because an item may only move on a write that is
 * held: one that was skipped threw nothing, and yet nothing holds the pack.
 */
enum WriteOutcome {
    /**
     * The owner's container holds the pack as it is now, written just then or before. The container is in memory:
     * whether a file has it is another question, answered by the game's next save of the player.
     */
    HELD,
    /** Nothing was written and nothing threw: no login to write to, or a record that is closed. */
    SKIPPED,
    /** The write threw. */
    FAILED
}
