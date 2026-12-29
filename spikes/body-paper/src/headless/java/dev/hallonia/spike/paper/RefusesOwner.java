package dev.hallonia.spike.paper;

import dev.hallonia.spike.paper.owner.ProtectedPlaces;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * A stand-in for a protection plugin that judges the player and ignores a mob, as GriefPrevention and Towny do (design
 * of 2026-12-29, section 6): it cancels only the events that name this owner. It hears one kind of event as yet, the
 * owner's right click on a block, which is all the places asked so far raise; each part that asks more adds its event
 * here. It counts what it refused, so that a check sees how often the owner was asked. Another player's clicks pass.
 */
final class RefusesOwner implements Listener {
    private final UUID owner;
    private int refusals;

    private RefusesOwner(UUID owner) {
        this.owner = owner;
    }

    /** Listening until {@code ending} ends the check, whether it passed, failed or threw. */
    static RefusesOwner listeningFor(UUID owner, LoopChecks.CheckEnd ending) {
        RefusesOwner refuses = new RefusesOwner(owner);
        Bukkit.getPluginManager().registerEvents(refuses, JavaPlugin.getPlugin(SpikePlugin.class));
        ending.onEnd(() -> HandlerList.unregisterAll(refuses));
        return refuses;
    }

    /** What it asks of the owner's answer to {@link ProtectedPlaces#mayUse}: how often the owner was refused. */
    int refusals() {
        return refusals;
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onClick(PlayerInteractEvent event) {
        if (event.getPlayer().getUniqueId().equals(owner)) {
            refusals++;
            event.setCancelled(true);
        }
    }
}
