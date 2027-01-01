package dev.hallonia.spike.core.loop;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.MappedByteBuffer;
import java.nio.channels.ClosedByInterruptException;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.channels.ReadableByteChannel;
import java.nio.channels.WritableByteChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The decision log's day files on disk (loop contract, section 5; the Epic 0 design, S0.2.5), in a temporary folder: a
 * line goes to the file of its UTC day; it is whole in the file or absent; the keeping deletes only the log's own
 * files, by the date rule; a failing write warns once and the next line tries again; a line torn by a crash stays one
 * bad line; nothing is kept between loops; a line after the loop stopped leaves no file open.
 */
class DecisionLogFileTest {
    /** Each line written as its time and kind: enough to tell lines apart, with no JSON library in the core. */
    private static final JsonWriter LINE_TEXT =
            value -> ((Map<?, ?>) value).get("t") + " " + ((Map<?, ?>) value).get("line");

    @TempDir
    Path data;

    private final List<String> warnings = new ArrayList<>();

    private static LogLine line(String t) {
        return DecisionLines.companionMade(Instant.parse(t), "owner-a", DecisionLines.Made.JOINED);
    }

    private Path folder() {
        return data.resolve(LogKeeping.FOLDER);
    }

    private List<String> linesOf(String name) throws IOException {
        return Files.readAllLines(folder().resolve(name), StandardCharsets.UTF_8);
    }

    @Test
    void twoLinesEitherSideOfUtcMidnightLandInTwoFiles() throws IOException {
        DecisionLogFile file = DecisionLogFile.in(data, LINE_TEXT, warnings::add);
        file.append(line("2026-12-08T23:59:59.999Z"));
        file.append(line("2026-12-09T00:00:00.000Z"));
        file.close();
        assertEquals(List.of("2026-12-08T23:59:59.999Z companion_made"), linesOf("2026-12-08.jsonl"));
        assertEquals(List.of("2026-12-09T00:00:00.000Z companion_made"), linesOf("2026-12-09.jsonl"));
        assertEquals(List.of(), warnings);
    }

    @Test
    void noFolderIsMadeUntilTheFirstLine() {
        DecisionLogFile file = DecisionLogFile.in(data, LINE_TEXT, warnings::add);
        assertEquals(List.of(), file.deleteOlderThan(LocalDate.of(2026, 12, 8), 30));
        assertFalse(Files.exists(folder()));
    }

    @Test
    void aLineThatFailsPartWayIsNotInTheFile() throws IOException {
        AtomicInteger bytesBeforeFailing = new AtomicInteger(Integer.MAX_VALUE);
        DecisionLogFile file = new DecisionLogFile(folder(), LINE_TEXT, warnings::add,
                path -> new FailingChannel(realChannel(path), bytesBeforeFailing), Files::list);
        file.append(line("2026-12-08T10:00:00.000Z"));
        bytesBeforeFailing.set(5);
        file.append(line("2026-12-08T10:00:01.000Z"));
        bytesBeforeFailing.set(Integer.MAX_VALUE);
        file.append(line("2026-12-08T10:00:02.000Z"));
        file.close();
        assertEquals(List.of("2026-12-08T10:00:00.000Z companion_made", "2026-12-08T10:00:02.000Z companion_made"),
                linesOf("2026-12-08.jsonl"));
        assertEquals(1, warnings.size());
        assertTrue(warnings.getFirst()
                        .startsWith("HALLONIA|ai-loop|decision log|companion_made line not written to 2026-12-08.jsonl"),
                warnings.getFirst());
    }

    /**
     * An interrupt closes an interruptible channel (java.nio.channels.InterruptibleChannel): a line cut short by one is
     * cut back through a channel that can still be used, and the thread is left interrupted.
     */
    @Test
    void aLineCutShortByAnInterruptIsNotInTheFile_andTheThreadStaysInterrupted() throws IOException {
        AtomicInteger bytesBeforeFailing = new AtomicInteger(Integer.MAX_VALUE);
        DecisionLogFile file = new DecisionLogFile(folder(), LINE_TEXT, warnings::add,
                path -> new InterruptedChannel(realChannel(path), bytesBeforeFailing), Files::list);
        file.append(line("2026-12-08T10:00:00.000Z"));
        String before = Files.readString(folder().resolve("2026-12-08.jsonl"), StandardCharsets.UTF_8);
        bytesBeforeFailing.set(5);
        file.append(line("2026-12-08T10:00:01.000Z"));
        boolean interrupted = Thread.interrupted();
        assertEquals(before, Files.readString(folder().resolve("2026-12-08.jsonl"), StandardCharsets.UTF_8));
        assertTrue(interrupted, "the thread's interrupt was not kept");
        assertEquals(1, warnings.size(), warnings.toString());
        bytesBeforeFailing.set(Integer.MAX_VALUE);
        file.append(line("2026-12-08T10:00:02.000Z"));
        file.close();
        assertEquals(List.of("2026-12-08T10:00:00.000Z companion_made", "2026-12-08T10:00:02.000Z companion_made"),
                linesOf("2026-12-08.jsonl"));
    }

