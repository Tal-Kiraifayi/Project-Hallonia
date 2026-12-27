package dev.hallonia.spike.core;

import java.io.IOException;
import java.io.InputStream;
import java.util.Optional;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.LongSupplier;

/**
 * One timed look for one try's mark in a player's saved file, beside the server's thread, for at most
 * {@link #LIMIT_NANOS} (design: docs/companion-persistence-stored-record.md, section 10.6). It reads with
 * {@link SavedMark}. <b>Proposed; nobody calls it yet</b>, only its unit tests.
 * No retries and no waiting between tries (the keeper has them), no logging, and no thread of its own.
 *
 * <p><b>Threads.</b> The server's thread alone calls {@link #begin}, {@link #answer} and {@link #stop}; it alone
 * touches {@code current}, so that field needs no lock. The executor's thread runs one {@code Look}'s task. They
 * share only: {@code Look.result} (volatile; written once by the task with an immutable enum, read by the server's
 * thread), {@code Look.open} (volatile; the task's stream, written by the task, read by the server's thread to close
 * it), {@code Look.over} (volatile; set by the server's thread, read by the task) and {@code taskRunning} (atomic;
 * set by the server's thread before a task is handed over, cleared by the task once its stream
 * is closed, just before it gives its result). A late task writes only into its own, abandoned {@code Look}, which
 * nobody reads again: that is how a late FOUND is dropped.
 * The task checks {@code over} after it has published {@code open}, and the server's thread publishes {@code over}
 * before it reads {@code open}: with volatiles one of the two sees the other, so the stream is closed either way.
 *
 * <p>The executor must not be the server's thread; a close that waits behind a task blocked in a read on a
 * one-thread executor waits for that task, so give the executor room for two tasks. While a task hangs, every later
 * look is NOT_FOUND: one thread is the most that a file nobody can read may hold.
 */
public final class MarkLook {
    /** The time a look may take: 10 seconds. */
    public static final long LIMIT_NANOS = 10_000_000_000L;

    /**
     * Opens the player's file; may block (it runs beside). A missing file is an {@link IOException}. The game replaces
     * that file at every save, so it must be opened in a way that lets it be renamed meanwhile: on Windows with
     * {@code Files.newInputStream}, not {@code FileInputStream} (Hypothesis, to be shown on a server).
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
        volatile InputStream open;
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
    private final AtomicBoolean taskRunning = new AtomicBoolean();
    private Look current;

    /**
     * @param random the 16 random bytes of this login's marks; copied
     * @param nanos monotonic nanoseconds with {@link System#nanoTime}'s contract; {@code System::nanoTime} unless a
     *              test gives another
     */
    public MarkLook(byte[] random, Opener opener, Executor beside, LongSupplier nanos) {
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
        if (!taskRunning.compareAndSet(false, true)) {
            look.result = SavedMark.Result.NOT_FOUND;
            return;
        }
        try {
            beside.execute(() -> run(look, mark));
        } catch (RuntimeException | Error notStarted) {
            // Refused, or the server can start no thread now: no task runs, so none will clear this.
            taskRunning.set(false);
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
        if (nanos.getAsLong() - look.startedAt >= LIMIT_NANOS) {
            giveUp(look);
            return Optional.of(new Answer(SavedMark.Result.NOT_FOUND, look.attempt));
        }
        if (result == null) {
            return Optional.empty();
        }
        current = null;
        return Optional.of(new Answer(result, look.attempt));
    }

    /** The quit: the awaited look is over without an answer and its stream is closed beside. */
    public void stop() {
        if (current != null) {
            giveUp(current);
        }
    }

    private void giveUp(Look look) {
        current = null;
        look.over = true;
        InputStream stream = look.open;
        if (stream != null) {
            try {
                beside.execute(() -> closeQuietly(stream));
            } catch (RuntimeException | Error notStarted) {
                // the task closes its own stream when it ends; the close here only hurries it
            }
        }
    }

    private void run(Look look, SavedMark mark) {
        SavedMark.Result result = SavedMark.Result.NOT_FOUND;
        try (InputStream stream = opener.open()) {
            look.open = stream;
            result = look.over ? SavedMark.Result.NOT_FOUND : mark.lookIn(stream);
        } catch (Throwable fault) {
            result = SavedMark.Result.NOT_FOUND;
        } finally {
            // Last, with the file closed: whoever sees the answer may save the player and begin the next look.
            taskRunning.set(false);
            look.result = result;
        }
    }

    private static void closeQuietly(InputStream stream) {
        try {
            stream.close();
        } catch (IOException | RuntimeException ignored) {
            // nothing to do about a stream that will not close
        }
    }
}
