package dev.hallonia.spike.paper;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.entity.HumanEntity;
import org.bukkit.entity.Mannequin;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;

/** The pack and request screens: which click opens which, and what the pack screen allows. */
final class PackScreens implements Listener {
    private final Plugin plugin;
    private final CompanionRoster companions;
    private final RequestScreens requests;

    PackScreens(Plugin plugin, CompanionRoster companions, RequestScreens requests) {
        this.plugin = plugin;
        this.companions = companions;
        this.requests = requests;
    }

    @EventHandler
    public void onRightClick(PlayerInteractEntityEvent event) {
        if (event.getHand() != EquipmentSlot.HAND || !(event.getRightClicked() instanceof Mannequin clicked)) {
            return;
        }
        DemoCompanion companion = companions.of(event.getPlayer().getUniqueId());
        if (companion == null || !companion.hasBody(clicked)) {
            return;
        }
        event.setCancelled(true);
        if (companion.pack().takesNothing()) {
            // It is leaving and its body has not gone yet: neither screen opens again.
            return;
        }
        if (event.getPlayer().isSneaking()) {
            requests.open(event.getPlayer(), companion);
        } else {
            event.getPlayer().openInventory(companion.pack().getInventory());
        }
    }

    /** A click already cancelled by an earlier handler is left alone: nothing is worn, moved or written for it. */
    @EventHandler(ignoreCancelled = true)
    public void onPackClick(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder() instanceof CompanionPack pack)) {
            return;
        }
        if (pack.takesNothing()) {
            // Its companion was replaced, and what it held is the new one's, or it has left: nothing may be moved.
            event.setCancelled(true);
            return;
        }
        boolean inPack = event.getClickedInventory() == event.getInventory();
        ItemStack clicked = event.getCurrentItem();
        if (refusesWhatComesIn(event, pack, inPack)) {
            event.setCancelled(true);
            return;
        }
        tidyNextTick(pack, event.getWhoClicked());
    }

    /**
     * What a click does by itself to the worn row, done at HIGHEST, the last priority at which a handler may change
     * anything, and only if nobody before it cancelled the click: a marker never moves, and clicking one with an item
     * in hand puts that item there, if it belongs there; shift-clicking something wearable puts it straight on, as for
     * a player. MONITOR is for watching only, so the change is not left to it; the door is asked again here, with the
     * values as they are now, since a handler since NORMAL may have changed the cursor. A handler after this one at
     * HIGHEST is the one case left open. Our own change of two places is written at once, not left to the tick.
     */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPackClickLast(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder() instanceof CompanionPack pack) || pack.takesNothing()) {
            return;
        }
        boolean inPack = event.getClickedInventory() == event.getInventory();
        ItemStack clicked = event.getCurrentItem();
        if (inPack && CompanionPack.isMarker(clicked)) {
            event.setCancelled(true);
            ItemStack held = event.getCursor();
            // The door is asked about the item that goes to the slot, whatever the click's action was.
            if (held != null && !held.getType().isAir()) {
                String why = pack.refusalForWearing(event.getSlot(), held);
                if (why != null) {
                    tellWhy(event.getWhoClicked(), why);
                } else if (pack.wear(event.getSlot(), held.clone())) {
                    event.getWhoClicked().setItemOnCursor(null);
                    recordWhatWeChanged(event);
                }
            }
        } else if (!inPack && event.isShiftClick() && clicked != null && pack.wearsOnShiftClick(clicked)) {
            // Asked again with the item as it is now, for the slot it goes to: a handler since NORMAL may have
            // changed it, and the storage the first question was about is not where it goes.
            event.setCancelled(true);
            String why = pack.refusalForShiftClick(clicked);
            if (why != null) {
                tellWhy(event.getWhoClicked(), why);
            } else if (pack.wearIfFree(clicked.clone())) {
                event.setCurrentItem(null);
                recordWhatWeChanged(event);
            }
        }
    }

    /** The click our own change was made in: it is written again once every handler has had it (MONITOR). */
    private InventoryClickEvent changedByUs;

    /**
     * The one end of our two custom changes: written at once, and the click is remembered, so that the packet's end
     * writes it again if the first write left the record behind (Hypothesis: the marker's did, and only the tick
     * wrote it).
     */
    private void recordWhatWeChanged(InventoryClickEvent event) {
        changedByUs = event;
        companions.recordNow(event.getWhoClicked().getUniqueId());
    }

    /** After every handler: what our own change did to the pack is in the record when the packet is done. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onPackClickDone(InventoryClickEvent event) {
        if (changedByUs == event) {
            changedByUs = null;
            companions.recordNow(event.getWhoClicked().getUniqueId());
        }
    }

    /**
     * The door of the stored record's shadow for a click (section 5 of the page): what this click would put into the
     * pack, asked of the pack's door. The owner is told why. Nothing else of the click is touched.
     *
     * @platform.paper pack-door: InventoryClickEvent#getAction and getClick say which item a click moves into the pack
     *     window's top inventory: the cursor (a place or a swap with the cursor), the hotbar slot a number key names,
     *     or, for a shift-click in the owner's own inventory, the clicked item. Hypothesis: the page's checks for these
     *     have not run on a server yet.
     * @platform.neoforge pack-door: Not built.
     */
    private static boolean refusesWhatComesIn(InventoryClickEvent event, CompanionPack pack, boolean inPack) {
        ItemStack incoming = null;
        ItemStack displaced = null;
        switch (event.getAction()) {
            case PLACE_ALL, PLACE_SOME, PLACE_ONE, SWAP_WITH_CURSOR -> {
                if (inPack) {
                    incoming = event.getCursor();
                    displaced = event.getCurrentItem();
                }
            }
            case HOTBAR_SWAP, HOTBAR_MOVE_AND_READD -> {
                if (inPack && event.getWhoClicked() instanceof org.bukkit.entity.Player player
                        && event.getHotbarButton() >= 0) {
                    incoming = player.getInventory().getItem(event.getHotbarButton());
                    displaced = event.getCurrentItem();
                }
            }
            case MOVE_TO_OTHER_INVENTORY -> {
                if (!inPack && !Items.isNothing(event.getCurrentItem())) {
                    // A shift-click is added as the pack's own add does it: one that merges adds no row.
                    String why = pack.refusalForShiftClick(event.getCurrentItem());
                    if (why == null) {
                        return false;
                    }
                    tellWhy(event.getWhoClicked(), why);
                    return true;
                }
            }
            default -> {
            }
        }
        return refusal(pack, incoming, displaced, event.getWhoClicked());
    }

    /** The refusal stands whether or not the line reaches them. */
    private static void tellWhy(HumanEntity who, String why) {
        try {
            who.sendMessage(Component.text(why));
        } catch (RuntimeException unsent) {
            // Nothing to do: the item stays where it was.
        }
    }

    private static boolean refusal(CompanionPack pack, ItemStack incoming, ItemStack displaced, HumanEntity who) {
        String why = incoming == null ? null : pack.refusalFor(incoming, displaced);
        if (why == null) {
            return false;
        }
        tellWhy(who, why);
        return true;
    }

    @EventHandler
    public void onPackDrag(InventoryDragEvent event) {
        if (event.getInventory().getHolder() instanceof CompanionPack pack) {
            if (pack.takesNothing()) {
                event.setCancelled(true);
                return;
            }
            int packSlots = event.getInventory().getSize();
            // What the drag puts into the pack is judged as a sum, not each slot alone.
            List<ItemStack> incoming = new ArrayList<>();
            List<ItemStack> displaced = new ArrayList<>();
            for (Map.Entry<Integer, ItemStack> into : event.getNewItems().entrySet()) {
                if (into.getKey() < packSlots) {
                    incoming.add(into.getValue());
                    displaced.add(event.getInventory().getItem(into.getKey()));
                }
            }
            String why = incoming.isEmpty() ? null : pack.refusalForAll(incoming, displaced);
            if (why != null) {
                event.setCancelled(true);
                tellWhy(event.getWhoClicked(), why);
                return;
            }
            tidyNextTick(pack, event.getWhoClicked());
        }
    }

    @EventHandler
    public void onPackClose(InventoryCloseEvent event) {
        if (event.getInventory().getHolder() instanceof CompanionPack pack && !pack.takesNothing()) {
            tidyNextTick(pack, event.getPlayer());
        }
    }

    /**
     * Clicks are reported before the items move, so one tick later the worn row is put right and the body
     * dressed from it. Anything that fits nowhere in the pack goes back to the person who put it there. A pack whose
     * companion was replaced in between is not touched, and no body is dressed from it: its tidying finds nothing to
     * do ({@link CompanionPack#tidy}) and no companion has its pack. Nor is one whose companion has left by itself in
     * between, also if it is back already: leaving did the tidying itself ({@link CompanionPack#number}).
     */
    private void tidyNextTick(CompanionPack pack, HumanEntity viewer) {
        int queuedUnder = pack.number();
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (pack.number() != queuedUnder) {
                return;
            }
            for (ItemStack homeless : pack.tidy()) {
                viewer.getInventory().addItem(homeless).values()
                        .forEach(dropped -> viewer.getWorld().dropItem(viewer.getLocation(), dropped));
            }
            companions.all().stream()
                    .filter(companion -> companion.pack() == pack)
                    .forEach(DemoCompanion::dress);
            // The tidying gave the owner an item outside our tick, and may have moved one in the pack.
            companions.recordNow(viewer.getUniqueId());
        });
    }
}
