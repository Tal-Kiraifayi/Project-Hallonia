package dev.hallonia.spike.paper;

import java.io.IOException;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;

/**
 * Whether the server saves its players at all (the page's fact P4: with {@code players.disable-saving} it stops the
 * writing only; a login still reads the file). With it on, a companion's record is written into a player that is never
 * saved: the plugin says so once in the log at its start, and a companion that stands still tells its owner so.
 *
 * <p>Read once, at the plugin's start, and kept. An edit of the file made since counts for the plugin only from the
 * next start; for the server too, unless someone uses {@code /paper reload}, which reads the file again (Read in the
 * classes of 26.4.1): restart the server after a change of this key. It decides only what is told.
 *
 * @param isDisabled whether the server saves no player; false if the file could not be read
 * @param unreadBecause why the file could not be read; empty if it was
 * @platform.paper saving-disabled: The file config/paper-global.yml under the server's folder, key
 *     players.disable-saving, read with YamlConfiguration as the plugin is enabled. Read, in Paper's source of the
 *     branch dev/26.4.1: since 26.4.1 the key lives there (GlobalConfiguration.Players#disableSaving), its
 *     PlayerDataStorage patch tests it in save, and LegacySpigotConfig keeps the key in place when it moves
 *     spigot.yml's settings. Server.Spigot#getSpigotConfig, which this read 26.3's spigot.yml through, is gone from
 *     the API, and the API has no accessor for the setting. Paper's start option for another settings folder
 *     (--paper-settings-directory) is not followed: the file is then not found here, or is not the server's.
 *     The reading of a file with the key has unit tests. On build 94 (GitHub run 53142802017 at code c029fec3) no log
 *     has the warning, so the file was found and read. Not tested: that the server's own start reads the key, and that
 *     the plugin's start warns in a server's log.
 * @platform.neoforge saving-disabled: Not built.
 */
record SavingSetting(boolean isDisabled, Optional<String> unreadBecause) {
    /** Where Paper keeps its global settings, from the server's folder. */
    static final Path SETTINGS_FILE = Path.of("config", "paper-global.yml");
    /** A server that saves its players, as the checks' own demos take it. */
    static final SavingSetting PLAYERS_ARE_SAVED = new SavingSetting(false, Optional.empty());
    private static final String DISABLED = "players.disable-saving";

    /** What this settings file says; without the key, or with no yes or no under it, the players are saved. */
    static SavingSetting readFrom(Path settingsFile) {
        try (Reader text = Files.newBufferedReader(settingsFile)) {
            YamlConfiguration settings = new YamlConfiguration();
            settings.load(text);
            return new SavingSetting(settings.getBoolean(DISABLED, false), Optional.empty());
        } catch (IOException | InvalidConfigurationException | RuntimeException unread) {
            // The kind of the error only: a message could hold lines of the file.
            return new SavingSetting(false, Optional.of(unread.getClass().getSimpleName()));
        }
    }

    /** The one warning for the log at the plugin's start; empty if the players are saved. */
    Optional<String> warning() {
        if (unreadBecause.isPresent()) {
            return Optional.of("Paper's settings file config/paper-global.yml could not be read ("
                    + unreadBecause.get() + "), so it is not known whether this server saves its players"
                    + " (" + DISABLED + "). Hallonia takes it that it does. Paper's start options for another"
                    + " settings folder are not supported");
        }
        return isDisabled
                ? Optional.of("saving is disabled (" + DISABLED + "): what a companion carries is written into each"
                        + " player, but the game does not save it")
                : Optional.empty();
    }
}
