package dev.hallonia.spike.core;

import static dev.hallonia.spike.core.NbtBytes.byteArray;
import static dev.hallonia.spike.core.NbtBytes.compound;
import static dev.hallonia.spike.core.NbtBytes.gzip;
import static dev.hallonia.spike.core.NbtBytes.intNumber;
import static dev.hallonia.spike.core.NbtBytes.root;
import static dev.hallonia.spike.core.SavedMark.Result.FOUND;
import static dev.hallonia.spike.core.SavedMark.Result.NOT_FOUND;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.hallonia.spike.core.MarkLook.Answer;
import java.io.ByteArrayInputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Queue;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.LongSupplier;
import org.junit.jupiter.api.Test;

/** MarkLook with a queue the test runs, a clock the test sets, and the real SavedMark on bytes from NbtBytes. */
class MarkLookTest {
    private static final byte[] RANDOM = {1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16};
    private static final long SECOND = 1_000_000_000L;

    private final Queue<Runnable> queue = new ArrayDeque<>();
    private boolean refusing;
    private Error cannotStart;
    private long now = 5 * SECOND;
    private LongSupplier clock = () -> now;
    private Tracked stream;
    private MarkLook.Opener opener = () -> stream;
    private final MarkLook look = new MarkLook(RANDOM, () -> opener.open(), this::execute,
            () -> clock.getAsLong());

    private void execute(Runnable task) {
        if (refusing) {
            throw new RejectedExecutionException("refused");
        }
        if (cannotStart != null) {
            throw cannotStart;
        }
        queue.add(task);
    }

    private void runNext() {
        queue.remove().run();
    }

    private static byte[] marked() {
        return marked(7);
    }

    private static byte[] marked(int attempt) {
        return gzip(root(compound("BukkitValues", compound("hallonia:companion",
                byteArray("hallonia:mark", RANDOM), intNumber("hallonia:mark_try", attempt)))));
    }

    /** A stream that tells when it was closed, and does something at its first read. */
    private static final class Tracked extends InputStream {
        private final ByteArrayInputStream bytes;
        private Runnable atFirstRead = () -> { };
        private Runnable atClose = () -> { };
        private Error fault;
        boolean closed;

        Tracked(byte[] bytes) {
            this.bytes = new ByteArrayInputStream(bytes);
        }

        @Override
        public int read() throws IOException {
            return bytes.read();
        }

        @Override
        public int read(byte[] target, int offset, int length) {
            Runnable once = atFirstRead;
            atFirstRead = () -> { };
            once.run();
            if (fault != null) {
                throw fault;
            }
            return bytes.read(target, offset, length);
        }

        @Override
        public void close() {
            atClose.run();
            closed = true;
        }
    }

    // Fails on: an answer that is empty or wrong before the task ran, repeated, or without the number of its try.
    @Test
    void foundIsAnsweredOnceWithItsTry() {
        stream = new Tracked(marked());
        look.begin(7);
        assertEquals(Optional.empty(), look.answer());
        runNext();
        assertEquals(Optional.of(new Answer(FOUND, 7)), look.answer());
        assertEquals(Optional.empty(), look.answer());
        assertTrue(stream.closed);
    }

    // Fails on: an answer given while the file is still open: the next save may have to replace it.
    @Test
    void theAnswerComesOnlyOnceTheFileIsClosed() {
        stream = new Tracked(marked());
        List<Optional<Answer>> atClose = new ArrayList<>();
        stream.atClose = () -> atClose.add(look.answer());
        look.begin(7);
        runNext();
        assertEquals(Optional.empty(), atClose.get(0));
        assertEquals(Optional.of(new Answer(FOUND, 7)), look.answer());
    }

    // Fails on: a missing file (an IOException from the opener) that is not NOT_FOUND, or is never answered.
    @Test
    void aMissingFileIsNotFound() {
        opener = () -> {
            throw new FileNotFoundException("no such file");
        };
        look.begin(3);
        runNext();
        assertEquals(Optional.of(new Answer(NOT_FOUND, 3)), look.answer());
    }

