package dev.hallonia.spike.paper;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;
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
        Path folder = JavaPlugin.getPlugin(SpikePlugin.class).getDataFolder().toPath().resolve(BASE)
                .resolve("demo-" + handedOut);
        try {
            Files.createDirectories(folder);
            try (Stream<Path> left = Files.list(folder)) {
                for (Path file : left.toList()) {
                    Files.delete(file);
                }
            }
        } catch (IOException trouble) {
            throw new UncheckedIOException("a check's record folder could not be made empty", trouble);
        }
        return folder;
    }
}
