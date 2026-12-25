package dev.hallonia.spike.core.loop;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.ClosedChannelException;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.stream.Stream;

/**
 * The decision log's day files (loop contract, section 5; the Epic 0 design, S0.2.5): each line the core made, turned
 * into one JSON line by the writer that writes the tools' answers, so a snapshot in the log has the form the AI was
 * given, and appended to {@code decision-log/<yyyy-mm-dd>.jsonl} for the UTC day of its {@code t}. One writer for each
 * loop; a line is whole in the file or absent, and is in the file when this returns. The folder is made with the first
 * line, so a server where no line is made has none. Only {@code java.nio} and the core's JSON writer: the game passes
 * in the folder its plugin keeps data in.
 */
public final class DecisionLogFile {
    /** Opens a day's file for appending; a test may stand in its own. */
    @FunctionalInterface
    interface Opener {
        FileChannel open(Path file) throws IOException;
    }

    /** Lists the folder's entries; a test may stand in its own. */
    @FunctionalInterface
    interface Lister {
        Stream<Path> list(Path folder) throws IOException;
    }

    private static final byte NEW_LINE = '\n';

    private final Path folder;
    private final JsonWriter json;
    private final Consumer<String> warn;
    private final Opener opener;
    private final Lister lister;
    private FileChannel open;
    private String openName;
    private boolean stopped;
    private boolean warnedSinceLastWrite;

    DecisionLogFile(Path folder, JsonWriter json, Consumer<String> warn, Opener opener, Lister lister) {
        this.folder = folder;
        this.json = json;
        this.warn = warn;
        this.opener = opener;
        this.lister = lister;
    }

    /**
     * The writer for the decision log in this data folder, with its own warnings. Each loop has its own: nothing is
     * kept between loops.
     */
    public static DecisionLogFile in(Path dataFolder, JsonWriter json, Consumer<String> warn) {
        return new DecisionLogFile(dataFolder.resolve(LogKeeping.FOLDER).toAbsolutePath().normalize(), json, warn,
                file -> FileChannel.open(file, StandardOpenOption.CREATE, StandardOpenOption.APPEND), Files::list);
    }

    public Path folder() {
        return folder;
    }

    /**
     * Appends the line to its day's file. A line that cannot be written whole is not in the file: the file is cut back
     * to its length before it. The first such line since the last one written warns, once; the next line tries again.
     * After {@link #close}, a late line is still written, and its file let go at once. A thread that is interrupted
     * when it calls has its interrupt status held aside for the append, so the interrupt cannot close the channel
     * (java.nio.channels.InterruptibleChannel), and set again after.
     */
    public synchronized void append(LogLine line) {
        boolean interrupted = Thread.interrupted();
        try {
            appendWithoutInterruptStatus(line);
        } finally {
            if (interrupted) {
                Thread.currentThread().interrupt();
            }
        }
    }

    private void appendWithoutInterruptStatus(LogLine line) {
        String name = LogKeeping.fileName(line.t());
        try {
            byte[] bytes = (json.write(line.toMap()) + "\n").getBytes(StandardCharsets.UTF_8);
            FileChannel channel = channelFor(name);
            long before = channel.size();
            try {
                ByteBuffer buffer = ByteBuffer.wrap(bytes);
                while (buffer.hasRemaining()) {
                    channel.write(buffer);
                }
            } catch (IOException | RuntimeException partly) {
                try {
                    cutBack(channel, folder.resolve(name), before);
                } catch (IOException | RuntimeException cutFailed) {
                    partly.addSuppressed(cutFailed);
                }
                throw partly;
            }
            warnedSinceLastWrite = false;
        } catch (IOException | RuntimeException failed) {
            if (!warnedSinceLastWrite) {
                warn.accept(LoopLines.decisionLogLineNotWritten(line.kind().wire(), name, causeOf(failed)));
                warnedSinceLastWrite = true;
            }
            letGo();
            return;
        }
        if (stopped) {
            letGo();
        }
    }

