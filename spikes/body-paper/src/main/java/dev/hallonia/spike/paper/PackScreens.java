package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.PutBack;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Predicate;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.entity.HumanEntity;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Player;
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
        if (refusesWhatComesIn(event, pack, event.getClickedInventory() == event.getInventory())) {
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
        if (!(event.getInventory().getHolder() instanceof CompanionPack pack)) {
            return;
        }
        if (pack.takesNothing()) {
            // It may have shut since NORMAL.
            event.setCancelled(true);
            return;
        }
        boolean inPack = event.getClickedInventory() == event.getInventory();
        ItemStack clicked = event.getCurrentItem();
        if (inPack && CompanionPack.isMarker(clicked)) {
            event.setCancelled(true);
            // The door is asked about the item that goes to the slot, whatever the click's action was.
            askThenPutOn(pack, event.getWhoClicked(), held -> pack.refusalForWearing(event.getSlot(), held),
                    held -> pack.wear(event.getSlot(), held), ItemPlaces.place("the cursor", event::getCursor,
                            event.getWhoClicked()::setItemOnCursor));
        } else if (!inPack && event.isShiftClick() && !pack.moves().inDoubt() && pack.hasFreeSlotFor(clicked)) {
            // Asked again with the item as it is now, for the slot it goes to: a handler since NORMAL may have
            // changed it, and the storage the first question was about is not where it goes. Cancelled before the move:
            // a move that throws would else leave the game to make it a second time.
            event.setCancelled(true);
            askThenPutOn(pack, event.getWhoClicked(), pack::refusalForShiftClick, pack::wearIfFree,
                    ItemPlaces.place("the clicked slot", event::getCurrentItem, event::setCurrentItem));
        } else if (refusesWhatComesIn(event, pack, inPack)) {
            // The game makes this move: asked again with the slot and the item as they are now, a marker that is gone
            // among them.
            event.setCancelled(true);
        }
    }

    /**
     * The door first, then the move with its undo ({@link #putOn}), then the record: also after a move that threw and
     * was undone, as the pack is then. With items in doubt nothing is written here; the tick writes what is there.
     */
    private void askThenPutOn(CompanionPack pack, HumanEntity who, Function<ItemStack, String> refusal,
                              Predicate<ItemStack> wear, PutBack.Place<ItemStack> from) {
        if (from.before() == null) {
            return;
        }
        String why = refusal.apply(from.before());
        if (why != null) {
            tellWhy(who, why);
            return;
        }
        try {
            putOn(pack, wear, from);
        } finally {
            recordUnlessInDoubt(pack, who);
        }
    }

    private void recordUnlessInDoubt(CompanionPack pack, HumanEntity who) {
        if (!pack.moves().inDoubt()) {
            companions.recordNow(who.getUniqueId());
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
        if (inPack && CompanionPack.isMarker(event.getCurrentItem())) {
            // Any click on a marker wears what the cursor holds, so onPackClickLast asks the door about that; if the
            // marker is gone by then, it asks about what the click brings in.
            return false;
        }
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
                if (inPack && event.getWhoClicked() instanceof Player player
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
     * Puts on what lies in {@code from}, if {@code wear} takes it, and empties {@code from}: both or neither, so that a
     * throw does not leave the piece in both. False if there was nothing to put on, it was not taken, or items are in
     * doubt: then the window makes no move of its own, and only the game's plain clicks go on.
     */
    static boolean putOn(CompanionPack pack, Predicate<ItemStack> wear, PutBack.Place<ItemStack> from) {
        if (from.before() == null || pack.moves().inDoubt()) {
            return false;
        }
        boolean[] worn = {false};
        pack.moves().run(from.before() + " from " + from.name() + " to be worn", () -> {
            worn[0] = wear.test(from.before().clone());
            if (worn[0]) {
                from.write().accept(null);
            }
        }, pack.asItIs().and(new PutBack(List.of(from))));
        return worn[0];
    }

    /**
     * Clicks are reported before the items move, so one tick later the companion that has the pack then puts the worn
     * row right and is dressed from it ({@link DemoCompanion#tidyPackFor}). With no companion that has it, as when it
     * was replaced or its owner logged out in between, nothing is moved.
     */
    private void tidyNextTick(CompanionPack pack, HumanEntity viewer) {
        int queuedUnder = pack.number();
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (pack.number() != queuedUnder) {
                return;
            }
            try {
                companions.all().stream()
                        .filter(companion -> companion.pack() == pack)
                        .findFirst()
                        .ifPresent(companion -> companion.tidyPackFor(
                                viewer instanceof Player player ? new PlayerOwner(player) : null, queuedUnder));
            } finally {
                // The tidying may have given the owner an item outside our tick, or moved one in the pack.
                recordUnlessInDoubt(pack, viewer);
            }
        });
    }
}
