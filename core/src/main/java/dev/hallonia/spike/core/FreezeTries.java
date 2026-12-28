package dev.hallonia.spike.core;

import java.util.function.LongSupplier;
import java.util.function.Supplier;

/**
 * The tries to lift the freeze of one login's {@link RecordKeeper} (the stored-record page of bug #434, sections 3 and
 * 10.6). A try writes the mended record with the try's mark, saves the player, and looks for that mark in the player's
 * file ({@link MarkLook}). The mark found lifts the freeze; anything else leaves it frozen, and the next save waits
 * longer. The keeper decides what an answer is worth and how long the wait is; this has the order and the clock.
 *
 * <p>Asked once a tick by the login's own tick, whatever its companion does: here, dead, put away or with no body. All
 * calls come from the server's thread, and none waits for the file. A login that is no longer asked lifts nothing.
 *
 * @param <I> the platform's item
 */
public final class FreezeTries<I> {
    private static final long NANOS_IN_A_SECOND = 1_000_000_000L;
    private static final String SAVE_THREW = "save";

    private final RecordKeeper<I> keeper;
    private final MarkLook look;
    private final Runnable save;
    private final LongSupplier nanos;
    private final BoundedLog log;
    /** When the last try that saved was over without its mark. */
    private long lastOver;

    /**
     * @param look this login's own, with the random bytes the keeper's container puts into its marks
     * @param save saves the player, inventory and container together; it may throw, or do nothing in silence
     * @param nanos monotonic nanoseconds, as {@link System#nanoTime} gives them
     */
    public FreezeTries(RecordKeeper<I> keeper, MarkLook look, Runnable save, LongSupplier nanos, BoundedLog log) {
        this.keeper = keeper;
        this.look = look;
        this.save = save;
        this.nanos = nanos;
        this.log = log;
    }

    /** The answer of the try under way, if it has come or its time has run out: the keeper opens, or stays frozen. */
    public void takeTheAnswer() {
        look.answer().ifPresent(answer -> {
            if (answer.result() == SavedMark.Result.FOUND) {
                keeper.markFound(answer.attempt());
                log.cleared(SAVE_THREW);
            } else {
                endsWithoutItsMark(answer.attempt());
            }
        });
    }

    /**
     * Begins a try if the keeper is frozen, no try is under way and the wait is over. The first of a freeze comes at
     * once. One whose write throws saved nothing, so the wait stays as it is and the next one comes at the next tick.
     *
     * @param settledPack the pack as it is now, with no move under way; asked only if a try begins
     */
    public void beginIfDue(Supplier<RecordKeeper.Pack<I>> settledPack) {
        if (!keeper.mayBeginATry() || !theWaitIsOver()) {
            return;
        }
        RecordKeeper.Pack<I> pack = settledPack.get();
        try {
            keeper.mend(pack).ifPresent(this::saveAndLook);
        } catch (Error threw) {
            // Of the mended write, which the keeper has logged. It is contained, unlike that of the write that froze:
            // one at each tick would keep the records of the owners asked after this one from being written.
        }
    }

    /** The login is over: the look under way ends at its next read, and nobody waits for it. */
    public void stop() {
        look.stop();
    }

    private void saveAndLook(int attempt) {
        try {
            save.run();
            look.begin(attempt);
        } catch (RuntimeException | Error threw) {
            endsWithoutItsMark(attempt);
            log.once(SAVE_THREW, "the player could not be saved with the mended record: " + threw);
        }
    }

    private void endsWithoutItsMark(int attempt) {
        keeper.markNotFound(attempt);
        lastOver = nanos.getAsLong();
    }

    /** With no wait the clock is not asked: before the first try there is no time to count from. */
    private boolean theWaitIsOver() {
        long wait = keeper.waitSeconds() * NANOS_IN_A_SECOND;
        return wait == 0 || nanos.getAsLong() - lastOver >= wait;
    }
}