    /**
     * A thread that is interrupted before it appends would have its channel closed by the first channel call: the line
     * is written all the same, and the interrupt status is kept for the caller.
     */
    @Test
    void aLineAppendedByAnAlreadyInterruptedThreadIsInTheFile_andTheThreadStaysInterrupted() throws IOException {
        DecisionLogFile file = DecisionLogFile.in(data, LINE_TEXT, warnings::add);
        Thread.currentThread().interrupt();
        try {
            file.append(line("2026-12-08T10:00:00.000Z"));
            assertTrue(Thread.currentThread().isInterrupted(), "the thread's interrupt was not kept");
        } finally {
            Thread.interrupted();
        }
        file.append(line("2026-12-08T10:00:01.000Z"));
        file.close();
        assertEquals(List.of("2026-12-08T10:00:00.000Z companion_made", "2026-12-08T10:00:01.000Z companion_made"),
                linesOf("2026-12-08.jsonl"));
        assertEquals(List.of(), warnings);
    }

    /** When the cut-back fails after a failed write, the warning names both failures, the write's first. */
    @Test
    void aFailedCutBackAfterAFailedWriteWarnsWithBothFailures() throws IOException {
        AtomicInteger bytesBeforeFailing = new AtomicInteger(5);
        DecisionLogFile file = new DecisionLogFile(folder(), LINE_TEXT, warnings::add,
                path -> new FailingChannel(realChannel(path), bytesBeforeFailing) {
                    @Override
                    public FileChannel truncate(long size) throws IOException {
                        throw new IOException("the cut failed");
                    }
                }, Files::list);
        file.append(line("2026-12-08T10:00:00.000Z"));
        file.close();
        assertEquals(1, warnings.size(), warnings.toString());
        String warning = warnings.getFirst();
        assertTrue(warning.contains("no space left after 5 bytes"), warning);
        assertTrue(warning.contains("the cut failed"), warning);
        assertTrue(warning.indexOf("no space left") < warning.indexOf("the cut failed"), warning);
    }

    @Test
    void aFailingWriteWarnsOnceAndTheNextLineTriesAgain() throws IOException {
        AtomicInteger opensToFail = new AtomicInteger(3);
        DecisionLogFile file = new DecisionLogFile(folder(), LINE_TEXT, warnings::add, path -> {
            if (opensToFail.getAndDecrement() > 0) {
                throw new IOException("the disk is full");
            }
            return realChannel(path);
        }, Files::list);
        file.append(line("2026-12-08T10:00:00.000Z"));
        file.append(line("2026-12-08T10:00:01.000Z"));
        file.append(line("2026-12-08T10:00:02.000Z"));
        assertEquals(1, warnings.size(), "three failing lines in a row warn once: " + warnings);
        file.append(line("2026-12-08T10:00:03.000Z"));
        assertEquals(List.of("2026-12-08T10:00:03.000Z companion_made"), linesOf("2026-12-08.jsonl"));
        opensToFail.set(1);
        file.close();
        file.append(line("2026-12-08T10:00:04.000Z"));
        assertEquals(2, warnings.size(), "a failure after a line was written warns again");
    }

    @Test
    void eachLoopsWriterWarnsItsOwnWarner() {
        List<String> other = new ArrayList<>();
        DecisionLogFile first = DecisionLogFile.in(data, LINE_TEXT, warnings::add);
        DecisionLogFile second = DecisionLogFile.in(data, value -> {
            throw new IllegalStateException("cannot write");
        }, other::add);
        second.append(line("2026-12-08T10:00:00.000Z"));
        first.close();
        assertEquals(List.of(), warnings);
        assertEquals(1, other.size());
    }

    @Test
    void aFileTornByACrashGetsANewLineSoTheNextLineIsWhole() throws IOException {
        Files.createDirectories(folder());
        Files.writeString(folder().resolve("2026-12-08.jsonl"), "earlier line\n{\"t\":\"2026-12-08T09:59:",
                StandardCharsets.UTF_8);
        DecisionLogFile file = DecisionLogFile.in(data, LINE_TEXT, warnings::add);
        file.append(line("2026-12-08T10:00:00.000Z"));
        file.close();
        assertEquals(List.of("earlier line", "{\"t\":\"2026-12-08T09:59:", "2026-12-08T10:00:00.000Z companion_made"),
                linesOf("2026-12-08.jsonl"));
    }

