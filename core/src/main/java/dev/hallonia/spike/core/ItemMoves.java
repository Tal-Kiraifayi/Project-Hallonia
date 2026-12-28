package dev.hallonia.spike.core;

import java.util.function.Consumer;

/**
 * The one place the moves of a companion's items go through, and the one rule for a move that threw and could not be
 * undone either ({@link GiveBack.UndoFailed}): items are then in doubt, and nothing is moved any more. Nothing is tried
 * again, set aside or guessed: what the places hold is what is there. So at most one move can have gone wrong, by at
 * most its own amount. A move that threw and was undone changes nothing here. The doubt is the pack's, and goes where
 * the pack itself goes.
 */
public final class ItemMoves {
    private static final String IN_DOUBT = "items are in doubt, nothing is moved any more: ";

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

    /**
     * One move that undoes itself. In doubt it throws and is not begun: ask {@link #inDoubt} before. If its undo threw,
     * that is what goes out, whatever the telling of it throws, an Error too, which is added to it as suppressed: any
     * other throw means to the caller that the move was undone, and it would give the item out again.
     */
    public void run(String what, Runnable move) {
        if (inDoubt) {
            throw new IllegalStateException("items are in doubt, so this is not moved: " + what);
        }
        try {
            move.run();
        } catch (GiveBack.UndoFailed unknown) {
            inDoubt = true;
            StringBuilder line = new StringBuilder(IN_DOUBT + what);
            besideTheVerdict(unknown, () -> sayWhatThrew(line, unknown));
            besideTheVerdict(unknown, () -> tell(line.toString()));
            throw unknown;
        }
    }

    private static void besideTheVerdict(GiveBack.UndoFailed verdict, Runnable step) {
        try {
            step.run();
        } catch (RuntimeException | Error threw) {
            if (threw != verdict) {
                verdict.addSuppressed(threw);
            }
        }
    }

    private static void sayWhatThrew(StringBuilder line, GiveBack.UndoFailed unknown) {
        line.append(" threw ").append(unknown.getCause()).append("; ").append(unknown.undoThrew().getMessage());
        for (Throwable nextPlace : unknown.undoThrew().getSuppressed()) {
            line.append("; ").append(nextPlace.getMessage());
        }
    }

    /**
     * A move whose places cannot be read back to what they hold ({@link SlotExchange.Outcome#UNKNOWN}): the same doubt,
     * with no throw to carry it. Nothing happens if items are in doubt already. Nothing goes out of here, whatever the
     * telling throws: the doubt stands, and there is no throw to add it to.
     */
    public void unknown(String what) {
        if (inDoubt) {
            return;
        }
        inDoubt = true;
        new EachTried().run(() -> tell(IN_DOUBT + what + " ended with places that do not read back as they were"
                + " written, so where each item is is not known"));
    }

    private void tell(String line) {
        // Told once, so not kept: the pack may outlive them.
        Consumer<String> told = whenInDoubt;
        whenInDoubt = never -> { };
        told.accept(line);
    }
}
