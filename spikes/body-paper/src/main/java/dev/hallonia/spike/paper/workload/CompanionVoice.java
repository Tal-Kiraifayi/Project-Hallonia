package dev.hallonia.spike.paper.workload;

/**
 * Who speaks, and their owner's ear: the companion's name, which every line about them carries, and the one way a line
 * reaches their owner. What tells the owner a line that names the companion is given this one thing, not a name beside
 * a way to tell that could belong to another companion.
 */
public interface CompanionVoice {
    /** The name they were given when they were made. */
    String name();

    /** A chat line for their owner. */
    void tellOwner(String line);

    /**
     * This line, which says why an order is not taken with no body there; or, while something on the server refuses the
     * body, the line that says that instead.
     */
    default String unlessRefused(String line) {
        return line;
    }
}
