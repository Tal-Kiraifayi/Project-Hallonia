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
 * file is an empty record. A line that is not an id makes the whole record unreadable, and the file is left as it is
 * for a person to look at.
 *
 * <p>A write goes to a file beside it, is forced to the disk ({@link FileChannel#force}), and then moved over the
 * record in one step ({@link StandardCopyOption#ATOMIC_MOVE}), so that a stop in the middle leaves the old record or
 * the new one, never half of one.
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
        for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
            if (!line.isBlank()) {
                ids.add(id(line.strip()));
            }
        }
        return ids;
    }

    @Override
    public void write(Set<UUID> ids) throws IOException {
        Files.createDirectories(file.toAbsolutePath().getParent());
        Path next = file.resolveSibling(file.getFileName() + ".next");
        StringBuilder text = new StringBuilder();
        ids.forEach(id -> text.append(id).append('\n'));
        try (FileChannel channel = FileChannel.open(next, StandardOpenOption.CREATE, StandardOpenOption.WRITE,
                StandardOpenOption.TRUNCATE_EXISTING)) {
            ByteBuffer bytes = ByteBuffer.wrap(text.toString().getBytes(StandardCharsets.UTF_8));
            while (bytes.hasRemaining()) {
                channel.write(bytes);
            }
            channel.force(true);
        }
        Files.move(next, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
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
