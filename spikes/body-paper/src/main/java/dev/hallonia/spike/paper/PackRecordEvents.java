package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.ItemMoves;
import dev.hallonia.spike.core.PutBack;
import io.papermc.paper.event.player.PlayerInventorySlotChangeEvent;
import java.util.List;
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
 * {@code MONITOR}, if it was not cancelled. The off-hand key, whose exchange the game does not announce, is judged and
 * made whole at {@code HIGHEST}, only if nobody cancelled it, both places or neither.
 *
 * <p>What step 3 predicts of the game (fact P13, Hypothesis) is a changed slot of the owner's own inventory, not an
 * event of the pack's: a move that changes no owner slot is not followed here (see the stored-record page, section 3).
 *
 * <p>A click is announced before the game moves anything, so nothing is written there; after the move, in the same
 * handling of the packet, the game announces each slot of the owner's inventory that changed, and the pack is by then
 * as the click left it.
 *
 * @platform.paper pack-window-writes: PlayerInventorySlotChangeEvent (fired by the game for each changed slot of the
 *     owner's inventory that the open window shows, after the move), PlayerDropItemEvent and InventoryCloseEvent, each
 *     at EventPriority.LOWEST, MONITOR for the drop, HIGHEST for the off-hand exchange. The classes and their order
 *     are read in the API of 26.3 build 273; the order of events within one packet (page, fact P13) is
 *     Hypothesis until the shadow's checks have run on a server.
 * @platform.neoforge pack-window-writes: Not built.
 */
final class PackRecordEvents implements Listener {
    private final CompanionRoster companions;
    /** True while the off-hand exchange is made: a callback in the middle of it writes nothing. */
    private boolean moving;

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
        if (moving) {
            return;
        }
        if (player.getOpenInventory().getTopInventory().getHolder() instanceof CompanionPack) {
            companions.recordNow(player.getUniqueId());
        }
    }

    /**
     * The off-hand key over a slot of the pack: the one exchange the game does not announce (the off hand is not a slot
     * this window shows), made whole here, the game's own cancelled. It is done at HIGHEST, the last priority at which
     * a handler may change anything, and only if nobody before it cancelled the click: MONITOR is for watching, and a
     * watcher may already have seen the click as it was. The two values are judged by the door again right here, as they
     * are now, since a handler between LOWEST and here may have replaced either (a handler after this one at HIGHEST
     * is the one case left open). Nothing is written while the exchange is made, and both places are set or neither
     * ({@link ItemMoves}): a throw is undone, written as the pack then is, and goes on to the server's log. If the undo
     * throws too, items are in doubt and it is not written here (the tick writes what is there). With items in doubt
     * before the click the exchange is left to the game.
     */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onOffHandKey(InventoryClickEvent event) {
        if (!isOffHandKeyOverThePack(event) || !(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        CompanionPack pack = (CompanionPack) event.getInventory().getHolder();
        if (pack.moves().inDoubt()) {
            // No move of ours then: the game's own exchange goes on, and the next tick writes it.
            return;
        }
        event.setCancelled(true);
        ItemStack inSlot = event.getCurrentItem();
        ItemStack inHand = player.getInventory().getItemInOffHand();
        if (CompanionPack.isMarker(inSlot)) {
            return;
        }
        String why = refused(pack, inHand, inSlot);
        if (why != null) {
            try {
                player.sendMessage(Component.text(why));
            } catch (RuntimeException unsent) {
                // The refusal stands whether or not the line reaches them.
            }
            return;
        }
        PutBack undo = new PutBack(List.of(
                ItemPlaces.place("the clicked slot of the pack", event::getCurrentItem, event::setCurrentItem),
                ItemPlaces.place("the off hand", player.getInventory()::getItemInOffHand,
                        player.getInventory()::setItemInOffHand)));
        ItemStack toHand = Items.isNothing(inSlot) ? null : inSlot.clone();
        ItemStack toSlot = Items.isNothing(inHand) ? null : inHand.clone();
        moving = true;
        try {
            pack.moves().run(toHand + " in the pack for " + toSlot + " in the off hand", () -> {
                event.setCurrentItem(toSlot);
                player.getInventory().setItemInOffHand(toHand);
            }, undo);
        } finally {
            moving = false;
            // Also after a throw that was undone: the pack is then as it was.
            if (!pack.moves().inDoubt()) {
                companions.recordNow(player.getUniqueId());
            }
        }
    }

    private static String refused(CompanionPack pack, ItemStack inHand, ItemStack inSlot) {
        try {
            return pack.refusalFor(inHand, inSlot);
        } catch (RuntimeException threw) {
            return null;
        }
    }

    private static boolean isOffHandKeyOverThePack(InventoryClickEvent event) {
        return event.getClick() == ClickType.SWAP_OFFHAND
                && event.getInventory().getHolder() instanceof CompanionPack pack && !pack.takesNothing()
                && event.getClickedInventory() == event.getInventory();
    }
}
