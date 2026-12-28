package dev.hallonia.spike.core;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Queue;
import java.util.function.BiPredicate;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * The keeper of a companion's record for one login of its owner: the only writer of that login's container, from the
 * reading at the join to the last write at the quit (the stored-record page of bug #434, sections 10.2, 10.3 and
 * 10.6). The join opens it through {@link RecordAtJoin}. The plugin's own demo still goes on with {@link RecordShadow};
 * a demo whose record use is LIVE has a keeper. {@link FreezeTries} makes its tries to lift a freeze. Unit tests cover
 * all of it; the server checks of the join, the writes, the freeze and its lifting passed in a local full run at
 * ff9f3a9c (2026-12-27).
 *
 * <p>Its states and what moves it between them:
 *
 * <table>
 *   <caption>The table of section 10.6, with the join's own trouble of section 10.2</caption>
 *   <tr><th>From</th><th>Event</th><th>To</th></tr>
 *   <tr><td>NEW</td><td>no record, and the first one set; or one found, empty or not, and the pack whole</td>
 *       <td>OPEN</td></tr>
 *   <tr><td>NEW</td><td>a record that cannot be read, and the first one set over it with the old bytes aside
 *       ({@link #openOverWhatCannotBeRead})</td><td>OPEN</td></tr>
 *   <tr><td>NEW</td><td>any throw, the first write's too</td><td>CLOSED</td></tr>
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
 * <p>One call at a time: from inside a call every other one that can change something, a quit too, is refused the same
 * way. Only the container and the pack's lookups run inside one, and by their contract they never come back here. What
 * there is to log is said after the call is done, so a log may call anything, and a quit from there is a real one: the
 * last record is set when it returns. This is no lock: all calls come from the server's thread.
 *
 * <p>The base is the record, as bytes, that this login's container holds: a write is due when the pack differs from
 * it, and it moves on only once the container has taken the write. A copy of it is the image the quit leaves for the
 * next login ({@link #imageOfTheQuit}), unless the last write failed.
 *
 * <p>It also keeps which pieces are in no record the container may hold now (section 3; {@link #leftOut}). It counts
 * them itself at every write and comparison, so no caller can forget to. One it can't be sure of is not counted, also
 * if it is in no record: that is the safe side.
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

    /** The container of one login. Each step may throw; none calls the keeper, which would refuse it. */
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

        /**
         * Builds the first record aside where a record that cannot be read is. Nothing is set yet. Its set puts the new
         * record under the key first, so that no throw leaves the container with no record and a second kit at the next
         * login; then it sets the old bytes aside, or drops them if that cannot be done, and the answer of
         * {@link SetAside#oldBytes} says which.
         */
        SetAside buildOverWhatCannotBeRead(CompanionRecord first);
    }

    /**
     * A first record built aside over one that cannot be read.
     *
     * @param built as for {@link Container#build}
     * @param oldBytes where the old bytes are once {@code built.set()} has run, in words for the log
     */
    public record SetAside(Built built, Supplier<String> oldBytes) {
    }

    /**
     * A record built aside.
     *
     * @param written what it leaves out and by how much it is over the bound
     * @param set puts it into the container: one replacement of the whole record, done when it returns, with nothing
     *     put off and nothing called back. The keeper relies on that and can't make up for it: a set that wrote later
     *     could land on the quit's record
     */
    public record Built(CompanionRecord.Written written, Runnable set) {
    }

    /**
     * The pack as it is now.
     *
     * @param asRecord the record it makes, with no unread bytes: the keeper adds those it carries
     * @param withoutBytes the pieces whose bytes cannot be made, those beside the pack too; copies, so that a later
     *     change of a piece changes nothing here
     * @param pieceAt a copy of the piece at a place of {@code asRecord}, for one that is too big for an array. Pure: it
     *     looks up, does nothing else, and never calls the keeper
     * @param settled whether no click, drag or other move is under way in it, as at the tick. Inside one, a piece on
     *     its way out may still lie in the pack, so what is in no record is then never counted anew, only cut
     * @param <I> the platform's item
     */
    public record Pack<I>(CompanionRecord asRecord, List<I> withoutBytes,
                          Function<CompanionRecord.LeftOut, I> pieceAt, boolean settled) {
        public Pack {
            withoutBytes = List.copyOf(withoutBytes);
        }

        /** The pieces of this pack that a record of it has no row for. */
        List<I> leftOutOfTheRecord() {
            return allButStored(asRecord.tooBig());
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
    private boolean running;
    /** What the running call has for the log, in its order; said once the call is done. */
    private final Queue<Runnable> forTheLog = new ArrayDeque<>();
    /** What this login's container gave; null until it was read. */
    private Reading reading;
    private CompanionRecord base;
    /** Null until a quit whose last write is good, or had nothing to write. */
    private CompanionRecord image;
    private List<CompanionRecord.Unread> stillUnread = List.of();
    /** The number of this keeper's last try, a failed one too; it never starts again, so no mark fits two tries. */
    private int tryNumber;
    /** The last try waits for its answer; only ever so in FROZEN. */
    private boolean tryOpen;
    private int waitSeconds;
    /** The last record found the same as the base, with the base and the unread bytes it was found against. */
    private CompanionRecord lookedAt;
    private CompanionRecord lookedBase;
    private List<CompanionRecord.Unread> lookedUnread;
    private List<CompanionRecord.LeftOut> lookedTooBig;
    private int fullLooks;

    /**
     * @param same whether two pieces are the same item, data and amount; where they lie does not count. Pure: it
     *     compares, does nothing else, and never calls the keeper
     */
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

    /** The bytes nobody here could read, which every write puts back as they were; none before the opening. */
    public List<CompanionRecord.Unread> stillUnread() {
        return stillUnread;
    }

    /**
     * Reads this login's container, once. A throw closes the keeper and goes on to the caller: no companion in this
     * login, and nothing written over what is there. A record that cannot be read does not close it: the keeper is
     * opened by {@link #openOverWhatCannotBeRead}, or closed by the join that threw.
     */
    public Reading read() {
        return alone(state == State.NEW && reading == null, "read its container", () -> closingOnAThrow(() -> {
            reading = container.read();
            return reading;
        }));
    }

    /**
     * Opens on a login whose record cannot be read: the first record is set over it, with the old bytes aside, in the
     * one set of the container. The base is that first record. A throw closes the keeper and goes on to the caller,
     * whether or not the container took the record; if it took it, the next login reads that record.
     *
     * @return where the old bytes are now, in words for the log
     */
    public String openOverWhatCannotBeRead(Pack<I> first) {
        boolean cannotBeRead = state == State.NEW && reading != null && reading.kind() == Reading.Kind.UNREADABLE;
        return alone(cannotBeRead, "set a first record over one it cannot read", () -> closingOnAThrow(() -> {
            List<Supplier<String>> oldBytes = new ArrayList<>(1);
            writeBuilt(first, whole -> {
                SetAside aside = container.buildOverWhatCannotBeRead(whole);
                oldBytes.add(aside.oldBytes());
                return aside.built();
            });
            state = State.OPEN;
            return oldBytes.getFirst().get();
        }));
    }

    /**
     * Opens on a login that has no record: sets the first one, kit and all. A throw closes the keeper and goes on to
     * the caller, whether or not the container took the record: the next login reads what is there, so the kit is
     * given once either way.
     */
    public void openWithFirst(Pack<I> first) {
        boolean noRecord = state == State.NEW && reading != null && reading.kind() == Reading.Kind.MISSING;
        alone(noRecord, "set a first record", () -> closingOnAThrow(() -> {
            Result result = writeWhole(first, OptionalInt.empty());
            state = State.OPEN;
            return result;
        }));
    }

    private <T> T closingOnAThrow(Supplier<T> stepOfTheJoin) {
        try {
            return stepOfTheJoin.get();
        } catch (RuntimeException | Error threw) {
            close();
            throw threw;
        }
    }

    /**
     * Opens on the record that was read, empty or not, once the pack made of it is whole. That record is the base.
     *
     * @param pack what that record came to; what could not be read this time either is written back at every write
     */
    public void open(Restored<?> pack) {
        openOnTheReading(pack::unread);
    }

    /**
     * Opens at a second login whose container is as the quit left it: the pack in memory goes on, and the record's own
     * unread pieces stay as they are. Nothing read again changes them: a piece that could be read now is not in the
     * pack in memory and would be lost, and one that no longer can is in it and would be there twice.
     */
    public void openOnThePackInMemory() {
        openOnTheReading(() -> reading.record().unread());
    }

    private void openOnTheReading(Supplier<List<CompanionRecord.Unread>> unread) {
        boolean aRecord = state == State.NEW && reading != null && reading.record() != null;
        alone(aRecord, "open on a record", () -> {
            base = reading.record();
            stillUnread = unread.get();
            state = State.OPEN;
            return state;
        });
    }

    /**
     * The join threw, before the keeper opened or after it (the seat, the body, the welcome): closed, and nothing is
     * written, since nothing of the pack could be moved yet. Not for a quit, which writes.
     */
    public void joinThrew() {
        alone(state != State.FROZEN, "end as a join that threw", this::close);
    }

    /**
     * Writes the pack if it differs from the base. A write that throws freezes the keeper; frozen or closed, it writes
     * nothing here. If there is nothing to write, the container surely holds the base, so what lies in a settled pack
     * and not in the base is in no record.
     */
    public Result compareAndWrite(Pack<I> pack) {
        return alone(state != State.NEW, "write a pack",
                () -> state == State.OPEN ? contained(() -> writeIfItDiffers(pack)) : Result.NOTHING);
    }

    /** Whether a try to lift a freeze could begin now: frozen, and no other try is under way. */
    public boolean mayBeginATry() {
        return state == State.FROZEN && !tryOpen;
    }

    /**
     * Begins a try to lift the freeze: writes the pack whole, not compared, since a container that threw may hold the
     * old record or the new one. The caller then saves the player and looks for this try's mark in the file. One try
     * at a time, and only with a settled pack: what is in no record is counted anew after it, so it is refused inside
     * a click.
     *
     * <p>The try's number is taken before the write, goes with it, and is used up even if the write throws: a container
     * that took the record first holds that number, and any save can put it into the file. The number alone proves
     * neither the login nor the file: each keeper counts from 1, and an answer is only as good as the look behind it.
     * The mark's random bytes, the seat, the time limit and the reading of the file are the caller's to add.
     *
     * <p>A throw that goes on, the log's too, ends the try it began: still frozen, and the next one may begin.
     *
     * @return the number of the try this call began; empty if its write threw, which leaves no try open and the wait as
     *     it was, if the keeper is closed, or if a call from its own log lines has ended that try already
     */
    public OptionalInt mend(Pack<I> pack) {
        boolean mayBegin = mayBeginATry() && pack.settled();
        int ofThisCall = tryNumber + 1;
        try {
            alone(mayBegin || state == State.CLOSED, "begin a try to lift a freeze with this pack", () -> {
                if (state == State.FROZEN) {
                    tryNumber = ofThisCall;
                    tryOpen = contained(() -> writeWhole(pack, OptionalInt.of(ofThisCall))) == Result.WRITTEN;
                }
                return tryOpen;
            });
        } catch (RuntimeException | Error threw) {
            // The caller never learns this number, so nobody would end the try and no other could begin.
            if (tryNumber == ofThisCall) {
                tryOpen = false;
            }
            throw threw;
        }
        // Asked once the log has spoken: from there a quit may have ended this try, or an answer, and begun another.
        return tryOpen && tryNumber == ofThisCall ? OptionalInt.of(ofThisCall) : OptionalInt.empty();
    }

    /** The mark of this try was found in the player's file: the freeze is lifted, if that try is still open. */
    public void markFound(int ofTry) {
        endTry(ofTry, () -> {
            state = State.OPEN;
            isOver(WRITE_THREW);
        });
    }

    /** This try is over without its mark, its time run out too: still frozen, and the next save waits longer. */
    public void markNotFound(int ofTry) {
        endTry(ofTry, () -> waitSeconds =
                waitSeconds == 0 ? FIRST_WAIT_SECONDS : Math.min(waitSeconds * 2, LONGEST_WAIT_SECONDS));
    }

    /** An answer for any try but the open one changes nothing. */
    private void endTry(int number, Runnable withThisAnswer) {
        alone(true, "take an answer", () -> {
            if (tryOpen && number == tryNumber) {
                tryOpen = false;
                withThisAnswer.run();
            }
            return state;
        });
    }

    /** How long the next save of this freeze waits once a try is over; 0 before the first. The caller has the clock. */
    public int waitSeconds() {
        return waitSeconds;
    }

    /**
     * The pieces that are in no record the container may hold now. Readable after the quit too, for the hand-over of
     * what still lies in the pack then.
     */
    public List<I> leftOut() {
        return omissions.pieces();
    }

    /**
     * The quit or the stop: closed for good, whatever the last write does. An open keeper writes the pack if it
     * differs, a frozen one tries once more, whole; one that never opened, or is closed, writes nothing. The pack is
     * settled: its screens are closed. When it returns, all is done: the last record is set, unless it says FAILED.
     *
     * @param pack a settled one; one that is not is written all the same, but a piece newly left out is then missing
     *     in {@link #leftOut}
     */
    public Result quit(Pack<I> pack) {
        return alone(true, "quit", () -> {
            State was = state;
            // Before the write, so that no throw can keep the keeper open.
            close();
            Result last = switch (was) {
                case OPEN -> contained(() -> writeIfItDiffers(pack));
                // Nobody looks for a mark after a quit, so this last write is no numbered try.
                case FROZEN -> contained(() -> writeWhole(pack, OptionalInt.empty()));
                case NEW, CLOSED -> Result.NOTHING;
            };
            if (last == Result.UNCHANGED || last == Result.WRITTEN) {
                image = base.copy();
            }
            return last;
        });
    }

    /**
     * What the container held as the quit was done, for a second login to compare its own container with: the base,
     * with the unread bytes and without what was left out, also if the quit had nothing to write. A copy: nothing
     * changes it any more.
     *
     * @return empty before the quit, after one whose last write threw, and for a keeper that never opened
     */
    public Optional<CompanionRecord> imageOfTheQuit() {
        return Optional.ofNullable(image);
    }

    /**
     * The one guard: runs a call that can change something, or refuses it before anything is touched, if another one is
     * running or this state has no answer for it. A throw of the call goes on; an Error of the log's after it is added
     * to it as suppressed.
     */
    private <T> T alone(boolean answered, String what, Supplier<T> call) {
        if (running || !answered) {
            throw new IllegalStateException("a keeper that is " + state + (tryOpen ? ", with a try open," : "")
                    + (running ? ", in the middle of another call," : "") + " does not " + what + " now");
        }
        running = true;
        try (Guard left = this::leave) {
            return call.get();
        }
    }

    /** Held while a call runs. */
    private interface Guard extends AutoCloseable {
        @Override
        void close();
    }

    /** Each line is taken out before it is said, so none is said twice; one that throws keeps no other back. */
    private void leave() {
        running = false;
        if (!forTheLog.isEmpty()) {
            try {
                forTheLog.remove().run();
            } finally {
                leave();
            }
        }
    }

    /** The one place that closes; nothing opens a closed keeper. */
    private State close() {
        tryOpen = false;
        state = State.CLOSED;
        return state;
    }

    /**
     * How often a look at an unchanged pack made the whole record and compared it with the base (issue 478): the
     * record is made and copied only when the caller hands over another record than the last one that was found the
     * same as the base. The caller does that only when something changed (an item that is not equal to its copy, the
     * food, the saturation or the health); see {@code PackDraft}.
     */
    int fullLooks() {
        return fullLooks;
    }

    private Result writeIfItDiffers(Pack<I> pack) {
        // What no write can hold is passed over: it makes no write due, neither once nor on every tick.
        List<CompanionRecord.LeftOut> tooBig;
        if (pack.asRecord() == lookedAt && base == lookedBase && stillUnread == lookedUnread) {
            // The same record against the same base and the same unread bytes: the answer cannot be another.
            tooBig = lookedTooBig;
        } else {
            fullLooks++;
            CompanionRecord whole = pack.asRecord().withUnread(stillUnread);
            tooBig = whole.tooBig();
            if (!base.equals(whole.without(tooBig))) {
                return writeWhole(pack, OptionalInt.empty());
            }
            lookedAt = pack.asRecord();
            lookedBase = base;
            lookedUnread = stillUnread;
            lookedTooBig = tooBig;
        }
        if (pack.settled()) {
            omissions.replaceWith(pack.allButStored(tooBig));
        }
        sayWhatIsTooBig(tooBig);
        return Result.UNCHANGED;
    }

    /**
     * Two steps: the record is built aside, then set at once. If the building throws, nothing was set, and the count of
     * what is in no record stays as it was. A set that throws may have taken the record or not, so before it that count
     * is cut to what the new record leaves out as well. The cut starts from what is left and never from the base again:
     * after a set that threw the container may hold a record that is neither.
     */
    private Result writeWhole(Pack<I> pack, OptionalInt ofTry) {
        return writeBuilt(pack, whole -> container.build(whole, ofTry));
    }

    private Result writeBuilt(Pack<I> pack, Function<CompanionRecord, Built> build) {
        CompanionRecord whole = pack.asRecord().withUnread(stillUnread);
        Built built = build.apply(whole);
        List<CompanionRecord.LeftOut> tooBig = built.written().leftOut();
        CompanionRecord held = whole.without(tooBig);
        List<I> leavesOut = pack.allButStored(tooBig);
        omissions.cutTo(leavesOut);
        built.set().run();
        base = held;
        if (pack.settled()) {
            omissions.replaceWith(leavesOut);
        }
        sayIfOver(built.written().stillOver(), leavesOut.size());
        sayWhatIsTooBig(tooBig);
        return Result.WRITTEN;
    }

    /** Whatever the write throws freezes an open keeper and is logged once; an Error goes on to the caller. */
    private Result contained(Supplier<Result> write) {
        try {
            return write.get();
        } catch (RuntimeException | Error threw) {
            if (state == State.OPEN) {
                state = State.FROZEN;
                waitSeconds = 0;
            }
            // Put into words after the guard too: a throwable's own words are anybody's code.
            forTheLog.add(() -> log.once(WRITE_THREW, "the companion's record could not be written: " + threw));
            if (threw instanceof Error error) {
                throw error;
            }
            return Result.FAILED;
        }
    }

    private void say(String cause, String line) {
        forTheLog.add(() -> log.once(cause, line));
    }

    private void isOver(String cause) {
        forTheLog.add(() -> log.cleared(cause));
    }

    /** Over the bound is a report and no fault: no item is left out for it (section 5). */
    private void sayIfOver(long bytesOver, int leftOut) {
        if (bytesOver > 0) {
            say(OVER, "the companion's record is " + bytesOver + " bytes over the bound; written "
                    + (leftOut == 0 ? "whole" : "without what cannot be stored, pieces: " + leftOut));
        } else {
            isOver(OVER);
        }
    }

    private void sayWhatIsTooBig(List<CompanionRecord.LeftOut> tooBig) {
        if (tooBig.isEmpty()) {
            isOver(TOO_BIG);
            return;
        }
        List<String> places = new ArrayList<>();
        for (CompanionRecord.LeftOut each : tooBig) {
            places.add(each.besideIndex() < 0 ? "slot " + each.slot() : "beside " + each.besideIndex());
        }
        say(TOO_BIG, "the companion's record leaves out what is too big for one array: " + places);
    }
}
