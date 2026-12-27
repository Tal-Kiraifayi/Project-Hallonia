package dev.hallonia.spike.core;

import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Optional;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.LongSupplier;

/**
 * One timed look for one try's mark in a player's saved file, beside the server's thread, for at most
 * {@link #LIMIT_NANOS} (design: docs/companion-persistence-stored-record.md, section 10.6). It reads with
 * {@link SavedMark}. <b>Proposed; nobody calls it yet</b>, only its unit tests.
 * No retries and no waiting between tries (the keeper has them), no logging, and no thread of its own.
 *
 * <p><b>Threads.</b> The server's thread alone calls {@link #begin}, {@link #answer} and {@link #stop}; it alone
 * touches {@code current}, so that field needs no lock. The executor's thread runs one {@code Look}'s task. They
 * share only: {@code Look.result} (volatile; written by the task or, if none could start, by the server's thread,
 * which reads it), {@code Look.over} (volatile; set by the server's thread, read by the task) and {@code atWork}
 * (atomic; set by the server's thread before a task is handed over, freed by that task alone once its stream is
 * closed, just before it gives its result). A late task writes only into its own, abandoned {@code Look}, which nobody
 * reads again: that is how a late FOUND is dropped.
 *
 * <p><b>A look that is over or past its time</b> opens nothing, and an open stream ends at its next read. The task
 * alone closes the stream it opened. A read or an opening that hangs in the system is not freed by that: its thread is
 * held until the system lets go, and as long every later look is NOT_FOUND. One thread is the most that a file nobody
 * can read may hold.
 */
public final class MarkLook {
    /** The time a look may take: 10 seconds. */
    public static final long LIMIT_NANOS = 10_000_000_000L;

    /**
     * Opens the player's file; may block (it runs beside). A missing file is an {@link IOException}. The game replaces
     * that file by renames at every save, so on Windows it must be opened with {@code Files.newInputStream}: three
     * saves in a row then worked with the file held open. With {@code FileInputStream} each of them failed and the
     * player's backup was gone (Tested on Windows 11 with JDK 25.0.5 and a program that does the game's three steps,
     * not on a server).
     */
    @FunctionalInterface
    public interface Opener {
        InputStream open() throws IOException;
    }

    /** The one answer of a look, with the number of its try. */
    public record Answer(SavedMark.Result result, int attempt) { }

    private static final class Look {
        final int attempt;
        final long startedAt;
        volatile SavedMark.Result result;
        volatile boolean over;

        Look(int attempt, long startedAt) {
            this.attempt = attempt;
            this.startedAt = startedAt;
        }
    }

    private final byte[] random;
    private final Opener opener;
    private final Executor beside;
    private final LongSupplier nanos;
    /** The look whose task has not ended yet, awaited or not; null if none. */
    private final AtomicReference<Look> atWork = new AtomicReference<>();
    private Look current;

    /**
     * @param random the 16 random bytes of this login's marks; copied
     * @param beside runs each task it takes, once, on a thread that is not the server's, or refuses it with a throw;
     *              one that drops a task in silence would end the looks for good
     * @param nanos monotonic nanoseconds with {@link System#nanoTime}'s contract, asked by both threads;
     *              {@code System::nanoTime} unless a test gives another
     */
    public MarkLook(byte[] random, Opener opener, Executor beside, LongSupplier nanos) {
        if (random.length != SavedMark.RANDOM_LENGTH) {
            throw new IllegalArgumentException("the random part is " + SavedMark.RANDOM_LENGTH + " bytes");
        }
        this.random = random.clone();
        this.opener = opener;
        this.beside = beside;
        this.nanos = nanos;
    }

    /**
     * Starts the look for the mark of one try. The mark is made here, so that what is looked for and what is answered
     * have the same number.
     *
     * @throws IllegalStateException if the last look has not been answered or stopped
     */
    public void begin(int attempt) {
        if (current != null) {
            throw new IllegalStateException("a look is still awaited");
        }
        SavedMark mark = new SavedMark(random, attempt);
        Look look = new Look(attempt, nanos.getAsLong());
        current = look;
        if (!atWork.compareAndSet(null, look)) {
            look.result = SavedMark.Result.NOT_FOUND;
            return;
        }
        try {
            beside.execute(() -> run(look, mark));
        } catch (RuntimeException | Error notStarted) {
            // Refused, or the server can start no thread now. A pool may keep the task all the same: it is over, so it
            // would open nothing, and it could only free its own place.
            look.over = true;
            atWork.compareAndSet(look, null);
            look.result = SavedMark.Result.NOT_FOUND;
        }
    }

    /** Never blocks. Empty while awaited; the answer once, then empty until the next {@link #begin}. */
    public Optional<Answer> answer() {
        Look look = current;
        if (look == null) {
            return Optional.empty();
        }
        // Read before the clock: a result that is here was given before the time that is asked next.
        SavedMark.Result result = look.result;
        if (isPastItsTime(look)) {
            giveUp(look);
            return Optional.of(new Answer(SavedMark.Result.NOT_FOUND, look.attempt));
        }
        if (result == null) {
            return Optional.empty();
        }
        current = null;
        return Optional.of(new Answer(result, look.attempt));
    }

    /** The quit: the awaited look is over without an answer. */
    public void stop() {
        if (current != null) {
            giveUp(current);
        }
    }

    private void giveUp(Look look) {
        current = null;
        look.over = true;
    }

    private boolean isPastItsTime(Look look) {
        return nanos.getAsLong() - look.startedAt >= LIMIT_NANOS;
    }

    private void run(Look look, SavedMark mark) {
        SavedMark.Result result;
        try {
            result = read(look, mark);
        } catch (Throwable fault) {
            result = SavedMark.Result.NOT_FOUND;
        }
        // The file is closed: whoever sees the answer may save the player and begin the next look.
        atWork.compareAndSet(look, null);
        look.result = result;
    }

    private SavedMark.Result read(Look look, SavedMark mark) throws IOException {
        requireAwaited(look);
        try (InputStream file = opener.open()) {
            return mark.lookIn(new EndsWithItsLook(file, look));
        }
    }

    /** Spares work for nobody; whether an answer counts is decided in {@link #answer} alone. */
    private void requireAwaited(Look look) throws IOException {
        if (look.over || isPastItsTime(look)) {
            throw new IOException("the look is over");
        }
    }

    /** The player's file as long as somebody waits for the answer. */
    private final class EndsWithItsLook extends FilterInputStream {
        private final Look look;

        EndsWithItsLook(InputStream file, Look look) {
            super(file);
            this.look = look;
        }

        @Override
        public int read() throws IOException {
            requireAwaited(look);
            return super.read();
        }

        @Override
        public int read(byte[] target, int offset, int length) throws IOException {
            requireAwaited(look);
            return super.read(target, offset, length);
        }
    }
}
