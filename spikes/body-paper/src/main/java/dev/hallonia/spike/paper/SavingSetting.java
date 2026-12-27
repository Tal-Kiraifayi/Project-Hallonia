package dev.hallonia.spike.paper;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * Whether the server saves its players at all: Paper's {@code players.disable-saving} (the page's fact P4: it stops the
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

    private static String withoutComment(String line) {
        int hash = line.indexOf('#');
        return hash < 0 ? line : line.substring(0, hash);
    }
}
