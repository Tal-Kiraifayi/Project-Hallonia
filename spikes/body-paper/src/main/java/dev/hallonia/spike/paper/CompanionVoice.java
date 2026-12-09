package dev.hallonia.spike.paper;

/**
 * Who speaks, and their owner's ear: the companion's name, which every line about them carries, and the one way a line
 * reaches their owner. What tells the owner a line that names the companion is given this one thing, not a name beside a
 * way to tell that could belong to another companion.
 */
interface CompanionVoice {
    /** The name they were given when they were made. */
    String name();

    /** A chat line for their owner. */
    void tellOwner(String line);
}
