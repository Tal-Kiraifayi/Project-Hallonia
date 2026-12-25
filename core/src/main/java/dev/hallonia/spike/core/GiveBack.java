package dev.hallonia.spike.core;

/**
 * Two moves that must not leave a thing in two places or in none: the second move is done after the first, and if
 * the second throws, the first is undone before the throw goes on.
 */
public final class GiveBack {
    private GiveBack() {
    }

    /** Runs {@code put}. If it throws, runs {@code giveBack}, then throws what {@code put} threw. */
    public static void run(Runnable put, Runnable giveBack) {
        try {
            put.run();
        } catch (RuntimeException first) {
            try {
                giveBack.run();
            } catch (RuntimeException second) {
                first.addSuppressed(second);
            }
            throw first;
        }
    }
}
