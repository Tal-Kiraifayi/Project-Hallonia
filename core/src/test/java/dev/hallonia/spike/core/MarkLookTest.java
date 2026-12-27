package dev.hallonia.spike.core;

import static dev.hallonia.spike.core.NbtBytes.byteArray;
import static dev.hallonia.spike.core.NbtBytes.compound;
import static dev.hallonia.spike.core.NbtBytes.gzip;
import static dev.hallonia.spike.core.NbtBytes.intNumber;
import static dev.hallonia.spike.core.NbtBytes.root;
import static dev.hallonia.spike.core.SavedMark.Result.FOUND;
import static dev.hallonia.spike.core.SavedMark.Result.NOT_FOUND;
import static org.junit.jupiter.api.Assertions.assertEquals;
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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** MarkLook with a queue the test runs, a clock the test sets, and the real SavedMark on bytes from NbtBytes. */
class MarkLookTest {
    private static final byte[] RANDOM = {1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16};
    private static final long SECOND = 1_000_000_000L;

    private final Queue<Runnable> queue = new ArrayDeque<>();
    private boolean refusing;
    private Error cannotStart;
    private boolean keepsWhatItRefused;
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
            if (keepsWhatItRefused) {
                queue.add(task);
            }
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
        private int bytesAtOnce = Integer.MAX_VALUE;
        private int reads;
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
            reads++;
            if (fault != null) {
                throw fault;
            }
            return bytes.read(target, offset, Math.min(length, bytesAtOnce));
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

    // Fails on: a read that goes on after the look is over, a stream left open, or a late FOUND that is answered.
    @Test
    void onExpiryTheReadingEndsTheStreamIsClosedAndNothingMoreIsAnswered() {
        stream = new Tracked(marked());
        stream.bytesAtOnce = 1;
        Answer[] given = new Answer[1];
        stream.atFirstRead = () -> {
            now += 10 * SECOND;
            given[0] = look.answer().orElseThrow();
        };
        look.begin(7);
        runNext();
        assertEquals(new Answer(NOT_FOUND, 7), given[0]);
        assertEquals(1, stream.reads);
        assertTrue(stream.closed);
        assertEquals(Optional.empty(), look.answer());
        look.begin(8);
        assertEquals(Optional.empty(), look.answer());
    }

    // Fails on: a file opened for a look that ran out while its task still waited for a thread, whether the server's
    // thread has noticed the end or not.
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void aTaskThatStartsAfterTheDeadlineOpensNothing(boolean noticedBefore) {
        int[] opened = new int[1];
        opener = () -> {
            opened[0]++;
            return stream;
        };
        look.begin(7);
        now += 10 * SECOND;
        if (noticedBefore) {
            assertEquals(Optional.of(new Answer(NOT_FOUND, 7)), look.answer());
        }
        runNext();
        assertEquals(0, opened[0]);
        if (!noticedBefore) {
            assertEquals(Optional.of(new Answer(NOT_FOUND, 7)), look.answer());
        }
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

    // Fails on: a task that a pool kept although it threw: it opens the file, or frees the next look's place.
    @Test
    void aTaskKeptByAPoolThatThrewOpensNothingAndFreesNoOthersPlace() {
        int[] opened = new int[1];
        opener = () -> {
            opened[0]++;
            return stream;
        };
        keepsWhatItRefused = true;
        cannotStart = new OutOfMemoryError("unable to create native thread");
        look.begin(1);
        assertEquals(Optional.of(new Answer(NOT_FOUND, 1)), look.answer());
        cannotStart = null;
        look.begin(2);
        runNext();
        assertEquals(0, opened[0], "the kept task opened the file");
        now += 10 * SECOND;
        assertEquals(Optional.of(new Answer(NOT_FOUND, 2)), look.answer());
        look.begin(3);
        assertEquals(1, queue.size(), "the second look's task still holds the place");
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
        stream.atClose = () -> now += 2;
        clock = () -> {
            clock = () -> now;
            runNext();
            return justBefore;
        };
        assertEquals(Optional.empty(), look.answer());
        assertEquals(Optional.of(new Answer(NOT_FOUND, 7)), look.answer());
    }

    // Fails on: a stop before the task starts that keeps later looks from going on.
    @Test
    void aStopBeforeTheTaskStartsLeavesLaterLooksGoingOn() {
        look.begin(7);
        look.stop();
        runNext();
        assertEquals(Optional.empty(), look.answer());
        stream = new Tracked(marked(8));
        look.begin(8);
        runNext();
        assertEquals(Optional.of(new Answer(FOUND, 8)), look.answer());
    }

    // Fails on: a stop that leaves the look awaited, answers it, or lets the reading go on.
    @Test
    void stopEndsTheLookWithoutAnswer() {
        stream = new Tracked(marked());
        stream.bytesAtOnce = 1;
        stream.atFirstRead = look::stop;
        look.begin(7);
        runNext();
        assertEquals(1, stream.reads);
        assertTrue(stream.closed);
        assertEquals(Optional.empty(), look.answer());
        look.begin(8);
    }
}
