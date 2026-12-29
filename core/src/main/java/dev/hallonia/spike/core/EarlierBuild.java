package dev.hallonia.spike.core;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;

/**
 * The earlier test builds were the plugin {@code HalloniaBodySpike}, in a JAR named for it. Beside this plugin it would
 * handle the same players twice, so this plugin does not run then. Whichever loads first, the check holds: the plugins
 * are all loaded before any is enabled, and the plugins folder is looked through as well, for a JAR the server could not
 * load.
 */
public final class EarlierBuild {
    public static final String PLUGIN_NAME = "HalloniaBodySpike";
    /** The earlier builds' JARs: the owner's and the checks'. */
    public static final List<String> JAR_NAMES = List.of("hallonia-body-spike.jar", "hallonia-body-spike-checks.jar");

    private EarlierBuild() {
    }

    /** The one error line, with what to delete, or empty if the earlier build is not beside this plugin. */
    public static Optional<String> refusal(Predicate<String> pluginIsLoaded, Path pluginsFolder) {
        boolean loaded = pluginIsLoaded.test(PLUGIN_NAME);
        List<String> jars = JAR_NAMES.stream().filter(name -> Files.exists(pluginsFolder.resolve(name))).toList();
        if (!loaded && jars.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of("HALLONIA|not started: the earlier test build " + PLUGIN_NAME + " is installed beside"
                + " this plugin and would handle the same players. " + whatToRemove(jars)
                + " and start the server again. Nothing in any world was touched.");
    }

    /** The file only if it is really there; a plugin loaded from a renamed file is named, and its file is not. */
    private static String whatToRemove(List<String> found) {
        return found.isEmpty()
                ? "Remove the plugin " + PLUGIN_NAME + " from the plugins folder (its file has another name)"
                : "Delete " + String.join(" and ", found) + " from the plugins folder";
    }

    /** For the unit test and the plugin alike: the plugins folder of a data folder. */
    public static Path pluginsFolderOf(Path dataFolder) {
        Path parent = dataFolder.toAbsolutePath().getParent();
        return parent == null ? dataFolder : parent;
    }
}
