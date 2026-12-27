package dev.hallonia.spike.core;

import java.util.ArrayList;
import java.util.List;
import java.util.OptionalInt;
import java.util.function.BiPredicate;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * The keeper of a companion's record for one login of its owner: the only writer of that login's container, from the
 * reading at the join to the last write at the quit (the stored-record page of bug #434, sections 10.2, 10.3 and
 * 10.6). Hypothesis: nobody calls it yet; the plugin still goes on with {@link RecordShadow}.
 *
 * <p>Its states and what moves it between them:
 *
 * <table>
 *   <caption>The table of section 10.6, with the join's own trouble of section 10.2</caption>
 *   <tr><th>From</th><th>Event</th><th>To</th></tr>
 *   <tr><td>NEW</td><td>no record, and the first one set; or one found, empty or not, and the pack whole</td>
 *       <td>OPEN</td></tr>
 *   <tr><td>NEW</td><td>a record that cannot be read, or any throw, the first write's too</td><td>CLOSED</td></tr>
 *   <tr><td>OPEN</td><td>a write throws</td><td>FROZEN</td></tr>
 *   <tr><td>OPEN</td><td>the join throws after the opening: nothing is written</td><td>CLOSED</td></tr>
 *   <tr><td>FROZEN</td><td>a good write, a save, and that try's mark found in the file</td><td>OPEN</td></tr>
 *   <tr><td>any</td><td>quit, stop</td><td>CLOSED, for good</td></tr>
 * </table>
 *
 * <p>Everything else leaves the state as it is. A call the page gives no answer for is refused with an
 * {@link IllegalStateException} before anything is touched. A join never freezes, and a throw is never taken for a
 * record that is missing.
 *
 * <p>The base is the record, as bytes, that this login's container holds: a write is due when the pack differs from
 * it, and it moves on only once the container has taken the write. At the quit it is what the next login's container
 * is compared with, unless the last write failed.
 *
 * <p>It also keeps which pieces may leave the pack with nothing written first ({@link #goesOut}): only one that is in
 * no record the container may hold now (section 3). It counts them itself at every write and comparison, so no caller
 * can forget to. Where it can't be sure it says no, also to a piece that is in no record: that is the safe side.
 *
 * @param <I> the platform's item
 */
public final class RecordKeeper<I> {
    /** Where a keeper is in its login. */
    public enum State {
        /** Not opened: nothing in the pack comes from the container yet. */
        NEW,
        /** The pack in memory has the word; the only state in which anything goes into the pack. */
        OPEN,
        /** A write threw: the pack stands still until a mended record is known to be in the player's file. */
        FROZEN,
        /** Nothing is written any more in this login; no call leaves this state. */
        CLOSED
    }

    /** What a call that may write did. */
    public enum Result {
        /** The container holds the pack already. */
        UNCHANGED,
        /** The container has the pack now. */
        WRITTEN,
        /** The write threw: logged, and the base is as it was. */
        FAILED,
        /** In this state the call writes nothing. */
        NOTHING
    }

    /** The container of one login. Each step may throw. */
    public interface Container {
        /** What the container holds under the record's key. */
        Reading read();

        /**
         * Builds the whole record aside, with the keys of the container it does not know. Nothing is set yet.
         *
         * @param ofTry the number of the try to lift a freeze that this write begins, for its mark; empty for a write
         *     that is no try
         */
        Built build(CompanionRecord record, OptionalInt ofTry);
    }

    /**
     * A record built aside.
     *
     * @param written what it leaves out and by how much it is over the bound
     * @param set puts it into the container, in one step
     */
    public record Built(CompanionRecord.Written written, Runnable set) {
    }

    /**
     * The pack as it is now.
     *
     * @param asRecord the record it makes, with no unread bytes: the keeper adds those it carries
     * @param withoutBytes the pieces whose bytes cannot be made, those beside the pack too; copies, so that a later
     *     change of a piece changes nothing here
     * @param pieceAt a copy of the piece at a place of {@code asRecord}, for one that is too big for an array
     * @param <I> the platform's item
     */
    public record Pack<I>(CompanionRecord asRecord, List<I> withoutBytes,
                          Function<CompanionRecord.LeftOut, I> pieceAt) {
        public Pack {
            withoutBytes = List.copyOf(withoutBytes);
        }

        private List<I> allButStored(List<CompanionRecord.LeftOut> tooBig) {
            List<I> pieces = new ArrayList<>(withoutBytes);
            tooBig.forEach(each -> pieces.add(pieceAt.apply(each)));
            return pieces;
        }
    }

    /** The wait after the first save of a freeze that was not confirmed, in seconds (sections 3 and 10.6). */
    static final int FIRST_WAIT_SECONDS = 1;
    /** The longest wait between two saves of a freeze, in seconds (sections 3 and 10.6). */
    static final int LONGEST_WAIT_SECONDS = 60;

    private static final String WRITE_THREW = "write";
    private static final String OVER = "over";
    private static final String TOO_BIG = "too big";

    private final Container container;
    private final BoundedLog log;
    private final OmissionCount<I> omissions;
    private State state = State.NEW;
    private boolean readBegun;
    /** What this login's container gave; null until it was read. */
    private Reading reading;
    private CompanionRecord base;
    private List<CompanionRecord.Unread> stillUnread = List.of();
    /** The number of this keeper's last try, a failed one too; it never starts again, so no mark fits two tries. */
    private int tryNumber;
    private boolean tryOpen;
    private int waitSeconds;
    /** A piece was let out and the pack has not been settled since: the piece may still lie in it. */
    private boolean pieceGoingOut;

    /** @param same whether two pieces are the same item, data and amount; where they lie does not count */
    public RecordKeeper(Container container, BoundedLog log, BiPredicate<I, I> same) {
        this.container = container;
        this.log = log;
        this.omissions = new OmissionCount<>(same);
    }

    public State state() {
        return state;
    }

    /** Whether anything may go into the pack. */
    public boolean takesIn() {
        return state == State.OPEN;
    }

    /**
     * Reads this login's container, once. A record that cannot be read closes the keeper, and so does a throw, which
     * goes on to the caller: no companion in this login, and nothing written over what is there.
     */
    public Reading read() {
        refuseUnless(state == State.NEW && !readBegun, "read its container");
        readBegun = true;
        boolean readable = false;
        try {
            reading = container.read();
            readable = reading.kind() != Reading.Kind.UNREADABLE;
            return reading;
        } finally {
            if (!readable) {
                moveTo(State.CLOSED);
            }
        }
    }

    /**
     * Opens on a login that has no record: sets the first one, kit and all. A throw closes the keeper and goes on to
     * the caller, whether or not the container took the record: the next login reads what is there, so the kit is
     * given once either way. A quit that comes from inside the write leaves it closed, with no throw.
     */
    public void openWithFirst(Pack<I> first) {
        refuseUnless(state == State.NEW && reading != null && reading.kind() == Reading.Kind.MISSING,
                "set a first record");
        State after = State.CLOSED;
        try {
            writeWhole(first, OptionalInt.empty(), true);
            after = State.OPEN;
        } finally {
            moveTo(after);
        }
    }

    /**
     * Opens on the record that was read, empty or not, once the pack made of it is whole. That record is the base.
     *
     * @param pack what that record came to; what could not be read this time either is written back at every write
     */
    public void open(Restored<?> pack) {
        refuseUnless(hasARecordToOpenOn(), "open on a record");
        openOnTheReading(pack.unread());
    }

    /**
     * Opens at a second login whose container is as the quit left it: the pack in memory goes on, and the record's own
     * unread pieces stay as they are. Nothing read again changes them: a piece that could be read now is not in the
     * pack in memory and would be lost, and one that no longer can is in it and would be there twice.
     */
    public void openOnThePackInMemory() {
        refuseUnless(hasARecordToOpenOn(), "open on a record");
        openOnTheReading(reading.record().unread());
    }

    /**
     * The join threw, before the keeper opened or after it (the seat, the body, the welcome): closed, and nothing is
     * written, since nothing of the pack could be moved yet. Not for a quit, which writes.
     */
    public void joinThrew() {
        refuseUnless(state != State.FROZEN, "end as a join that threw");
        moveTo(State.CLOSED);
    }

    /**
     * Writes the pack if it differs from the base. A write that throws freezes the keeper; frozen or closed, it writes
     * nothing here. For any moment inside a click, a drag or another move: a piece that was just let out may still lie
     * in the pack, so it is not counted again.
     */
    public Result compareAndWrite(Pack<I> pack) {
        return compareAndWrite(pack, false);
    }

    /**
     * As {@link #compareAndWrite(Pack)}, for a pack that no click, drag or other move is under way in, as at the tick.
     * If there is nothing to write, the container surely holds the base, so what lies in the pack and not in the base
     * may leave.
     */
    public Result compareAndWriteSettled(Pack<I> pack) {
        return compareAndWrite(pack, true);
    }

    private Result compareAndWrite(Pack<I> pack, boolean settled) {
        refuseUnless(state != State.NEW, "write a pack");
        if (state != State.OPEN) {
            return Result.NOTHING;
        }
        return contained(() -> writeIfItDiffers(pack, settled));
    }

    /**
     * Begins a try to lift the freeze: writes the pack whole, not compared, since a container that threw may hold the
     * old record or the new one. The caller then saves the player and looks for this try's mark in the file. One try
     * at a time.
     *
     * <p>The try's number is taken before the write, goes with it, and is used up even if the write throws: a container
     * that took the record first holds that number, and any save can put it into the file. The number alone proves
     * neither the login nor the file: each keeper counts from 1, and an answer is only as good as the look behind it.
     * The mark's random bytes, the seat, the time limit and the reading of the file are the caller's to add.
     *
     * @return the number of the try; empty if the write threw, which leaves no try open and the wait as it was, or if
     *     the keeper is closed
     */
    public OptionalInt mend(Pack<I> pack) {
        if (state == State.CLOSED) {
            return OptionalInt.empty();
        }
        refuseUnless(state == State.FROZEN && !tryOpen, "begin a try to lift a freeze");
        tryNumber++;
        OptionalInt thisTry = OptionalInt.of(tryNumber);
        if (contained(() -> writeWhole(pack, thisTry, true)) != Result.WRITTEN) {
            return OptionalInt.empty();
        }
        tryOpen = true;
        return thisTry;
    }

    /** The mark of this try was found in the player's file: the freeze is lifted, if that try is still open. */
    public void markFound(int ofTry) {
        if (isOpenTry(ofTry)) {
            tryOpen = false;
            moveTo(State.OPEN);
            log.cleared(WRITE_THREW);
        }
    }

    /** This try is over without its mark, its time run out too: still frozen, and the next save waits longer. */
    public void markNotFound(int ofTry) {
        if (isOpenTry(ofTry)) {
            tryOpen = false;
            waitSeconds = waitSeconds == 0 ? FIRST_WAIT_SECONDS : Math.min(waitSeconds * 2, LONGEST_WAIT_SECONDS);
        }
    }

    /** How long the next save of this freeze waits after the last one; 0 before the first. The caller has the clock. */
    public int waitSeconds() {
        return waitSeconds;
    }

    /**
     * A piece is about to leave the pack: whether it may with nothing written first, and if so one of its kind is used
     * up. Open or frozen only: section 3 lets such a piece out of a frozen pack too, whole.
     *
     * @return false if a record the container may hold now may have the piece
     */
    public boolean goesOut(I piece) {
        if ((state != State.OPEN && state != State.FROZEN) || !omissions.useUp(piece)) {
            return false;
        }
        pieceGoingOut = true;
        return true;
    }

    /**
     * The pieces that are in no record the container may hold now. Readable after the quit too, for the hand-over of
     * what still lies in the pack then; that is no permission for a click.
     */
    public List<I> leftOut() {
        return omissions.pieces();
    }

    /**
     * The quit or the stop: closed for good, whatever the last write does. An open keeper writes the pack if it
     * differs, a frozen one tries once more, whole; one that never opened, or is closed, writes nothing. The pack is
     * settled: its screens are closed.
     */
    public Result quit(Pack<I> pack) {
        State was = state;
        moveTo(State.CLOSED);
        return switch (was) {
            case OPEN -> contained(() -> writeIfItDiffers(pack, true));
            // Nobody looks for a mark after a quit, so this last write is no numbered try.
            case FROZEN -> contained(() -> writeWhole(pack, OptionalInt.empty(), true));
            case NEW, CLOSED -> Result.NOTHING;
        };
    }

    /** The one place that changes the state: it never leaves CLOSED, also when a quit came inside another call. */
    private void moveTo(State next) {
        if (state != State.CLOSED) {
            state = next;
        }
    }

    private boolean hasARecordToOpenOn() {
        return state == State.NEW && reading != null && reading.record() != null;
    }

    private void openOnTheReading(List<CompanionRecord.Unread> unread) {
        base = reading.record();
        stillUnread = unread;
        moveTo(State.OPEN);
    }

    private void freeze() {
        moveTo(State.FROZEN);
        tryOpen = false;
        waitSeconds = 0;
    }

    private boolean isOpenTry(int number) {
        return state == State.FROZEN && tryOpen && number == tryNumber;
    }

    private Result writeIfItDiffers(Pack<I> pack, boolean settled) {
        // What no write can hold is passed over: it makes no write due, neither once nor on every tick.
        CompanionRecord whole = pack.asRecord().withUnread(stillUnread);
        List<CompanionRecord.LeftOut> tooBig = whole.tooBig();
        if (!base.equals(whole.without(tooBig))) {
            return writeWhole(pack, OptionalInt.empty(), settled);
        }
        if (settled) {
            countAnew(pack.allButStored(tooBig));
        }
        sayWhatIsTooBig(tooBig);
        return Result.UNCHANGED;
    }

    /**
     * Two steps: the record is built aside, then set at once. If the building throws, nothing was set, and what may
     * leave stays as it was. A set that throws may have taken the record or not, so before it what may leave is cut to
     * what the new record leaves out as well. The cut starts from what is left and never from the base again: after a
     * set that threw the container may hold a record that is neither.
     */
    private Result writeWhole(Pack<I> pack, OptionalInt ofTry, boolean settled) {
        State begun = state;
        CompanionRecord whole = pack.asRecord().withUnread(stillUnread);
        Built built = container.build(whole, ofTry);
        if (state != begun) {
            // A quit came inside the building, and nothing is written after a quit.
            return Result.NOTHING;
        }
        List<CompanionRecord.LeftOut> tooBig = built.written().leftOut();
        CompanionRecord held = whole.without(tooBig);
        List<I> leavesOut = pack.allButStored(tooBig);
        omissions.cutTo(leavesOut);
        try {
            built.set().run();
        } finally {
            if (state != begun) {
                // A quit came inside the set: which of the two records was set last is not known here.
                omissions.cutTo(leavesOut);
            }
        }
        if (state != begun) {
            return Result.NOTHING;
        }
        base = held;
        if (settled || !pieceGoingOut) {
            countAnew(leavesOut);
        }
        sayIfOver(built.written().stillOver(), tooBig.isEmpty());
        sayWhatIsTooBig(tooBig);
        return Result.WRITTEN;
    }

    private void countAnew(List<I> pieces) {
        omissions.replaceWith(pieces);
        pieceGoingOut = false;
    }

    /** Whatever the write throws freezes an open keeper and is logged once; an Error goes on to the caller. */
    private Result contained(Supplier<Result> write) {
        try {
            return write.get();
        } catch (RuntimeException threw) {
            writeThrew(threw);
            return Result.FAILED;
        } catch (Error threw) {
            writeThrew(threw);
            throw threw;
        }
    }

    private void writeThrew(Throwable threw) {
        // Frozen before anything is said: a quit that comes from inside the log must write whole, not compare.
        if (state == State.OPEN) {
            freeze();
        }
        log.once(WRITE_THREW, "the companion's record could not be written: " + threw);
    }

    /** Over the bound is a report and no fault: no item is left out for it (section 5). */
    private void sayIfOver(long bytesOver, boolean whole) {
        if (bytesOver > 0) {
            log.once(OVER, "the companion's record is " + bytesOver + " bytes over the bound; written "
                    + (whole ? "whole" : "but for what is too big for one array"));
        } else {
            log.cleared(OVER);
        }
    }

    private void sayWhatIsTooBig(List<CompanionRecord.LeftOut> tooBig) {
        if (tooBig.isEmpty()) {
            log.cleared(TOO_BIG);
            return;
        }
        List<String> places = new ArrayList<>();
        for (CompanionRecord.LeftOut each : tooBig) {
            places.add(each.besideIndex() < 0 ? "slot " + each.slot() : "beside " + each.besideIndex());
        }
        log.once(TOO_BIG, "the companion's record leaves out what is too big for one array: " + places);
    }

    private void refuseUnless(boolean answered, String what) {
        if (!answered) {
            throw new IllegalStateException("a keeper that is " + state + (tryOpen ? ", with a try open," : "")
                    + " does not " + what + " now");
        }
    }
}
