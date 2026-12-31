package dev.hallonia.spike.core;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.LinkOption;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * The kept record as one small text file: one player id a line, in the id's standard form, and nothing else. A missing
 * file is an empty record. Blank lines, Windows line ends, a repeated id and a byte-order mark at the file's start (an
 * editor on Windows adds one) are read as nothing more. Anything else that is not an id makes the whole record
 * unreadable, and the file is left as it is for a person to look at.
 *
 * <p>A write goes to a new file of its own beside it, named for the record, a part made up for each write and
 * {@code .next}, is forced to the disk ({@link FileChannel#force}), and then moved over the record in one step
 * ({@link StandardCopyOption#ATOMIC_MOVE}). A process killed in the middle leaves the old record or the new one, never
 * half of one; a {@code .next} file it leaves is never read, and no later write replaces or writes through it (each
 * has its own name). Before a write, a leftover of that exact naming ({@code <record>.<digits>.next}) that is a plain
 * file and has not been changed for {@link #LEFTOVER_AFTER} is removed; any other name, a folder, a link and a younger
 * file (a write of this process or of a server still running) are left alone. After a power loss the last change can
 * be lost, as with the game's own operator file: the folder's entry for the move is not forced to the disk.
 *
 * <p>One record serves one server over one data folder. Two servers or two demos sharing a folder are not supported:
 * each would take back the rights the other gave.
 */
public final class KeptIdsFile implements KeptIds {
    /** A write takes milliseconds; a staging file this much older than now belongs to a process that is gone. */
    static final Duration LEFTOVER_AFTER = Duration.ofMinutes(10);

    private final Path file;

    public KeptIdsFile(Path file) {
        this.file = file;
    }

    @Override
    public Set<UUID> read() throws IOException {
        if (Files.notExists(file)) {
            return Set.of();
        }
        Set<UUID> ids = new LinkedHashSet<>();
        String text = Files.readString(file, StandardCharsets.UTF_8);
        for (String line : withoutByteOrderMark(text).split("\\R")) {
            if (!line.isBlank()) {
                ids.add(id(line.strip()));
            }
        }
        return ids;
    }

    @Override
    public void write(Set<UUID> ids) throws IOException {
        Files.createDirectories(file.toAbsolutePath().getParent());
        removeLeftovers();
        // A staging file of its own: created new, so that a .next that is already there (a leftover of an earlier build, or
        // a hard link to somebody's file, which looks like any file) is left alone and never written through.
        Path next = Files.createTempFile(file.toAbsolutePath().getParent(), file.getFileName() + ".", ".next");
        try {
            stageAndMove(next, ids);
        } catch (IOException | RuntimeException notMoved) {
            Files.deleteIfExists(next);
            throw notMoved;
        }
    }

    /**
     * Best effort, and silent: this class has no log, and a leftover that stays is harmless (it is never read). One that
     * cannot be removed does not stop the others.
     */
    private void removeLeftovers() {
        Pattern own = Pattern.compile(Pattern.quote(file.getFileName() + ".") + "\\d+\\.next");
        Instant old = Instant.now().minus(LEFTOVER_AFTER);
        try (Stream<Path> inFolder = Files.list(file.toAbsolutePath().getParent())) {
            inFolder.filter(candidate -> own.matcher(candidate.getFileName().toString()).matches())
                    .forEach(candidate -> removeIfOldPlainFile(candidate, old));
        } catch (IOException | RuntimeException notListed) {
            // Left for the next write.
        }
    }

    private static void removeIfOldPlainFile(Path candidate, Instant old) {
        try {
            if (isOldPlainFile(candidate, old)) {
                Files.deleteIfExists(candidate);
            }
        } catch (IOException | RuntimeException stays) {
            // Left for the next write.
        }
    }

    private static boolean isOldPlainFile(Path candidate, Instant old) throws IOException {
        BasicFileAttributes seen =
                Files.readAttributes(candidate, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
        return seen.isRegularFile() && seen.lastModifiedTime().toInstant().isBefore(old);
    }

    private void stageAndMove(Path next, Set<UUID> ids) throws IOException {
        StringBuilder text = new StringBuilder();
        ids.forEach(id -> text.append(id).append('\n'));
        try (FileChannel channel = FileChannel.open(next, StandardOpenOption.WRITE)) {
            ByteBuffer bytes = ByteBuffer.wrap(text.toString().getBytes(StandardCharsets.UTF_8));
            while (bytes.hasRemaining()) {
                channel.write(bytes);
            }
            channel.force(true);
        }
        Files.move(next, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
    }

    /** U+FEFF at the very start is a byte-order mark; anywhere else it is a character, and no id holds it. */
    private static String withoutByteOrderMark(String text) {
        return text.startsWith("\uFEFF") ? text.substring(1) : text;
    }

    /** {@link UUID#fromString} also takes short forms such as 1-2-3-4-5; only the standard form is an id here. */
    private static UUID id(String line) throws IOException {
        try {
            UUID id = UUID.fromString(line);
            if (id.toString().equalsIgnoreCase(line)) {
                return id;
            }
        } catch (IllegalArgumentException notAnId) {
            throw new IOException("a line of the record is not a player id", notAnId);
        }
        throw new IOException("a line of the record is not a player id in its standard form");
    }
}
