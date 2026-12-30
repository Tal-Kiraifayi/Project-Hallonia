package dev.hallonia.spike.core;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;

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
 * has its own name): it stays there until somebody removes it. After a power loss the last change can be lost, as
 * with the game's own operator file: the folder's entry for the move is not forced to the disk.
 *
 * <p>One record serves one server over one data folder. Two servers or two demos sharing a folder are not supported:
 * each would take back the rights the other gave.
 */
public final class KeptIdsFile implements KeptIds {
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
