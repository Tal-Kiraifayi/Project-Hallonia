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
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Stream;

/**
 * Reads one companion's lines of the decision log from the newest back (the Book of Life's design, section 3), so that
 * the newest entries are found without reading whole files. It holds one block and one line of a file at a time. Slow
 * on a long log: never call it on the server's main thread. Each companion's first day is remembered, and nothing older
 * is read for them: day files are deleted at the server's start only. One look from the oldest file on finds the first
 * days of all companions, and reads a past day's file once at most; every read of the newest lines ends at
 * {@link #MOST_BYTES}.
 */
public final class DiaryReader {
    static final int BLOCK = 64 * 1024;
    /**
     * As the log's writer puts it, in every line before anything a person wrote ({@link LogLine#toMap}); within a text it
     * can't come, as its quotes are escaped there. So no line is parsed for a first day.
     */
    private static final String COMPANION_KEY = "\"companion\":";
    /** A longer line is passed over, so that a broken file can't fill the memory; the log's own are far shorter. */
    static final int LONGEST_LINE = 256 * 1024;
    /** So much is read back at most for the newest lines, over all files (Proposed, LIM-37): under a second's work. */
    public static final long MOST_BYTES = 64L * 1024 * 1024;

    private final Path folder;
    private final Function<String, Object> json;
    private final long mostBytes;
    /** Of every companion met in the files looked through so far. */
    private final Map<String, LocalDate> firstDays = new HashMap<>();
    /** The newest past day whose file, with all older ones, was looked through for first days. */
    private LocalDate lookedThroughUpTo = LocalDate.MIN;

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

    /** The day of the oldest file with a line of this companion's; empty if there is none. */
    public synchronized Optional<LocalDate> firstDay(String companion) throws IOException {
        if (!firstDays.containsKey(companion)) {
            lookForFirstDaysUntilMet(companion);
        }
        return Optional.ofNullable(firstDays.get(companion));
    }

    /** Goes on where the last look ended. Each file is read whole, for the first days of all it names. */
    private void lookForFirstDaysUntilMet(String companion) throws IOException {
        List<Path> files = dayFilesNewestFirst();
        for (Path file : files.reversed()) {
            LocalDate day = dayOf(file);
            if (!day.isAfter(lookedThroughUpTo)) {
                continue;
            }
            backwards(file, new Allowance(Long.MAX_VALUE), text -> {
                companionOf(text).ifPresent(met -> firstDays.putIfAbsent(met, day));
                return true;
            });
            if (!file.equals(files.getFirst())) {
                // The newest is still written to.
                lookedThroughUpTo = day;
            }
            if (firstDays.containsKey(companion)) {
                return;
            }
        }
    }

    /**
     * Whose line this is, without reading the rest of it; empty for a line about nobody. Only the first
     * {@code "companion":} of the line counts, and only with a quote right after it: a line with {@code null} there
     * is about nobody, whatever an AI wrote later in its own words.
     */
    private static Optional<String> companionOf(String text) {
        int field = text.indexOf(COMPANION_KEY);
        int start = field + COMPANION_KEY.length();
        if (field < 0 || start >= text.length() || text.charAt(start) != '"') {
            return Optional.empty();
        }
        int end = text.indexOf('"', start + 1);
        return end < 0 ? Optional.empty() : Optional.of(text.substring(start + 1, end));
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
