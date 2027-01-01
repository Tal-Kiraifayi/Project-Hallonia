package dev.hallonia.spike.paper;

import org.bukkit.Bukkit;

/**
 * Whether the server saves its players at all (the page's fact P4: with {@code players.disable-saving} it stops the
 * writing only; a login still reads the file). With it on, a companion's record is written into a player that is never
 * saved: the plugin says so once in the log at its start, and a companion that stands still tells its owner so.
 *
 * @platform.paper saving-disabled: Server.Spigot#getSpigotConfig, key players.disable-saving of spigot.yml, which the
 *     server has read before it enables its plugins. Read in the classes of 26.3 build 273:
 *     SpigotConfig#disablePlayerDataSaving is set from that key, and PlayerDataStorage#save tests it;
 *     config/paper-global.yml has no such key. The method is deprecated for removal, with no other way in the API
 *     found. Hypothesis: that the plugin's start says so has not been seen on a server.
 * @platform.neoforge saving-disabled: Not built.
 */
final class SavingSetting {
    private SavingSetting() {
    }

    /** What the server's own settings say now; false if they can't be asked. It decides only what is told. */
    @SuppressWarnings({"deprecation", "removal"})
    static boolean isDisabledNow() {
        try {
            return Bukkit.getServer().spigot().getSpigotConfig().getBoolean("players.disable-saving", false);
        } catch (RuntimeException | LinkageError notAsked) {
            return false;
        }
    }
}
