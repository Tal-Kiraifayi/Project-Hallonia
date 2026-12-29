package dev.hallonia.spike.paper;

import dev.hallonia.spike.paper.owner.ProtectedPlaces;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.block.Block;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * A stand-in for a protection plugin that judges the player and ignores a mob, as GriefPrevention and Towny do (design
 * of 2026-12-29, section 6): it cancels only events that name this owner. It refuses only the right question: a right
 * click of the main hand with nothing in it on the one block it guards ({@link ProtectedPlaces#mayUse}). Any other
 * event of the owner is left alone and noted as a stray, so that a wrong question changes the check's result, not the
 * plugin's. It hears one kind of event as yet; each part that asks more adds its event here. Another player's clicks
 * pass. It can be told to stop refusing, as a plugin whose claim has changed.
 */
final class RefusesOwner implements Listener {
    private final UUID owner;
    private final Block guarded;
    private boolean refusing = true;
    private int refusals;
    private int allowed;
    private final List<String> strays = new ArrayList<>();
    private Runnable duringTheAsk = () -> { };

    private RefusesOwner(UUID owner, Block guarded) {
        this.owner = owner;
        this.guarded = guarded;
    }

    /** Listening until {@code ending} ends the check, whether it passed, failed or threw. */
    static RefusesOwner guarding(Block block, UUID owner, LoopChecks.CheckEnd ending) {
        RefusesOwner refuses = new RefusesOwner(owner, block);
        Bukkit.getPluginManager().registerEvents(refuses, JavaPlugin.getPlugin(SpikePlugin.class));
        ending.onEnd(() -> HandlerList.unregisterAll(refuses));
        return refuses;
    }

    /** From now on the owner's right question is answered yes (what the plugin said before the claim changed). */
    void allow() {
        refusing = false;
    }

    /** From now on it is answered no: a neighbour has claimed the place. */
    void refuse() {
        refusing = true;
    }

    /**
     * What another plugin's listener does inside the question, once, as the next right question comes in: it may take the
     * furnace away, open a chest for the player or set the errand aside.
     */
    void duringTheNextAsk(Runnable listenersWork) {
        duringTheAsk = listenersWork;
    }

    /** How often the right question was refused. */
    int refusals() {
        return refusals;
    }

    /** How often the right question was let through while it allowed. */
    int allowed() {
        return allowed;
    }

    /** What else of the owner's it heard: none if the companion asked only the right question. */
    List<String> strays() {
        return strays;
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onClick(PlayerInteractEvent event) {
        if (!event.getPlayer().getUniqueId().equals(owner)) {
            return;
        }
        Runnable work = duringTheAsk;
        duringTheAsk = () -> { };
        boolean rightQuestion = event.getAction() == Action.RIGHT_CLICK_BLOCK && event.getHand() == EquipmentSlot.HAND
                && event.getItem() == null && guarded.equals(event.getClickedBlock());
        if (!rightQuestion) {
            strays.add(event.getAction() + " " + event.getHand() + " " + event.getItem() + " on "
                    + event.getClickedBlock());
            return;
        }
        work.run();
        if (refusing) {
            refusals++;
            event.setCancelled(true);
        } else {
            allowed++;
        }
    }
}
