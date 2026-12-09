package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.loop.JsonWriter;
import dev.hallonia.spike.core.loop.LogKeeping;
import dev.hallonia.spike.core.loop.LogLine;
import dev.hallonia.spike.core.loop.LoopLines;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.stream.Stream;

/**
 * The decision log's day files (loop contract, section 5; the Epic 0 design, S0.2.5): each line the core made, turned
 * into one JSON line by the code that writes the tools' answers, so a snapshot in the log has the form the AI was
 * given, and appended to {@code decision-log/<yyyy-mm-dd>.jsonl} for the UTC day of its {@code t}. One writer for a
 * folder, however many loops a server starts (the checks start several); a line is whole in the file or absent, and is
 * in the file when this returns. The folder is made with the first line, so a server where no line is made has none.
 *
 * @platform.paper ai-loop-decision-log: The day files are in the plugin's data folder (JavaPlugin#getDataFolder), in
 *     the server folder the repository ignores. Each line is one FileChannel write in append mode, with no buffer
 *     between it and the file; a write that fails part way is cut back to the file's length before it. Tested headless
 *     (decision_log_request_answered_by_an_order, decision_log_loop_off_makes_no_folder).
 */
final class DecisionLogFile {
    private static final Map<Path, DecisionLogFile> BY_FOLDER = new ConcurrentHashMap<>();

    private final Path folder;
    private final JsonWriter json;
    private final Consumer<String> warn;
    private FileChannel open;
    private String openName;

    private DecisionLogFile(Path folder, JsonWriter json, Consumer<String> warn) {
        this.folder = folder;
        this.json = json;
        this.warn = warn;
    }

    /** The one writer for the decision log in this data folder. */
    static DecisionLogFile in(Path dataFolder, JsonWriter json, Consumer<String> warn) {
        return BY_FOLDER.computeIfAbsent(dataFolder.resolve(LogKeeping.FOLDER).toAbsolutePath().normalize(),
                folder -> new DecisionLogFile(folder, json, warn));
    }

    Path folder() {
        return folder;
    }

    /**
     * Appends the line to its day's file. A line that cannot be written whole is not in the file, and a warning says
     * so.
     */
    synchronized void append(LogLine line) {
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
            } catch (IOException partly) {
                channel.truncate(before);
                throw partly;
            }
        } catch (IOException | RuntimeException failed) {
            warn.accept(LoopLines.decisionLogLineNotWritten(line.kind().wire(), name, String.valueOf(failed)));
            close();
        }
    }

    /**
     * Deletes the day files older than {@code logDays} days ({@link LogKeeping#toDelete}), and nothing else in the
     * folder; with no folder yet, none is made. Returns the names deleted.
     *
     * @param today the UTC date as the loop starts, from the one interface's clock
     */
    synchronized List<String> deleteOlderThan(LocalDate today, int logDays) {
        if (!Files.isDirectory(folder)) {
            return List.of();
        }
        List<String> names = new ArrayList<>();
        try (Stream<Path> files = Files.list(folder)) {
            files.filter(Files::isRegularFile).forEach(file -> names.add(file.getFileName().toString()));
        } catch (IOException unreadable) {
            warn.accept(LoopLines.decisionLogNotKept(folder.getFileName().toString(), String.valueOf(unreadable)));
            return List.of();
        }
        List<String> deleted = new ArrayList<>();
        for (String name : LogKeeping.toDelete(names, today, logDays)) {
            try {
                Files.deleteIfExists(folder.resolve(name));
                deleted.add(name);
            } catch (IOException kept) {
                warn.accept(LoopLines.decisionLogNotKept(name, String.valueOf(kept)));
            }
        }
        return deleted;
    }

    /** Lets the day's file go; the next line opens it again. */
    synchronized void close() {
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

    private FileChannel channelFor(String name) throws IOException {
        if (open != null && name.equals(openName) && open.isOpen()) {
            return open;
        }
        close();
        Files.createDirectories(folder);
        open = FileChannel.open(folder.resolve(name), StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        openName = name;
        return open;
    }
}
