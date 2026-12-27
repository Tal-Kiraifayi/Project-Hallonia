package dev.hallonia.spike.paper;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.bukkit.Bukkit;

/**
 * Whether the server saves its players at all. It is asked in two ways, which name two files: the plugin's start reads
 * a settings file ({@link #disabledIn}), and a companion that stands still asks the server ({@link #isDisabledNow}).
 * In the jars of 26.3 build 273 the game's own saving tests what is read from spigot.yml, so the start's warning
 * likely looks into the wrong file. It is left as it is here and is to be mended apart.
 *
 * <p>The start's: Paper's {@code players.disable-saving} (the page's fact P4: it stops the
 * writing only; a login still reads the file). With it on, the record's shadow is written into a player that is never
 * saved, so the plugin says so once in the log.
 *
 * <p>Read from the settings file as Paper writes it, with no YAML library: a line {@code disable-saving: true}
 * indented under the top-level {@code players:}.
 *
 * @platform.paper saving-disabled: The server's config/paper-global.yml, key players.disable-saving, read once at the
 *     plugin's start. The key's path is the page's (P4); the file's name and folder are Paper's; Hypothesis: not yet
 *     read on a server.
 * @platform.neoforge saving-disabled: Not built.
 */
final class SavingSetting {
    private SavingSetting() {
    }

    /** True if the file says saving is disabled; false if it does not, or says nothing, or cannot be read. */
    static boolean disabledIn(Path file) {
        List<String> lines;
        try {
            lines = Files.readAllLines(file);
        } catch (IOException | RuntimeException unreadable) {
            return false;
        }
        boolean inPlayers = false;
        for (String line : lines) {
            String text = withoutComment(line);
            if (text.isBlank()) {
                continue;
            }
            if (!Character.isWhitespace(text.charAt(0))) {
                inPlayers = text.trim().equals("players:");
            } else if (inPlayers && text.trim().startsWith("disable-saving:")) {
                return text.trim().substring("disable-saving:".length()).trim().equalsIgnoreCase("true");
            }
        }
        return false;
    }

    /**
     * What the server's own settings say now; false if they can't be asked. It decides only which line an owner is
     * told.
     *
     * @platform.paper saving-disabled-now: Server.Spigot#getSpigotConfig, key players.disable-saving of spigot.yml.
     *     Read in the classes of 26.3 build 273: SpigotConfig#disablePlayerDataSaving is set from that key, and
     *     PlayerDataStorage#save tests it. The method is deprecated for removal, with no other way in the API found.
     *     Hypothesis: not yet run on a server.
     * @platform.neoforge saving-disabled-now: Not built.
     */
    @SuppressWarnings({"deprecation", "removal"})
    static boolean isDisabledNow() {
        try {
            return Bukkit.getServer().spigot().getSpigotConfig().getBoolean("players.disable-saving", false);
        } catch (RuntimeException | LinkageError notAsked) {
            return false;
        }
    }

    private static String withoutComment(String line) {
        int hash = line.indexOf('#');
        return hash < 0 ? line : line.substring(0, hash);
    }
}
