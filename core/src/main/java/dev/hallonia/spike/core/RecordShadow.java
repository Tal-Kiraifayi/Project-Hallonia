package dev.hallonia.spike.core;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.TreeSet;
import java.util.function.LongSupplier;

/**
 * The shadow of a companion's record, step 3 of the fix for bug #434: the record is written in the background while
 * play goes on as it is, and nothing in play ever comes from it. This is the rule that decides whether a write is
 * due and what a write that fails or cannot be made does; the platform gives it the container ({@link Target}) and the
 * pack as bytes. Nothing here throws: whatever the target throws is logged, with a bound, and the work goes on.
 *
 * <p>The base is the record, as bytes, that this login's container holds now. It moves on only once the container has
 * taken the write: a write that throws leaves it as it was, and the next call tries again. A new login has no base
 * until its container is read, and what is read is its base. A container that holds something that cannot be read is
 * left as it is and never written over, this login ({@link #isShut}); it counts for nothing a player may do.
 *
 * <p>A piece that cannot be an array of the record is left out of the write, and is passed over in the comparison, so
 * that it causes no write on every tick; it is logged once.
 */
public final class RecordShadow {
    /** The container of one login. Both calls may throw. */
    public interface Target {
        /** What the container holds under the key of the shadow. */
        Reading read();

        /** Writes the whole record, leaving the keys it does not know. */
        CompanionRecord.Written write(CompanionRecord record);
    }

    /** What a call to {@link #update} did. */
    public enum Result {
        /** The base is the pack: nothing was written. */
        UNCHANGED,
        /** The container has the pack now. */
        WRITTEN,
        /** A throw: logged, and the base is as it was. The next call tries again. */
        FAILED,
        /** The container cannot be read, or it was not: nothing is written this login. */
        SHUT
    }

    /**
     * What the shadow did, to name its cost: how often it writes and how much, and how long a write takes.
     *
     * @param checks calls of {@link #update} that reached the comparison
     * @param writes writes the container took
     * @param failures writes that threw
     * @param bytes the sum of {@link CompanionRecord#counted} over the writes
     * @param nanos the sum of the time of the writes, as the clock given says it
     * @param slowest the time of the longest write
     */
    public record Cost(long checks, long writes, long failures, long bytes, long nanos, long slowest) {
    }

    private final Target target;
    private final BoundedLog log;
    private final LongSupplier clock;
    private boolean based;
    private boolean shut;
    private CompanionRecord base;
    private List<CompanionRecord.Unread> carried = List.of();
    private List<CompanionRecord.LeftOut> leftOut = List.of();
    private final TreeSet<String> withoutBytes = new TreeSet<>();
    private long checks;
    private long writes;
    private long failures;
    private long bytes;
    private long nanos;
    private long slowest;

    /** @param clock nanoseconds, for the cost only; the platform gives {@code System::nanoTime} */
    public RecordShadow(Target target, BoundedLog log, LongSupplier clock) {
        this.target = target;
        this.log = log;
        this.clock = clock;
    }

    /** True if nothing is written this login because the container could not be read. */
    public boolean isShut() {
        return shut;
    }

    public Cost cost() {
        return new Cost(checks, writes, failures, bytes, nanos, slowest);
    }

    /**
     * Writes the pack if it differs from the base.
     *
     * @param pack the record as the pack makes it, with no unread bytes: those of the container are carried over, as
     *     they were
     * @param piecesWithoutBytes the places of pieces whose bytes could not be made, such as "slot 3": left out of the
     *     pack, and each logged once for as long as it stays so
     */
    public Result update(CompanionRecord pack, Collection<String> piecesWithoutBytes) {
        try {
            return doUpdate(pack, piecesWithoutBytes);
        } catch (RuntimeException threw) {
            failures++;
            log.once("update", "the record's shadow could not be written, tried again next tick: " + threw);
            return Result.FAILED;
        }
    }

    private Result doUpdate(CompanionRecord pack, Collection<String> piecesWithoutBytes) {
        if (shut) {
            return Result.SHUT;
        }
        if (!based && !readBase()) {
            return Result.SHUT;
        }
        sayPiecesWithoutBytes(piecesWithoutBytes);
        checks++;
        CompanionRecord now = pack.withUnread(carried);
        if (base != null && base.equals(now.without(leftOut))) {
            return Result.UNCHANGED;
        }
        long began = clock.getAsLong();
        CompanionRecord.Written written;
        try {
            written = target.write(now);
        } catch (RuntimeException threw) {
            failures++;
            log.once("write", "the record's shadow could not be written, tried again next tick: " + threw);
            return Result.FAILED;
        }
        long took = Math.max(0L, clock.getAsLong() - began);
        log.cleared("write");
        log.cleared("update");
        base = now.without(written.leftOut());
        leftOut = written.leftOut();
        writes++;
        bytes += now.counted(0L);
        nanos += took;
        slowest = Math.max(slowest, took);
        sayWhatWasWritten(written);
        return Result.WRITTEN;
    }

    private boolean readBase() {
        Reading found = target.read();
        switch (found.kind()) {
            case UNREADABLE -> {
                shut = true;
                log.once("unreadable", "the record's shadow cannot be read (" + found.reason()
                        + "): it is left as it is and nothing is written over it this login");
                return false;
            }
            case MISSING -> base = null;
            default -> {
                base = found.record();
                carried = found.record().unread();
            }
        }
        based = true;
        return true;
    }

    private void sayPiecesWithoutBytes(Collection<String> places) {
        for (String place : places) {
            if (!withoutBytes.contains(place)) {
                log.once("bytes " + place, "the record's shadow leaves out the stack at " + place
                        + ": its bytes cannot be made");
            }
        }
        for (String was : withoutBytes) {
            if (!places.contains(was)) {
                log.cleared("bytes " + was);
            }
        }
        withoutBytes.clear();
        withoutBytes.addAll(places);
    }

    private void sayWhatWasWritten(CompanionRecord.Written written) {
        List<String> tooBig = new ArrayList<>();
        for (CompanionRecord.LeftOut each : written.leftOut()) {
            tooBig.add(each.besideIndex() < 0 ? "slot " + each.slot() : "beside " + each.besideIndex());
        }
        if (tooBig.isEmpty()) {
            log.cleared("too big");
        } else {
            log.once("too big", "the record's shadow leaves out what is too big for one array: " + tooBig);
        }
        if (written.stillOver() > 0) {
            log.once("over", "the record's shadow is " + written.stillOver() + " bytes over the bound; written whole");
        } else {
            log.cleared("over");
        }
        if (!written.measured()) {
            log.once("unmeasured", "what a newer version keeps in the record's shadow could not be measured");
        } else {
            log.cleared("unmeasured");
        }
    }
}
