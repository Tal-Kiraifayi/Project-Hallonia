package dev.hallonia.spike.core;

import java.util.function.Consumer;

/**
 * The one place the moves of a companion's items go through, and the one rule for a move that threw and could not be
 * undone either ({@link GiveBack.UndoFailed}): items are then in doubt, and nothing is moved any more. Nothing is tried
 * again, set aside or guessed: what the places hold is what is there. So at most one move can have gone wrong, by at
 * most its own amount. A move that threw and was undone changes nothing here. The doubt is the pack's, and goes where
 * the pack itself goes. The one move begun in doubt is a piece's last ({@link #runLast}).
 */
public final class ItemMoves {
    private Consumer<String> whenInDoubt = line -> { };
    private boolean inDoubt;

    /** Who is told, once: what was to move, and what each place that could not be put back held and holds. */
    public void whenInDoubt(Consumer<String> told) {
        whenInDoubt = told;
    }

    public boolean inDoubt() {
        return inDoubt;
    }

    /** One move with its undo ({@link GiveBack#run}). {@code what} is what is to move, in the log's words. */
    public void run(String what, Runnable move, Runnable undo) {
        run(what, () -> GiveBack.run(move, undo));
    }

    /** One move that undoes itself. In doubt it throws and is not begun: ask {@link #inDoubt} before. */
    public void run(String what, Runnable move) {
        if (inDoubt) {
            throw new IllegalStateException("items are in doubt, so this is not moved: " + what);
        }
        try {
            move.run();
        } catch (GiveBack.UndoFailed unknown) {
            inDoubt = true;
            StringBuilder line = new StringBuilder("items are in doubt, nothing is moved any more: " + what + " threw "
                    + unknown.getCause() + "; " + unknown.undoThrew().getMessage());
            for (Throwable nextPlace : unknown.undoThrew().getSuppressed()) {
                line.append("; ").append(nextPlace.getMessage());
            }
            tell(line.toString());
            throw unknown;
        }
    }

    /**
     * The last move of a piece that is lost if it is not made now: as {@link #run(String, Runnable)}, but in doubt it
     * is begun too. The caller has taken the piece out of the pack before, so this gives it one place or none, and
     * never a second. In doubt it can go wrong as well, by at most this piece. Whatever it throws goes on to the
     * caller, who says what became of the piece; {@link #whenInDoubt} is not told again.
     */
    public void runLast(String what, Runnable move) {
        if (inDoubt) {
            move.run();
        } else {
            run(what, move);
        }
    }

    /**
     * A move whose places cannot be read back to what they hold ({@link SlotExchange.Outcome#UNKNOWN}): the same doubt,
     * with no throw to carry it. Nothing happens if items are in doubt already.
     */
    public void unknown(String what) {
        if (inDoubt) {
            return;
        }
        inDoubt = true;
        tell("items are in doubt, nothing is moved any more: " + what + " ended with places that do not read back as"
                + " they were written, so where each item is is not known");
    }

    private void tell(String line) {
        // Whoever is told may throw: that changes nothing. Told once, so not kept: the pack may outlive them.
        Consumer<String> told = whenInDoubt;
        whenInDoubt = never -> { };
        new TickParts().run(() -> told.accept(line));
    }
}
