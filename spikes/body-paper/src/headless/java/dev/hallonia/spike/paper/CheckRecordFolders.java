package dev.hallonia.spike.paper;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * A folder of its own for each demo a check makes, where that demo keeps its record of the operator rights it gave.
 * The checks run at once, so a shared record would let one demo take back the rights another gave. Each folder is
 * emptied when it is handed out, so that nothing from an earlier run is in it: what is there was made by the check.
 */
final class CheckRecordFolders {
    private static final String BASE = "check-records";
    private static int handedOut;

    private CheckRecordFolders() {
    }

    /** An empty folder under the plugin's data folder, not handed out before in this run of the server. */
    static synchronized Path fresh() {
        handedOut++;
        Path root = JavaPlugin.getPlugin(SpikePlugin.class).getDataFolder().toPath().resolve(BASE)
                .toAbsolutePath().normalize();
        Path folder = root.resolve("demo-" + handedOut).normalize();
        try {
            Files.createDirectories(folder);
            emptyInside(folder, root);
        } catch (IOException trouble) {
            throw new UncheckedIOException("a check's record folder could not be made empty: " + folder, trouble);
        }
        return folder;
    }

    /**
     * Deletes everything under {@code folder}, deepest first, and keeps {@code folder}. A slot is reused by a later
     * start of the server, and the decision log leaves a folder in it, so its entries are not all files. Links are
     * never followed (a link is deleted as itself), and nothing outside {@code root} is touched.
     */
    private static void emptyInside(Path folder, Path root) throws IOException {
        if (!folder.startsWith(root) || folder.equals(root)) {
            throw new IOException("not a slot under " + root + ": " + folder);
        }
        Files.walkFileTree(folder, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) throws IOException {
                return gone(file);
            }

            @Override
            public FileVisitResult postVisitDirectory(Path directory, IOException trouble) throws IOException {
                if (trouble != null) {
                    throw trouble;
                }
                return directory.equals(folder) ? FileVisitResult.CONTINUE : gone(directory);
            }

            private FileVisitResult gone(Path path) throws IOException {
                if (!path.startsWith(folder)) {
                    throw new IOException("outside the slot: " + path);
                }
                Files.delete(path);
                return FileVisitResult.CONTINUE;
            }
        });
    }
}
