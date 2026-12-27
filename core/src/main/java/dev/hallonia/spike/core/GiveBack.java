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
                // The same object cannot be suppressed by itself: it would throw here and hide the first throw.
                if (second != first) {
                    first.addSuppressed(second);
                }
            }
            throw first;
        }
    }

    /**
     * What {@link #runChecked} throws when the undo threw as well: nothing is known of the state, whatever the two
     * throws were, also if they were one and the same object. The throw of the put is its cause.
     */
    public static final class UndoFailed extends RuntimeException {
        private final transient RuntimeException undoThrew;

        UndoFailed(RuntimeException putThrew, RuntimeException undoThrew) {
            super("a move threw and so did its undo: " + putThrew + "; " + undoThrew, putThrew);
            this.undoThrew = undoThrew;
        }

        public RuntimeException undoThrew() {
            return undoThrew;
        }
    }

    /**
     * As {@link #run}, but a failed undo is its own result, not something to read from the suppressed list: if
     * {@code giveBack} throws as well, {@link UndoFailed} is thrown, and its caller knows that nothing is known. If the
     * undo works, what {@code put} threw goes on.
     */
    public static void runChecked(Runnable put, Runnable giveBack) {
        try {
            put.run();
        } catch (RuntimeException first) {
            try {
                giveBack.run();
            } catch (RuntimeException second) {
                throw new UndoFailed(first, second);
            }
            throw first;
        }
    }
}
