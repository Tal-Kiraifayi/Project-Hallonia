package dev.hallonia.spike.core;

import java.util.function.Consumer;

/**
 * The one place the moves of a companion's items go through, and the one rule for a move that threw and could not be
 * undone either ({@link GiveBack.UndoFailed}): items are then in doubt, and nothing is moved any more. Nothing is tried
 * again, set aside or guessed: what the places hold is what is there. So at most one move can have gone wrong, by at
 * most its own amount. A move that threw and was undone changes nothing here. The doubt ends with the companion.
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

    /** The doubt of the companion whose place this one's takes. */
    public void takeOver(ItemMoves old) {
        inDoubt |= old.inDoubt;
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
            // Whoever is told may throw: that changes nothing.
            new TickParts().run(() -> whenInDoubt.accept(line.toString()));
            throw unknown;
        }
    }
}
