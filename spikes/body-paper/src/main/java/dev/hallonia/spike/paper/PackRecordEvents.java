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
 * window closes. All at {@code LOWEST}, and none of them changes what a click does, but for the off-hand key, whose
 * exchange the game does not announce and which is made whole here.
 *
 * <p>A click is announced before the game moves anything, so nothing is written there; after the move, in the same
 * handling of the packet, the game announces each slot of the owner's inventory that changed, and the pack is by then
 * as the click left it.
 *
 * @platform.paper pack-window-writes: PlayerInventorySlotChangeEvent (fired by the game for each changed slot of the
 *     owner's inventory that the open window shows, after the move), PlayerDropItemEvent and InventoryCloseEvent, each
 *     at EventPriority.LOWEST. The classes and their order are read in the API of 26.3 build 273; the order of events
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

    @EventHandler(priority = EventPriority.LOWEST)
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
     * The off-hand key over a slot of the pack: the one exchange the game does not announce, since the off hand is not
     * a slot this window shows. It is made whole here, as the game makes it (the slot's piece to the off hand, the off
     * hand's to the slot), the game's own is cancelled, and the record is written. A marker never moves, and what the
     * door refuses does not come in.
     */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onOffHandKey(InventoryClickEvent event) {
        if (event.getClick() != ClickType.SWAP_OFFHAND || !(event.getWhoClicked() instanceof Player player)
                || !(event.getInventory().getHolder() instanceof CompanionPack pack) || pack.takesNothing()
                || event.getClickedInventory() != event.getInventory()
                || CompanionPack.isMarker(event.getCurrentItem())) {
            return;
        }
        ItemStack inSlot = event.getCurrentItem();
        ItemStack inHand = player.getInventory().getItemInOffHand();
        event.setCancelled(true);
        String why = pack.refusalFor(inHand, inSlot);
        if (why != null) {
            player.sendMessage(Component.text(why));
            return;
        }
        event.setCurrentItem(Items.isNothing(inHand) ? null : inHand.clone());
        player.getInventory().setItemInOffHand(Items.isNothing(inSlot) ? null : inSlot.clone());
        companions.recordNow(player.getUniqueId());
    }
}
