package dev.hallonia.spike.core;

import java.util.ArrayList;
import java.util.List;
import java.util.OptionalInt;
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
 * it, and it moves on only once the container has taken the write.
 */
public final class RecordKeeper {
    /** Where a keeper is in its login. */
    public enum State {
        /** Not opened: nothing in the pack comes from the container yet. */
        NEW,
        /** The pack in memory has the word; the only state in which anything goes into the pack. */
        OPEN,
        /** A write threw: the pack stands still until a mended record is known to be in the player's file. */
        FROZEN,
        /** Nothing is written any more in this login. */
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

    /** The container of one login. Both calls may throw. */
    public interface Container {
        /** What the container holds under the record's key. */
        Reading read();

        /** Writes the whole record, leaving the keys it does not know. */
        CompanionRecord.Written write(CompanionRecord record);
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
    private State state = State.NEW;
    /** What this login's container gave; null until it was read. */
    private Reading reading;
    private CompanionRecord base;
    private List<CompanionRecord.Unread> stillUnread = List.of();
    private List<CompanionRecord.LeftOut> leftOut = List.of();
    /** The number of the last try of this login; it never starts again, so an old answer never fits a new try. */
    private int tryNumber;
    private boolean tryOpen;
    private int waitSeconds;

    public RecordKeeper(Container container, BoundedLog log) {
        this.container = container;
        this.log = log;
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
        refuseUnless(state == State.NEW && reading == null, "read its container");
        State after = State.CLOSED;
        try {
            reading = container.read();
            if (reading.kind() != Reading.Kind.UNREADABLE) {
                after = State.NEW;
            }
            return reading;
        } finally {
            state = after;
        }
    }

    /**
     * Opens on a login that has no record: sets the first one, kit and all. A throw closes the keeper and goes on to
     * the caller, whether or not the container took the record: the next login reads what is there, so the kit is
     * given once either way.
     */
    public void openWithFirst(CompanionRecord first) {
        refuseUnless(state == State.NEW && reading != null && reading.kind() == Reading.Kind.MISSING,
                "set a first record");
        State after = State.CLOSED;
        try {
            writeWhole(first);
            after = State.OPEN;
        } finally {
            state = after;
        }
    }

    /**
     * Opens on the record that was read, empty or not, once the pack made of it is whole. That record is the base.
     *
     * @param unread what could not be read this time either ({@link Restored#unread}): written back at every write.
     *     What could be read is in the pack now, and would be there twice if it stayed unread
     */
    public void open(List<CompanionRecord.Unread> unread) {
        refuseUnless(state == State.NEW && reading != null && reading.record() != null, "open on a record");
        base = reading.record();
        stillUnread = List.copyOf(unread);
        state = State.OPEN;
    }

    /**
     * The join threw, before the keeper opened or after it (the seat, the body, the welcome): closed, and nothing is
     * written, since nothing of the pack could be moved yet. Not for a quit, which writes.
     */
    public void joinThrew() {
        refuseUnless(state != State.FROZEN, "end as a join that threw");
        state = State.CLOSED;
    }

    /**
     * Writes the pack if it differs from the base. A write that throws freezes the keeper; frozen or closed, it writes
     * nothing here.
     *
     * @param pack the record as the pack makes it, with no unread bytes: the keeper adds those it carries
     */
    public Result compareAndWrite(CompanionRecord pack) {
        refuseUnless(state != State.NEW, "write a pack");
        if (state != State.OPEN) {
            return Result.NOTHING;
        }
        Result result = Result.FAILED;
        try {
            result = contained(() -> writeIfItDiffers(pack));
        } finally {
            // In a finally, so that an Error, which goes on to the caller, freezes too.
            if (result == Result.FAILED) {
                freeze();
            }
        }
        return result;
    }

    /**
     * Begins a try to lift the freeze: writes the pack whole, not compared, since a container that threw may hold the
     * old record or the new one. The caller then saves the player and looks for this try's mark in the file. One try
     * at a time.
     *
     * @return the number of the try; empty if the write threw, which begins no try, or if the keeper is closed
     */
    public OptionalInt mend(CompanionRecord pack) {
        if (state == State.CLOSED) {
            return OptionalInt.empty();
        }
        refuseUnless(state == State.FROZEN && !tryOpen, "begin a try to lift a freeze");
        if (contained(() -> writeWhole(pack)) == Result.FAILED) {
            return OptionalInt.empty();
        }
        tryNumber++;
        tryOpen = true;
        return OptionalInt.of(tryNumber);
    }

    /** The mark of this try was found in the player's file: the freeze is lifted, if that try is still open. */
    public void markFound(int ofTry) {
        if (isOpenTry(ofTry)) {
            tryOpen = false;
            state = State.OPEN;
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
     * The quit or the stop: closed for good, whatever the last write does. An open keeper writes the pack if it
     * differs, a frozen one tries once more, whole; one that never opened, or is closed, writes nothing.
     */
    public Result quit(CompanionRecord pack) {
        State was = state;
        state = State.CLOSED;
        return switch (was) {
            case OPEN -> contained(() -> writeIfItDiffers(pack));
            case FROZEN -> contained(() -> writeWhole(pack));
            case NEW, CLOSED -> Result.NOTHING;
        };
    }

    private void freeze() {
        state = State.FROZEN;
        tryOpen = false;
        waitSeconds = 0;
    }

    private boolean isOpenTry(int number) {
        return state == State.FROZEN && tryOpen && number == tryNumber;
    }

    private Result writeIfItDiffers(CompanionRecord pack) {
        // What the last write had to leave out is passed over, or it would make every tick a write.
        if (base.equals(pack.withUnread(stillUnread).without(leftOut))) {
            return Result.UNCHANGED;
        }
        return writeWhole(pack);
    }

    private Result writeWhole(CompanionRecord pack) {
        CompanionRecord whole = pack.withUnread(stillUnread);
        CompanionRecord.Written written = container.write(whole);
        leftOut = written.leftOut();
        base = whole.without(leftOut);
        sayWhatWasWritten(written);
        return Result.WRITTEN;
    }

    private Result contained(Supplier<Result> write) {
        try {
            return write.get();
        } catch (RuntimeException threw) {
            log.once(WRITE_THREW, "the companion's record could not be written: " + threw);
            return Result.FAILED;
        }
    }

    /** Over the bound is a report and no fault: the write is whole and good (section 5). */
    private void sayWhatWasWritten(CompanionRecord.Written written) {
        if (written.stillOver() > 0) {
            log.once(OVER, "the companion's record is " + written.stillOver() + " bytes over the bound; written whole");
        } else {
            log.cleared(OVER);
        }
        List<String> places = new ArrayList<>();
        for (CompanionRecord.LeftOut each : written.leftOut()) {
            places.add(each.besideIndex() < 0 ? "slot " + each.slot() : "beside " + each.besideIndex());
        }
        if (places.isEmpty()) {
            log.cleared(TOO_BIG);
        } else {
            log.once(TOO_BIG, "the companion's record leaves out what is too big for one array: " + places);
        }
    }

    private void refuseUnless(boolean answered, String what) {
        if (!answered) {
            throw new IllegalStateException("a keeper that is " + state + (tryOpen ? ", with a try open," : "")
                    + " does not " + what + " now");
        }
    }
}