    // Fails on: a second begin that is accepted while the first look is awaited; and on a look that cannot start
    // again once it is answered.
    @Test
    void aSecondBeginWhileAwaitedIsTheCallersMistake() {
        stream = new Tracked(marked());
        look.begin(1);
        assertThrows(IllegalStateException.class, () -> look.begin(2));
        runNext();
        look.answer();
        look.begin(2);
    }

    // Fails on: a limit that is off by one (9.999999999 s answered, or exactly 10 s not answered).
    @Test
    void theLookEndsAtExactlyTenSeconds() {
        look.begin(7);
        now += 10 * SECOND - 1;
        assertEquals(Optional.empty(), look.answer());
        now += 1;
        assertEquals(Optional.of(new Answer(NOT_FOUND, 7)), look.answer());
        assertEquals(Optional.empty(), look.answer());
    }

    // Fails on: a FOUND that arrived before the deadline but is noticed after it (past the deadline is NOT_FOUND).
    @Test
    void pastTheDeadlineAFoundThatHasArrivedCountsNotFound() {
        stream = new Tracked(marked());
        look.begin(7);
        runNext();
        now += 10 * SECOND;
        assertEquals(Optional.of(new Answer(NOT_FOUND, 7)), look.answer());
    }

    // Fails on: a close done inline on the caller's thread, no close handed over, or a close before the try is over;
    // and on a late FOUND of the abandoned look that is answered later.
    @Test
    void onExpiryTheTryEndsFirstTheCloseGoesBesideAndALateFoundIsDropped() {
        stream = new Tracked(marked());
        Answer[] given = new Answer[1];
        boolean[] closedWhenAnswered = new boolean[1];
        int[] queued = new int[1];
        stream.atFirstRead = () -> {
            now += 10 * SECOND;
            given[0] = look.answer().orElseThrow();
            closedWhenAnswered[0] = stream.closed;
            queued[0] = queue.size();
        };
        look.begin(7);
        runNext();
        assertEquals(new Answer(NOT_FOUND, 7), given[0]);
        assertFalse(closedWhenAnswered[0]);
        assertEquals(1, queued[0]);
        runNext();
        assertTrue(stream.closed);
        assertEquals(Optional.empty(), look.answer());
        look.begin(8);
        assertEquals(Optional.empty(), look.answer());
    }

    // Fails on: a second task started while the earlier look's task has not ended; and on looks that never go on.
    @Test
    void atMostOneTaskIsOutstandingAndLooksGoOnWhenItEnds() {
        stream = new Tracked(marked());
        look.begin(1);
        now += 10 * SECOND;
        assertEquals(new Answer(NOT_FOUND, 1), look.answer().orElseThrow());
        look.begin(2);
        assertEquals(1, queue.size());
        assertEquals(Optional.of(new Answer(NOT_FOUND, 2)), look.answer());
        runNext();
        stream = new Tracked(marked(3));
        look.begin(3);
        assertEquals(1, queue.size());
        runNext();
        assertEquals(Optional.of(new Answer(FOUND, 3)), look.answer());
    }

    // Fails on: a Throwable (here StackOverflowError, in the open and in the read) that is not NOT_FOUND, or a
    // stream that stays open after the task.
    @Test
    void anyThrowableIsNotFoundAndTheTaskClosesItsStream() {
        opener = () -> {
            throw new StackOverflowError();
        };
        look.begin(1);
        runNext();
        assertEquals(Optional.of(new Answer(NOT_FOUND, 1)), look.answer());
        stream = new Tracked(marked());
        stream.fault = new StackOverflowError();
        opener = () -> stream;
        look.begin(2);
        runNext();
        assertEquals(Optional.of(new Answer(NOT_FOUND, 2)), look.answer());
        assertTrue(stream.closed);
    }

