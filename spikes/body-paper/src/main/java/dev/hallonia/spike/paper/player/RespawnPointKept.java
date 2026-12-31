package dev.hallonia.spike.paper.player;

import com.destroystokyo.paper.event.player.PlayerSetSpawnEvent;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * Keeps one player's respawn point where it is while a question is asked in that player's name. A plugin that hears
 * the question as a player's click on a bed may answer it by setting that player's respawn point (EssentialsX does,
 * with a setting on and a permission given), so a bed placed by anyone near the companion could move the owner's.
 * Every {@link PlayerSetSpawnEvent} for that player is cancelled for as long as the question is open; other players'
 * events, and this player's own before and after the question, are not touched.
 *
 * <p>Each question has a listener of its own, taken off in a {@code finally}, so a question raised inside another one
 * for the same player does not take off the outer one's listener.
 */
final class RespawnPointKept implements Listener {
    private final UUID player;

    private RespawnPointKept(UUID player) {
        this.player = player;
    }

    /** Runs the question with the respawn point of this player kept; the listener is gone when it ends or throws. */
    static void during(UUID player, Runnable question) {
        RespawnPointKept keeping = new RespawnPointKept(player);
        Bukkit.getPluginManager().registerEvents(keeping, JavaPlugin.getProvidingPlugin(RespawnPointKept.class));
        try {
            question.run();
        } finally {
            HandlerList.unregisterAll(keeping);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onSpawnSet(PlayerSetSpawnEvent event) {
        if (event.getPlayer().getUniqueId().equals(player)) {
            event.setCancelled(true);
        }
    }
}
