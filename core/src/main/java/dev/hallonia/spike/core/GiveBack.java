package dev.hallonia.spike.core;

import java.util.function.BooleanSupplier;

/**
 * The one rule for a thing that moves from one place to another: at every moment one place owns what has not arrived
 * yet. Every write of a move runs in {@link #run} with the undo of all the places it touches ({@link PutBack}); so a
 * throw leaves the thing where it was. A write that no undo can take back comes last and is read back
 * ({@link #write}). Whoever is handed a thing after that says by its answer what it took, never by a throw.
 */
public final class GiveBack {
    private GiveBack() {
    }

    /**
     * What {@link #run} throws when the undo threw as well: where the things are is not known, whatever the two throws
     * were, also if they were one and the same object. What a companion does then is in {@link ItemMoves}. The throw of
     * the move is its cause; the undo's, which names the places, is suppressed in it.
     */
    public static final class UndoFailed extends RuntimeException {
        private final transient Throwable undoThrew;

        UndoFailed(Throwable moveThrew, Throwable undoThrew) {
            super("a move threw and so did its undo, so it is not known where everything is: " + moveThrew + "; "
                    + undoThrew, moveThrew);
            this.undoThrew = undoThrew;
            addSuppressed(undoThrew);
        }

        public Throwable undoThrew() {
            return undoThrew;
        }
    }

    /**
     * Runs {@code move}. If it throws, runs {@code undo}, then throws what {@code move} threw, and everything is as it
     * was; if {@code undo} throws too, {@link UndoFailed} goes out instead. An Error is undone like any other throw:
     * what is written after it, as a companion's record, must not lack what was on its way.
     */
    public static void run(Runnable move, Runnable undo) {
        try {
            move.run();
        } catch (RuntimeException | Error first) {
            try {
                undo.run();
            } catch (RuntimeException | Error second) {
                throw new UndoFailed(first, second);
            }
            throw first;
        }
    }

    /**
     * One write that cannot be taken back. If it throws, the place is asked: if the write took effect all the same, it
     * is done, and its throw is kept in {@code late}, for the caller to let out once the move is over; if it did not, or
     * if the place cannot be asked, the throw goes on.
     */
    public static void write(Runnable write, BooleanSupplier tookEffect, TickParts late) {
        try {
            write.run();
        } catch (RuntimeException threw) {
            boolean done;
            try {
                done = tookEffect.getAsBoolean();
            } catch (RuntimeException unreadable) {
                done = false;
            }
            if (!done) {
                throw threw;
            }
            late.run(() -> {
                throw threw;
            });
        }
    }
}