    @Test
    void aFileThatEndsInANewLineGetsNoEmptyLine() throws IOException {
        Files.createDirectories(folder());
        Files.writeString(folder().resolve("2026-12-08.jsonl"), "earlier line\n", StandardCharsets.UTF_8);
        DecisionLogFile file = DecisionLogFile.in(data, LINE_TEXT, warnings::add);
        file.append(line("2026-12-08T10:00:00.000Z"));
        file.close();
        assertEquals(List.of("earlier line", "2026-12-08T10:00:00.000Z companion_made"), linesOf("2026-12-08.jsonl"));
    }

    @Test
    void aLineAfterTheLoopStoppedIsWrittenAndLeavesNoFileOpen() throws IOException {
        DecisionLogFile file = DecisionLogFile.in(data, LINE_TEXT, warnings::add);
        file.append(line("2026-12-08T10:00:00.000Z"));
        assertTrue(file.holdsAFileOpen());
        file.close();
        assertFalse(file.holdsAFileOpen());
        file.append(line("2026-12-08T10:00:01.000Z"));
        assertFalse(file.holdsAFileOpen(), "a late line left its file open");
        assertEquals(2, linesOf("2026-12-08.jsonl").size());
    }

    @Test
    void theKeepingDeletesOnlyTheLogsOwnFilesByTheDateRule() throws IOException {
        Files.createDirectories(folder());
        for (String name : List.of("2026-11-07.jsonl", "2026-11-08.jsonl", "2026-12-08.jsonl", "notes.txt",
                "2026-01-01.jsonl.bak", "2026-02-30.jsonl")) {
            Files.writeString(folder().resolve(name), "x\n", StandardCharsets.UTF_8);
        }
        Files.createDirectory(folder().resolve("2026-01-02.jsonl"));
        DecisionLogFile file = DecisionLogFile.in(data, LINE_TEXT, warnings::add);
        assertEquals(List.of("2026-11-07.jsonl"), file.deleteOlderThan(LocalDate.of(2026, 12, 8), 30));
        try (var left = Files.list(folder())) {
            assertEquals(List.of("2026-01-01.jsonl.bak", "2026-01-02.jsonl", "2026-02-30.jsonl", "2026-11-08.jsonl",
                    "2026-12-08.jsonl", "notes.txt"),
                    left.map(path -> path.getFileName().toString()).sorted().toList());
        }
        assertEquals(List.of(), file.deleteOlderThan(LocalDate.of(2026, 12, 8), 0));
    }

    @Test
    void aListingThatThrowsAnUncheckedExceptionLeavesTheFolderWithAWarningAndThrowsNothing() throws IOException {
        Files.createDirectories(folder());
        Files.writeString(folder().resolve("2000-01-01.jsonl"), "x\n", StandardCharsets.UTF_8);
        DecisionLogFile file = new DecisionLogFile(folder(), LINE_TEXT, warnings::add, DecisionLogFileTest::realChannel,
                listed -> {
                    throw new UncheckedIOException(new IOException("the folder went"));
                });
        assertEquals(List.of(), file.deleteOlderThan(LocalDate.of(2026, 12, 8), 30));
        assertTrue(Files.exists(folder().resolve("2000-01-01.jsonl")));
        assertEquals(1, warnings.size(), warnings.toString());
    }

    /**
     * LogKeeping.java:39: "With 0, none: every file is kept." DecisionLogFile.java:123: it deletes "the day files older
     * than {@code logDays} days". With 0 days nothing goes and the files keep their content; with 30 days both files,
     * dated more than 60 days before, go. Catches deleting although an empty list is returned, and stopping after the
     * first file.
     */
    @Test
    void zeroDaysKeepsEveryDayFileAndThirtyDaysRemovesBothOldOnes() throws IOException {
        Files.createDirectories(folder());
        Files.writeString(folder().resolve("2026-01-05.jsonl"), "first toy line\n", StandardCharsets.UTF_8);
        Files.writeString(folder().resolve("2026-02-10.jsonl"), "second toy line\n", StandardCharsets.UTF_8);
        DecisionLogFile file = DecisionLogFile.in(data, LINE_TEXT, warnings::add);
        assertEquals(List.of(), file.deleteOlderThan(LocalDate.of(2026, 12, 8), 0));
        assertEquals(List.of("first toy line"), linesOf("2026-01-05.jsonl"));
        assertEquals(List.of("second toy line"), linesOf("2026-02-10.jsonl"));
        List<String> deleted = file.deleteOlderThan(LocalDate.of(2026, 12, 8), 30);
        assertEquals(List.of("2026-01-05.jsonl", "2026-02-10.jsonl"), deleted.stream().sorted().toList());
        assertFalse(Files.exists(folder().resolve("2026-01-05.jsonl")));
        assertFalse(Files.exists(folder().resolve("2026-02-10.jsonl")));
        assertEquals(List.of(), warnings);
    }

