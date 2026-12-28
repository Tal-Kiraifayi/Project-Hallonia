package dev.hallonia.spike.core;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.function.BiConsumer;
import java.util.function.BiPredicate;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * The last write of a login, at its quit or its stop, and what goes to the owner then because it is in no record (the
 * stored-record page of bug #434, section 3). After a write that is held the keeper's own count says which pieces
 * those are. After one that threw the container may hold the record of before or the new one, and a piece that has no
 * row in a record may be in neither, so the container itself is asked, read back once, beside the closed keeper. It is
 * the one list or the other, never both ({@link #after}).
 *
 * <p>The rules after a write that threw. Only a piece the new record leaves out is asked about; all others have a row,
 * in one form or another. It goes if the container surely does not hold it:
 * <ul>
 *   <li>a row that is the piece itself holds it, and each row counts once: of two equal pieces with one row, one
 *       goes;</li>
 *   <li>one the keeper counts ({@link RecordKeeper#leftOut}) is in no record the container may hold;</li>
 *   <li>any other goes only if every row of the container is a piece of this pack: a row that is none may be its
 *       earlier form, which the next login brings back.</li>
 * </ul>
 * What is not proven is kept back and never handed out: a piece is rather gone than there twice.
 *
 * <p>With items in doubt ({@link ItemMoves}) nothing is handed out either, and what is still in the pack when its
 * companion ends is lost: a known limit, LIM-20 in docs/known-issues.md.
 */
public final class LeftOutAtTheQuit {
    private static final String LOST_IN_DOUBT = "not handed back, and lost if it is still here when this companion"
            + " ends: items are in doubt, so nothing is moved, and no record can hold it. This is not supported (known"
            + " limit LIM-20)";

    /**
     * What is to be done with the pieces.
     *
     * @param goes each is to be taken out of the pack, then given to the owner, once
     * @param keptBack not proven to be in no record: they stay where they are, and the log names them
     * @param why why those are kept back; empty if there are none
     */
    public record Answer<I>(List<I> goes, List<I> keptBack, String why) {
        private static <I> Answer<I> allKeptBack(List<I> pieces, String why) {
            return new Answer<>(List.of(), pieces, why);
        }
    }

    private LeftOutAtTheQuit() {
    }

    /**
     * The quit's or the stop's write, and then the hand-over, also if that write threw an Error. Only the call that
     * closed the keeper hands anything over: not a later one, not one for a login that never opened, and not one the
     * keeper refused.
     *
     * @param handsOver run at most once, with the keeper closed
     */
    public static <I> RecordKeeper.Result quit(RecordKeeper<I> keeper, RecordKeeper.Pack<I> last,
                                               Runnable handsOver) {
        boolean wasAtWork = keeper.state() == RecordKeeper.State.OPEN || keeper.state() == RecordKeeper.State.FROZEN;
        try {
            return keeper.quit(last);
        } finally {
            if (wasAtWork && keeper.state() == RecordKeeper.State.CLOSED) {
                handsOver.run();
            }
        }
    }

    /**
     * What is to be handed over after that quit. If it left an image, the container surely holds that record, also when
     * there was nothing to write: all the keeper counted goes, what lies beside the pack and what is too big for the
     * record too. If not, the container is asked, by the rules of this class.
     *
     * @param keeper this login's, after its quit
     * @param last the settled pack that quit was given
     * @param container reads this login's container; called once at most, and only after a last write that threw
     * @param decode as {@link Restored#of} asks it
     * @param same as the keeper was given it
     */
    public static <I> Answer<I> after(RecordKeeper<I> keeper, RecordKeeper.Pack<I> last, Supplier<Reading> container,
                                      Function<byte[], Optional<I>> decode, BiPredicate<I, I> same) {
        return keeper.imageOfTheQuit().isPresent() ? new Answer<>(List.copyOf(keeper.leftOut()), List.of(), "")
                : of(keeper, last, container, decode, same);
    }

    /**
     * The settled pack for the quit's last write. A limit: if it cannot be drawn up, there is nothing to compare with
     * the container, so nothing is written, read back or handed over. That is said, and what was thrown goes on.
     */
    public static <I> RecordKeeper.Pack<I> drawnUp(Supplier<RecordKeeper.Pack<I>> pack, Consumer<String> say) {
        try {
            return pack.get();
        } catch (RuntimeException | Error threw) {
            say.accept("the pack could not be drawn up for the quit's last write, so nothing was written, read back or"
                    + " handed over: " + threw);
            throw threw;
        }
    }

    /**
     * Hands out all that goes, and only then says what stays, so that no log keeps a proven piece back. A piece that
     * throws, an Error too, keeps none of the others back, and no line another; the first throw goes on after all that.
     *
     * @param inDoubt whether items are in doubt, asked before each piece, since the one before may have left them so:
     *     then the piece stays where it is, and the log says when it is lost
     * @param gives gives a piece to its owner; answers what of it was not surely taken
     * @param say told what is the matter with some pieces, and those pieces; not called if there are none
     */
    public static <I> void handOver(Answer<I> answer, BooleanSupplier inDoubt, Function<I, List<I>> gives,
                                    BiConsumer<String, List<I>> say) {
        List<I> notTaken = new ArrayList<>();
        List<I> lost = new ArrayList<>();
        EachTried steps = new EachTried();
        for (I piece : answer.goes()) {
            steps.run(() -> {
                if (inDoubt.getAsBoolean()) {
                    lost.add(piece);
                } else {
                    handOut(piece, gives, notTaken);
                }
            });
        }
        steps.run(() -> sayIfAny("not proven to be in no record, so not handed over (" + answer.why() + ")",
                answer.keptBack(), say));
        steps.run(() -> sayIfAny("in no record, and not surely taken by the owner or the ground", notTaken, say));
        steps.run(() -> sayIfAny(LOST_IN_DOUBT, lost, say));
        steps.passOn();
    }

    private static <I> void handOut(I piece, Function<I, List<I>> gives, List<I> notTaken) {
        try {
            notTaken.addAll(gives.apply(piece));
        } catch (RuntimeException threw) {
            notTaken.add(piece);
        } catch (Error threw) {
            notTaken.add(piece);
            throw threw;
        }
    }

    private static <I> void sayIfAny(String what, List<I> pieces, BiConsumer<String, List<I>> say) {
        if (!pieces.isEmpty()) {
            say.accept(what, List.copyOf(pieces));
        }
    }

    /**
     * After a last write that threw: the parameters are those of {@link #after}. The container is not read if nothing
     * was left out.
     */
    private static <I> Answer<I> of(RecordKeeper<I> keeper, RecordKeeper.Pack<I> last, Supplier<Reading> container,
                                    Function<byte[], Optional<I>> decode, BiPredicate<I, I> same) {
        List<I> leftOut = last.leftOutOfTheRecord();
        if (leftOut.isEmpty()) {
            return new Answer<>(List.of(), List.of(), "");
        }
        List<I> strangers = new ArrayList<>();
        try {
            Reading back = container.get();
            if (back.kind() == Reading.Kind.UNREADABLE) {
                return Answer.allKeptBack(leftOut, "the container cannot be read back: " + back.reason());
            }
            if (back.kind() != Reading.Kind.MISSING) {
                if (!keeper.stillUnread().containsAll(back.record().unread())) {
                    return Answer.allKeptBack(leftOut, "the container holds bytes nobody here can read");
                }
                for (byte[] row : rowsOfNoPieceIn(last.asRecord(), back.record())) {
                    Optional<I> piece = decode.apply(row.clone());
                    if (piece.isEmpty()) {
                        return Answer.allKeptBack(leftOut, "the container holds a row nobody here can read");
                    }
                    strangers.add(piece.get());
                }
            }
        } catch (RuntimeException threw) {
            return Answer.allKeptBack(leftOut, "reading the container back threw: " + threw);
        }
        return judged(leftOut, strangers, keeper.leftOut(), same);
    }

    /** The rows of the container that no piece with bytes of this pack accounts for, each row counted once. */
    private static List<byte[]> rowsOfNoPieceIn(CompanionRecord pack, CompanionRecord container) {
        List<byte[]> rows = rowsOf(container);
        for (byte[] mine : rowsOf(pack)) {
            for (int index = 0; index < rows.size(); index++) {
                if (Arrays.equals(rows.get(index), mine)) {
                    rows.remove(index);
                    break;
                }
            }
        }
        return rows;
    }

    private static List<byte[]> rowsOf(CompanionRecord record) {
        List<byte[]> rows = new ArrayList<>(record.slots().values());
        rows.addAll(record.beside());
        return rows;
    }

    private static <I> Answer<I> judged(List<I> leftOut, List<I> strangers, List<I> counted,
                                        BiPredicate<I, I> same) {
        OmissionCount<I> stored = new OmissionCount<>(same);
        stored.replaceWith(strangers);
        List<I> notStored = new ArrayList<>();
        for (I piece : leftOut) {
            if (!stored.useUp(piece)) {
                notStored.add(piece);
            }
        }
        boolean everyRowIsOfThisPack = stored.pieces().isEmpty();
        OmissionCount<I> inNoRecord = new OmissionCount<>(same);
        inNoRecord.replaceWith(counted);
        List<I> goes = new ArrayList<>();
        List<I> keptBack = new ArrayList<>();
        for (I piece : notStored) {
            (inNoRecord.useUp(piece) || everyRowIsOfThisPack ? goes : keptBack).add(piece);
        }
        return new Answer<>(List.copyOf(goes), List.copyOf(keptBack),
                keptBack.isEmpty() ? "" : "the container may hold them in an earlier form");
    }
}
