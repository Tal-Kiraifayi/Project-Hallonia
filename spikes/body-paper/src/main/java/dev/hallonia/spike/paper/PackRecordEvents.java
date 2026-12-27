package dev.hallonia.spike.paper;

import io.papermc.paper.event.player.PlayerInventorySlotChangeEvent;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.inventory.ItemStack;

/**
 * The moments of section 3 of the stored-record page at which the record is written while the pack's window is open
 * (step 3 of the fix for #434): when a slot of the owner's inventory has changed, when they drop an item, when the
 * window closes. The slot change and the close are at {@code LOWEST} and change nothing. The drop is heard at
 * {@code MONITOR}, if it was not cancelled. The off-hand key, whose exchange the game does not announce, is vetoed at
 * judged again and made whole at {@code HIGHEST} only if nobody cancelled it, both places or neither.
 *
 * <p>What step 3 predicts of the game (fact P13, Hypothesis) is a changed slot of the owner's own inventory, not an
 * event of the pack's: a move that changes no owner slot raises nothing here. Step 4's slice 1 closes that gap in
 * {@link PackScreens}: a click that can put the cursor into the pack, and a drag into it, are noted and written before
 * the game moves anything (section 10.4 of the step-4 design, on the design branch at commit 17668992 until it is
 * merged). Here a click's and a drag's own events only end what was noted: the player's next click or drag at
 * {@code LOWEST}, and the window closing for a click.
 *
 * <p>After the move, in the same handling of the packet, the game announces each slot of the owner's inventory that
 * changed, and the pack is by then as the click left it.
 *
 * @platform.paper pack-window-writes: PlayerInventorySlotChangeEvent (fired by the game for each changed slot of the
 *     owner's inventory that the open window shows, after the move), PlayerDropItemEvent and InventoryCloseEvent, each
 *     at EventPriority.LOWEST, MONITOR for the drop, HIGHEST for the off-hand exchange. The classes and their order are read in the API of 26.3 build 273; the order of events
 *     within one packet (page, fact P13) is Hypothesis until the shadow's checks have run on a server.
 * @platform.neoforge pack-window-writes: Not built.
 */
final class PackRecordEvents implements Listener {
    private final CompanionRoster companions;
    /** The owners whose off-hand exchange is being made: a callback in the middle of it writes nothing for them. */
    private final Set<UUID> moving = new HashSet<>();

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

    /** Section 10.4: the player's next click, also one already cancelled, ends the move before it. */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onClickBegins(InventoryClickEvent event) {
        companions.moveEnded(event.getWhoClicked().getUniqueId());
    }

    /** As {@link #onClickBegins}, for a drag. */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onDragBegins(InventoryDragEvent event) {
        companions.moveEnded(event.getWhoClicked().getUniqueId());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onClose(InventoryCloseEvent event) {
        if (event.getInventory().getHolder() instanceof CompanionPack pack
                && companions.ownsPack(event.getPlayer(), pack)) {
            UUID owner = event.getPlayer().getUniqueId();
            // Closing ends a click under way. A drag's image ends itself (a dragged slot filled, or the next end): the
            // game fills it after a handler closed the window in the drag's own event.
            companions.clickEnded(owner);
            companions.recordNow(owner);
        }
    }

    private void writeIfItsPackIsOpen(Player player) {
        if (moving.contains(player.getUniqueId())) {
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
     * is the one case left open). Nothing is written while the exchange is made, and both places are set or neither:
     * each is put back on its own, the state is read again, and a state that cannot be confirmed is a failed move
     * that is not written (the tick writes what is there).
     */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onOffHandKey(InventoryClickEvent event) {
        if (!isOffHandKeyOverThePack(event) || !(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        if (((CompanionPack) event.getInventory().getHolder()).takesNothing()) {
            // A shut pack takes nothing, whatever a handler since NORMAL did to the cancel.
            event.setCancelled(true);
            return;
        }
        CompanionPack pack = (CompanionPack) event.getInventory().getHolder();
        event.setCancelled(true);
        if (!companions.ownsPack(player, pack)) {
            // Stays although PackScreens cancels such a click too: which of two HIGHEST handlers of ours runs first is
            // not defined, and this one must exchange nothing for someone else's view in either order.
            return;
        }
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
        ItemStack slotWas = inSlot == null ? null : inSlot.clone();
        ItemStack handWas = inHand.clone();
        moving.add(player.getUniqueId());
        try {
            try {
                event.setCurrentItem(Items.isNothing(inHand) ? null : inHand.clone());
                player.getInventory().setItemInOffHand(Items.isNothing(inSlot) ? null : inSlot.clone());
            } catch (RuntimeException threw) {
                boolean slotBack = attempt(() -> event.setCurrentItem(slotWas));
                boolean handBack = attempt(() -> player.getInventory().setItemInOffHand(handWas));
                boolean confirmed = slotBack && handBack
                        && java.util.Objects.equals(event.getCurrentItem(), slotWas)
                        && player.getInventory().getItemInOffHand().equals(handWas);
                if (confirmed) {
                    moving.remove(player.getUniqueId());
                    companions.recordNow(player.getUniqueId());
                }
                return;
            }
        } finally {
            moving.remove(player.getUniqueId());
        }
        companions.recordNow(player.getUniqueId());
    }

    private static String refused(CompanionPack pack, ItemStack inHand, ItemStack inSlot) {
        try {
            return pack.refusalFor(inHand, inSlot);
        } catch (RuntimeException threw) {
            return null;
        }
    }

    private static boolean attempt(Runnable step) {
        try {
            step.run();
            return true;
        } catch (RuntimeException failed) {
            return false;
        }
    }

    private static boolean isOffHandKeyOverThePack(InventoryClickEvent event) {
        return event.getClick() == ClickType.SWAP_OFFHAND
                && event.getInventory().getHolder() instanceof CompanionPack
                && event.getClickedInventory() == event.getInventory();
    }
}