    /**
     * Deletes the day files older than {@code logDays} days ({@link LogKeeping#toDelete}), and nothing else in the
     * folder; with no folder yet, none is made. Never throws: a folder or file it cannot read or delete is left as it
     * is, with a warning. Returns the names deleted.
     *
     * @param today the UTC date as the loop starts, from the one interface's clock
     */
    public synchronized List<String> deleteOlderThan(LocalDate today, int logDays) {
        List<String> deleted = new ArrayList<>();
        try {
            if (!Files.isDirectory(folder)) {
                return List.of();
            }
            List<String> names = new ArrayList<>();
            try (Stream<Path> files = lister.list(folder)) {
                files.filter(Files::isRegularFile).forEach(file -> names.add(file.getFileName().toString()));
            }
            for (String name : LogKeeping.toDelete(names, today, logDays)) {
                try {
                    Files.deleteIfExists(folder.resolve(name));
                    deleted.add(name);
                } catch (IOException | RuntimeException kept) {
                    warn.accept(LoopLines.decisionLogNotKept(name, String.valueOf(kept)));
                }
            }
        } catch (IOException | RuntimeException unreadable) {
            warn.accept(LoopLines.decisionLogNotKept(String.valueOf(folder.getFileName()), String.valueOf(unreadable)));
        }
        return deleted;
    }

    /** The loop stops: the day's file is let go, and a line that comes later lets its file go at once. */
    public synchronized void close() {
        stopped = true;
        letGo();
    }

    /** True while a day's file is held open. For the tests. */
    synchronized boolean holdsAFileOpen() {
        return open != null;
    }

    /**
     * Cuts the file back to its length before a line that was not written whole. An interrupt during the write closes
     * the channel (java.nio.channels.InterruptibleChannel: the channel is closed, the thread's interrupt status set),
     * so then the cut is made through a channel opened for it. Its own I/O would be stopped by that same interrupt
     * status, so the status is held aside meanwhile and set again after.
     */
    private void cutBack(FileChannel channel, Path file, long before) throws IOException {
        try {
            channel.truncate(before);
        } catch (ClosedChannelException closed) {
            boolean interrupted = Thread.interrupted();
            try (FileChannel usable = opener.open(file)) {
                usable.truncate(before);
            } finally {
                if (interrupted) {
                    Thread.currentThread().interrupt();
                }
            }
        }
    }

    /** The failure, then each failure suppressed under it (a cut-back that failed too), so none is lost. */
    private static String causeOf(Throwable failed) {
        StringBuilder cause = new StringBuilder(String.valueOf(failed));
        for (Throwable also : failed.getSuppressed()) {
            cause.append("; then ").append(also);
        }
        return cause.toString();
    }

    private void letGo() {
        if (open != null) {
            try {
                open.close();
            } catch (IOException ignored) {
                // Nothing is buffered here: every line was in the file when it was appended.
            }
        }
        open = null;
        openName = null;
    }

    /**
     * The day's file, open for appending. A file that does not end in a new line (a line torn by a crash) is given one
     * first, so the torn line stays one bad line and the next is whole.
     */
    private FileChannel channelFor(String name) throws IOException {
        if (open != null && name.equals(openName) && open.isOpen()) {
            return open;
        }
        letGo();
        Files.createDirectories(folder);
        Path file = folder.resolve(name);
        FileChannel channel = opener.open(file);
        try {
            long size = channel.size();
            if (size > 0 && lastByte(file, size) != NEW_LINE) {
                ByteBuffer newLine = ByteBuffer.wrap(new byte[] {NEW_LINE});
                while (newLine.hasRemaining()) {
                    channel.write(newLine);
                }
            }
        } catch (IOException | RuntimeException failed) {
            channel.close();
            throw failed;
        }
        open = channel;
        openName = name;
        return open;
    }

    private static byte lastByte(Path file, long size) throws IOException {
        try (FileChannel reader = FileChannel.open(file, StandardOpenOption.READ)) {
            ByteBuffer last = ByteBuffer.allocate(1);
            reader.read(last, size - 1);
            return last.get(0);
        }
    }
}
