package dev.hallonia.spike.paper;

import io.papermc.paper.event.player.PlayerInventorySlotChangeEvent;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.inventory.ItemStack;

/**
 * The moments of section 3 of the stored-record page at which the record is written while the pack's window is open
 * (step 3 of the fix for #434): when a slot of the owner's inventory has changed, when they drop an item, when the
 * window closes. The slot change and the close are at {@code LOWEST} and change nothing. The drop is heard at
 * {@code MONITOR}, if it was not cancelled. The off-hand key, whose exchange the game does not announce, is vetoed at
 * {@code LOWEST} and made whole at {@code MONITOR} only if nobody cancelled it, both places or neither.
 *
 * <p>A click is announced before the game moves anything, so nothing is written there; after the move, in the same
 * handling of the packet, the game announces each slot of the owner's inventory that changed, and the pack is by then
 * as the click left it.
 *
 * @platform.paper pack-window-writes: PlayerInventorySlotChangeEvent (fired by the game for each changed slot of the
 *     owner's inventory that the open window shows, after the move), PlayerDropItemEvent and InventoryCloseEvent, each
 *     at EventPriority.LOWEST, MONITOR for the drop and the off-hand exchange. The classes and their order are read in the API of 26.3 build 273; the order of events
 *     within one packet (page, fact P13) is Hypothesis until the shadow's checks have run on a server.
 * @platform.neoforge pack-window-writes: Not built.
 */
final class PackRecordEvents implements Listener {
    private final CompanionRoster companions;

    PackRecordEvents(CompanionRoster companions) {
        this.companions = companions;
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onSlotChange(PlayerInventorySlotChangeEvent event) {
        writeIfItsPackIsOpen(event.getPlayer());
    }

    /**
     * At MONITOR and only if no handler cancelled it: a cancelled drop gives its stack back after the event, so a write
     * before that would record a stack that is not gone.
     */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDrop(PlayerDropItemEvent event) {
        writeIfItsPackIsOpen(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onClose(InventoryCloseEvent event) {
        if (event.getInventory().getHolder() instanceof CompanionPack) {
            companions.recordNow(event.getPlayer().getUniqueId());
        }
    }

    private void writeIfItsPackIsOpen(Player player) {
        if (player.getOpenInventory().getTopInventory().getHolder() instanceof CompanionPack) {
            companions.recordNow(player.getUniqueId());
        }
    }

    /**
     * The off-hand key over a slot of the pack, first half: only a veto, at LOWEST, and nothing is moved. A marker
     * never moves, and what the door refuses does not come in.
     */
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onOffHandKeyVeto(InventoryClickEvent event) {
        if (!isOffHandKeyOverThePack(event) || !(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        CompanionPack pack = (CompanionPack) event.getInventory().getHolder();
        if (CompanionPack.isMarker(event.getCurrentItem())) {
            event.setCancelled(true);
            return;
        }
        String why = pack.refusalFor(player.getInventory().getItemInOffHand(), event.getCurrentItem());
        if (why != null) {
            event.setCancelled(true);
            try {
                player.sendMessage(Component.text(why));
            } catch (RuntimeException unsent) {
                // The refusal stands whether or not the line reaches them.
            }
        }
    }

    /**
     * Second half, at MONITOR and only if nobody cancelled it (the veto above and every later one have been heard): the
     * exchange the game does not announce, since the off hand is not a slot this window shows, is made whole here, the
     * game's own is cancelled, and the record is written. Both places are set or neither: a throw on the second puts
     * the first back.
     */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onOffHandKey(InventoryClickEvent event) {
        if (!isOffHandKeyOverThePack(event) || !(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        ItemStack inSlot = event.getCurrentItem();
        ItemStack inHand = player.getInventory().getItemInOffHand();
        ItemStack slotWas = inSlot == null ? null : inSlot.clone();
        ItemStack handWas = inHand.clone();
        event.setCancelled(true);
        try {
            event.setCurrentItem(Items.isNothing(inHand) ? null : inHand.clone());
            player.getInventory().setItemInOffHand(Items.isNothing(inSlot) ? null : inSlot.clone());
        } catch (RuntimeException threw) {
            try {
                event.setCurrentItem(slotWas);
                player.getInventory().setItemInOffHand(handWas);
            } finally {
                companions.recordNow(player.getUniqueId());
            }
            throw threw;
        }
        companions.recordNow(player.getUniqueId());
    }

    private static boolean isOffHandKeyOverThePack(InventoryClickEvent event) {
        return event.getClick() == ClickType.SWAP_OFFHAND
                && event.getInventory().getHolder() instanceof CompanionPack pack && !pack.takesNothing()
                && event.getClickedInventory() == event.getInventory();
    }
}