    // Fails on: a RejectedExecutionException that reaches begin, a refused look that is awaited for 10 s, or a
    // stuck "task outstanding" that stops every later look.
    @Test
    void aRefusingExecutorIsNotFoundAndLaterLooksGoOn() {
        refusing = true;
        look.begin(1);
        assertEquals(Optional.of(new Answer(NOT_FOUND, 1)), look.answer());
        refusing = false;
        stream = new Tracked(marked(2));
        look.begin(2);
        runNext();
        assertEquals(Optional.of(new Answer(FOUND, 2)), look.answer());
    }

    // Fails on: an executor that can start no thread (an OutOfMemoryError) reaching begin or stopping later looks.
    @Test
    void anExecutorThatCannotStartAThreadIsNotFoundAndLaterLooksGoOn() {
        cannotStart = new OutOfMemoryError("unable to create native thread");
        look.begin(1);
        assertEquals(Optional.of(new Answer(NOT_FOUND, 1)), look.answer());
        cannotStart = null;
        stream = new Tracked(marked(2));
        look.begin(2);
        runNext();
        assertEquals(Optional.of(new Answer(FOUND, 2)), look.answer());
    }

    // Fails on: another try's mark in the file taken for this one's.
    @Test
    void theMarkOfAnotherTryIsNotFound() {
        stream = new Tracked(marked(7));
        look.begin(3);
        runNext();
        assertEquals(Optional.of(new Answer(NOT_FOUND, 3)), look.answer());
    }

    // Fails on: the clock asked before the result is read: a FOUND given between the two, past the limit, would count.
    @Test
    void aFoundGivenPastTheDeadlineWhileTheAnswerIsAskedDoesNotCount() {
        stream = new Tracked(marked());
        look.begin(7);
        now += 10 * SECOND - 1;
        long justBefore = now;
        clock = () -> {
            clock = () -> now;
            now += 2;
            runNext();
            return justBefore;
        };
        assertEquals(Optional.empty(), look.answer());
        assertEquals(Optional.of(new Answer(NOT_FOUND, 7)), look.answer());
    }

    // Fails on: a task that starts after the stop and leaves its stream open, or stops later looks.
    @Test
    void aStopBeforeTheTaskStartsClosesTheStreamAndLaterLooksGoOn() {
        Tracked first = new Tracked(marked());
        stream = first;
        look.begin(7);
        look.stop();
        runNext();
        assertTrue(first.closed);
        assertEquals(Optional.empty(), look.answer());
        stream = new Tracked(marked(8));
        look.begin(8);
        runNext();
        assertEquals(Optional.of(new Answer(FOUND, 8)), look.answer());
    }

    // Fails on: a refused close task that reaches the caller of answer().
    @Test
    void aRefusedCloseDoesNotReachTheCaller() {
        stream = new Tracked(marked());
        Throwable[] reached = new Throwable[1];
        Answer[] given = new Answer[1];
        stream.atFirstRead = () -> {
            refusing = true;
            now += 10 * SECOND;
            try {
                given[0] = look.answer().orElseThrow();
            } catch (RuntimeException caught) {
                reached[0] = caught;
            }
        };
        look.begin(7);
        runNext();
        assertEquals(null, reached[0]);
        assertEquals(new Answer(NOT_FOUND, 7), given[0]);
    }

    // Fails on: a stop that leaves the look awaited, answers it, closes inline, or lets its late FOUND be answered.
    @Test
    void stopEndsTheLookWithoutAnswerAndClosesBeside() {
        stream = new Tracked(marked());
        boolean[] closedAtStop = new boolean[1];
        int[] queued = new int[1];
        stream.atFirstRead = () -> {
            look.stop();
            closedAtStop[0] = stream.closed;
            queued[0] = queue.size();
        };
        look.begin(7);
        runNext();
        assertFalse(closedAtStop[0]);
        assertEquals(1, queued[0]);
        runNext();
        assertEquals(Optional.empty(), look.answer());
        look.begin(8);
    }
}
