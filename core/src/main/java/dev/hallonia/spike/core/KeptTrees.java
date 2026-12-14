package dev.hallonia.spike.core;

/**
 * Which trees a companion leaves standing because of their size. Hallonia's own rule, from the owner's way of
 * playing (2026-12-05): the giant trees the world generated are kept, and wood comes from the small ones.
 * In the owner's words: "Wood logs for trunk height 6 ok to take 7 you leave." The game has no such rule.
 *
 * <p>The trunk's height is counted by the caller, in logs: the tallest unbroken column of logs standing on the
 * tree's foot, and for a trunk four logs wide the tallest of its columns. Branches and the crown do not count.
 */
public final class KeptTrees {
    /** A trunk this many logs tall, or taller, is kept. */
    public static final int SHORTEST_KEPT_TRUNK = 7;

    private KeptTrees() {
    }

    public static boolean isKept(int trunkHeight) {
        return trunkHeight >= SHORTEST_KEPT_TRUNK;
    }
}
