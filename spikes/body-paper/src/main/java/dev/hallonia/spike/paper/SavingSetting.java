package dev.hallonia.spike.paper;

import java.io.IOException;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import org.bukkit.configuration.file.YamlConfiguration;

/**
 * Whether the server saves its players at all (the page's fact P4: with {@code players.disable-saving} it stops the
 * writing only; a login still reads the file). With it on, a companion's record is written into a player that is never
 * saved: the plugin says so once in the log at its start, and a companion that stands still tells its owner so.
 *
 * @platform.paper saving-disabled: The file config/paper-global.yml under the server's folder, key
 *     players.disable-saving, read with YamlConfiguration. Since 26.4.1 the key lives there: Paper's source of the
 *     branch dev/26.4.1 has GlobalConfiguration.Players#disableSaving, which its PlayerDataStorage patch tests in
 *     save, and LegacySpigotConfig keeps the key in place when it moves spigot.yml's settings.
 *     Server.Spigot#getSpigotConfig, which this read 26.3's spigot.yml through, is gone from the API, and the API has
 *     no accessor for the setting.
 *     The file is what the server read at its start, so an edit made since is seen here and not by the server.
 *     A missing, unreadable or different-placed file answers false, as an unanswered question did before.
 *     Tested on build 94 (GitHub run 53135668813 at code 132e572a): the check that stages the key in
 *     this file passes, so the layout and the reading are as written here. Not tested: that the server's own start
 *     reads the key, and that the plugin's start says so in the log.
 * @platform.neoforge saving-disabled: Not built.
 */
final class SavingSetting {
    private SavingSetting() {
    }

    /** Where Paper keeps its global settings, from the server's folder. */
    static final Path SETTINGS_FILE = Path.of("config", "paper-global.yml");

    /** What the server's settings file says now; false if it can't be asked. It decides only what is told. */
    static boolean isDisabledNow() {
        try (Reader settings = Files.newBufferedReader(SETTINGS_FILE)) {
            return YamlConfiguration.loadConfiguration(settings).getBoolean("players.disable-saving", false);
        } catch (IOException | RuntimeException notAsked) {
            return false;
        }
    }
}