    /**
     * DecisionLogFile.java:124-125: "Never throws: a folder or file it cannot read or delete is left as it is, with a
     * warning." A listing that gives one old day file and then fails part-way deletes nothing: no exception escapes,
     * the file keeps its content, the result is empty and a warning is given. Catches deleting before the listing has
     * succeeded.
     */
    @Test
    void aListingThatFailsAfterItsFirstFileDeletesNothingAndWarns() throws IOException {
        Files.createDirectories(folder());
        Path old = folder().resolve("2000-01-01.jsonl");
        Files.writeString(old, "toy line\n", StandardCharsets.UTF_8);
        Path never = folder().resolve("2000-01-02.jsonl");
        DecisionLogFile file = new DecisionLogFile(folder(), LINE_TEXT, warnings::add, DecisionLogFileTest::realChannel,
                listed -> Stream.of(old, never).map(path -> {
                    if (path.equals(never)) {
                        throw new UncheckedIOException(new IOException("the listing broke"));
                    }
                    return path;
                }));
        assertEquals(List.of(), file.deleteOlderThan(LocalDate.of(2026, 12, 8), 30));
        assertEquals(List.of("toy line"), linesOf("2000-01-01.jsonl"));
        assertEquals(1, warnings.size(), warnings.toString());
    }

    private static FileChannel realChannel(Path path) throws IOException {
        return FileChannel.open(path, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
    }

    /**
     * A file channel that writes only so many bytes of a write and is then interrupted, as a thread interrupted in the
     * middle of a write is: the channel is closed, the thread's interrupt status set, and
     * {@link ClosedByInterruptException} thrown (java.nio.channels.InterruptibleChannel).
     */
    private static final class InterruptedChannel extends FailingChannel {
        InterruptedChannel(FileChannel real, AtomicInteger bytesBeforeFailing) {
            super(real, bytesBeforeFailing);
        }

        @Override
        IOException failure(int allowed) throws IOException {
            close();
            Thread.currentThread().interrupt();
            return new ClosedByInterruptException();
        }
    }

    /** A file channel that writes only so many bytes of a write, then fails, as a disk that fills does. */
    private static class FailingChannel extends FileChannel {
        private final FileChannel real;
        private final AtomicInteger bytesBeforeFailing;

        FailingChannel(FileChannel real, AtomicInteger bytesBeforeFailing) {
            this.real = real;
            this.bytesBeforeFailing = bytesBeforeFailing;
        }

        @Override
        public int write(ByteBuffer source) throws IOException {
            int allowed = bytesBeforeFailing.get();
            if (source.remaining() <= allowed) {
                return real.write(source);
            }
            ByteBuffer part = source.slice().limit(allowed);
            real.write(part);
            source.position(source.position() + allowed);
            throw failure(allowed);
        }

        /** What the write fails with once its allowed bytes are written. */
        IOException failure(int allowed) throws IOException {
            return new IOException("no space left after " + allowed + " bytes");
        }

        @Override
        public int read(ByteBuffer destination) throws IOException {
            return real.read(destination);
        }

        @Override
        public long read(ByteBuffer[] destinations, int offset, int length) throws IOException {
            return real.read(destinations, offset, length);
        }

        @Override
        public long write(ByteBuffer[] sources, int offset, int length) throws IOException {
            return real.write(sources, offset, length);
        }

        @Override
        public long position() throws IOException {
            return real.position();
        }

        @Override
        public FileChannel position(long newPosition) throws IOException {
            real.position(newPosition);
            return this;
        }

        @Override
        public long size() throws IOException {
            return real.size();
        }

        @Override
        public FileChannel truncate(long size) throws IOException {
            real.truncate(size);
            return this;
        }

        @Override
        public void force(boolean metaData) throws IOException {
            real.force(metaData);
        }

        @Override
        public long transferTo(long position, long count, WritableByteChannel target) throws IOException {
            return real.transferTo(position, count, target);
        }

        @Override
        public long transferFrom(ReadableByteChannel source, long position, long count) throws IOException {
            return real.transferFrom(source, position, count);
        }

        @Override
        public int read(ByteBuffer destination, long position) throws IOException {
            return real.read(destination, position);
        }

        @Override
        public int write(ByteBuffer source, long position) throws IOException {
            return real.write(source, position);
        }

        @Override
        public MappedByteBuffer map(MapMode mode, long position, long size) throws IOException {
            return real.map(mode, position, size);
        }

        @Override
        public FileLock lock(long position, long size, boolean shared) throws IOException {
            return real.lock(position, size, shared);
        }

        @Override
        public FileLock tryLock(long position, long size, boolean shared) throws IOException {
            return real.tryLock(position, size, shared);
        }

        @Override
        protected void implCloseChannel() throws IOException {
            real.close();
        }
    }
}
