package dev.hallonia.spike.paper;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.Consumer;

/**
 * The plugin's data folder was named after the plugin, and the plugin was named {@code HalloniaBodySpike} in the earlier
 * test builds. Its settings file, its records and its logs are moved to the folder of the plugin's name now, so that
 * nothing saved is left behind; nothing is moved over a folder that is there, and nothing is thrown (owner decision of
 * 2026-12-29, relayed: saved data of earlier test builds leads to no error and no lost item).
 */
final class EarlierDataFolder {
    /** The earlier test builds' folder, beside the plugin's own. */
    static final String NAME = "HalloniaBodySpike";

    private EarlierDataFolder() {
    }

    /** Moves the earlier folder to {@code dataFolder} if it is there and {@code dataFolder} is not; each outcome says so. */
    static void moveTo(Path dataFolder, Consumer<String> log) {
        Path earlier = dataFolder.resolveSibling(NAME);
        if (!Files.isDirectory(earlier)) {
            return;
        }
        if (Files.exists(dataFolder)) {
            log.accept("HALLONIA|data folder|the folder " + NAME + " of an earlier build is left as it is: the folder "
                    + dataFolder.getFileName() + " is there already");
            return;
        }
        try {
            Files.move(earlier, dataFolder);
            log.accept("HALLONIA|data folder|the settings and records of an earlier build are now in the folder "
                    + dataFolder.getFileName() + " (before: " + NAME + ")");
        } catch (IOException | RuntimeException cannotMove) {
            log.accept("HALLONIA|data folder|the folder " + NAME + " of an earlier build is left as it is: "
                    + cannotMove.getMessage());
        }
    }
}
