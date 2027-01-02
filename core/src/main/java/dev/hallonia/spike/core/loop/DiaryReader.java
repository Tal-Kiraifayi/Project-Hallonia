package dev.hallonia.spike.core.loop;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Stream;

/**
 * Reads one companion's lines of the decision log from the newest back (the Book of Life's design, section 3), so that
 * the newest entries are found without reading whole files. It holds one block and one line of a file at a time. Slow
 * on a long log: never call it on the server's main thread. Each companion's first day is looked up once and
 * remembered, and nothing older is read for them: day files are deleted at the server's start only. That look reads a
 * past day's file once at most for each companion; every read of the newest lines ends at {@link #MOST_BYTES}.
 */
public final class DiaryReader {
    static final int BLOCK = 64 * 1024;
    /** A longer line is passed over, so that a broken file can't fill the memory; the log's own are far shorter. */
    static final int LONGEST_LINE = 256 * 1024;
    /** So much is read back at most for the newest lines, over all files (Proposed, LIM-37): under a second's work. */
    public static final long MOST_BYTES = 64L * 1024 * 1024;

    private final Path folder;
    private final Function<String, Object> json;
    private final long mostBytes;
    private final Map<String, LocalDate> firstDays = new ConcurrentHashMap<>();
    /** The newest past day up to which no file names this companion. */
    private final Map<String, LocalDate> notNamedUpTo = new ConcurrentHashMap<>();

    /**
     * @param lines the newest first
     * @param cutOff the read ended at its bound: there may be older ones
     */
    public record Found(List<Map<String, Object>> lines, boolean cutOff) {
    }

    /** What one read may still read; {@code refused} once it asked for more. */
    private static final class Allowance {
        private long left;
        private boolean refused;

        Allowance(long bytes) {
            this.left = bytes;
        }

        /** The next block's length, at most {@code wanted}; 0 if nothing is left. */
        int take(long wanted) {
            int length = (int) Math.min(Math.min(BLOCK, wanted), left);
            left -= length;
            refused |= length == 0;
            return length;
        }
    }

    /**
     * @param folder the log's own ({@link DecisionLogFile#folder}); it may not be there yet
     * @param json reads one line's text; throws for text that is no JSON, such as a line cut off, which is passed over
     */
    public DiaryReader(Path folder, Function<String, Object> json) {
        this(folder, json, MOST_BYTES);
    }

    DiaryReader(Path folder, Function<String, Object> json, long mostBytes) {
        this.folder = folder;
        this.json = json;
        this.mostBytes = mostBytes;
    }

    /**
     * The newest lines of this companion that are wanted, the newest first. {@code enough} is asked of them after each
     * one found, and ends the reading; so does the bound.
     */
    public Found newest(String companion, Predicate<Map<String, Object>> wanted,
                        Predicate<List<Map<String, Object>>> enough) throws IOException {
        List<Map<String, Object>> found = new ArrayList<>();
        Optional<LocalDate> first = firstDay(companion);
        if (first.isEmpty()) {
            return new Found(found, false);
        }
        Allowance allowance = new Allowance(mostBytes);
        for (Path file : dayFilesNewestFirst()) {
            if (dayOf(file).isBefore(first.get())) {
                break;
            }
            boolean readToItsStart = backwards(file, allowance, text -> {
                Optional<Map<String, Object>> line = text.contains(companion)
                        ? parsed(text).filter(fields -> companion.equals(fields.get("companion"))).filter(wanted)
                        : Optional.empty();
                line.ifPresent(found::add);
                return line.isEmpty() || !enough.test(found);
            });
            if (!readToItsStart) {
                break;
            }
        }
        return new Found(found, allowance.refused);
    }

    /** The day of the oldest file that names this companion; empty if none does. */
    public Optional<LocalDate> firstDay(String companion) throws IOException {
        LocalDate known = firstDays.get(companion);
        if (known != null) {
            return Optional.of(known);
        }
        List<Path> files = dayFilesNewestFirst();
        for (Path file : files.reversed()) {
            LocalDate day = dayOf(file);
            if (!day.isAfter(notNamedUpTo.getOrDefault(companion, LocalDate.MIN))) {
                continue;
            }
            if (!backwards(file, new Allowance(Long.MAX_VALUE), text -> !text.contains(companion))) {
                firstDays.put(companion, day);
                return Optional.of(day);
            }
            if (!file.equals(files.getFirst())) {
                // The newest is still written to.
                notNamedUpTo.put(companion, day);
            }
        }
        return Optional.empty();
    }

    /** Of one of {@link #dayFilesNewestFirst}, which all have a day. */
    private static LocalDate dayOf(Path file) {
        return LogKeeping.dayOf(file.getFileName().toString()).orElseThrow();
    }

    private List<Path> dayFilesNewestFirst() throws IOException {
        if (!Files.isDirectory(folder)) {
            return List.of();
        }
        try (Stream<Path> files = Files.list(folder)) {
            return files.filter(file -> LogKeeping.dayOf(file.getFileName().toString()).isPresent())
                    .sorted(Comparator.reverseOrder()).toList();
        }
    }

    private Optional<Map<String, Object>> parsed(String text) {
        try {
            if (json.apply(text) instanceof Map<?, ?> fields) {
                Map<String, Object> line = new LinkedHashMap<>();
                fields.forEach((name, value) -> line.put(String.valueOf(name), value));
                return Optional.of(line);
            }
        } catch (RuntimeException notWhole) {
            // Passed over, as the class says.
        }
        return Optional.empty();
    }

    /** Hands on the file's lines, the last first, until one is answered false or the allowance ends; then it is false. */
    private static boolean backwards(Path file, Allowance allowance, Predicate<String> goesOn) throws IOException {
        try (FileChannel channel = FileChannel.open(file, StandardOpenOption.READ)) {
            byte[] restOfTheLine = {};
            long at = channel.size();
            while (at > 0) {
                byte[] block = new byte[allowance.take(at)];
                if (block.length == 0) {
                    return false;
                }
                at -= block.length;
                fill(block, channel, at);
                int end = block.length;
                for (int i = end - 1; i >= 0; i--) {
                    if (block[i] == '\n') {
                        if (!goesOn.test(text(joined(block, i + 1, end, restOfTheLine)))) {
                            return false;
                        }
                        restOfTheLine = new byte[0];
                        end = i;
                    }
                }
                restOfTheLine = joined(block, 0, end, restOfTheLine);
            }
            return goesOn.test(text(restOfTheLine));
        }
    }

    private static void fill(byte[] block, FileChannel channel, long at) throws IOException {
        ByteBuffer buffer = ByteBuffer.wrap(block);
        while (buffer.hasRemaining()) {
            if (channel.read(buffer, at + buffer.position()) < 0) {
                throw new IOException("the file became shorter while it was read");
            }
        }
    }

    /** The bytes from {@code start} to {@code end}, then {@code rest}; null for a line too long, and it stays null. */
    private static byte[] joined(byte[] block, int start, int end, byte[] rest) {
        if (rest == null || end - start + rest.length > LONGEST_LINE) {
            return null;
        }
        return ByteBuffer.allocate(end - start + rest.length).put(block, start, end - start).put(rest).array();
    }

    private static String text(byte[] line) {
        return line == null ? "" : new String(line, StandardCharsets.UTF_8);
    }
}
