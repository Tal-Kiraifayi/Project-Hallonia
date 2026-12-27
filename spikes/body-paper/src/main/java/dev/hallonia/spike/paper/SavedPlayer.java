package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.MarkLook;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import org.bukkit.Bukkit;

/**
 * The file the game saves a player in, read and never written: whether a save reached it is known from nothing else,
 * since {@code Player#saveData} neither returns nor throws a failure and fires no event (the stored-record page of bug
 * #434, fact P17). Decision record 12 says why the game's own file is read.
 *
 * @platform.paper saved-player-file: players/data/&lt;id&gt;.dat in Server#getLevelDirectory, opened with
 *     Files.newInputStream so that the game's renames at a save go on beside it, and never its .dat_old. Tested in a
 *     local full run at ff9f3a9c (2026-12-27): freeze_try_after_each_change and
 *     save_replaces_the_file_while_a_look_has_it_open pass.
 * @platform.neoforge saved-player-file: MinecraftServer#getWorldPath with LevelResource.PLAYER_DATA_DIR. Not built.
 */
final class SavedPlayer {
    private SavedPlayer() {
    }

    static Path fileOf(UUID player) {
        return Bukkit.getServer().getLevelDirectory().resolve("players").resolve("data").resolve(player + ".dat");
    }

    /** Opens that file on whatever thread asks; the server is asked for its place here, by the caller's. */
    static MarkLook.Opener openerOf(UUID player) {
        Path file = fileOf(player);
        return () -> Files.newInputStream(file);
    }
}
