package dev.hallonia.spike.paper;

import java.util.List;
import java.util.function.Consumer;
import org.bukkit.Bukkit;
import org.bukkit.entity.HumanEntity;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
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

    @EventHandler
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
        if (inPack && CompanionPack.isMarker(clicked)) {
            // A marker never moves. Clicking one with an item in hand puts that item there, if it belongs there.
            event.setCancelled(true);
            ItemStack held = event.getCursor();
            if (held != null && !held.getType().isAir() && pack.wear(event.getSlot(), held.clone())) {
                event.getWhoClicked().setItemOnCursor(null);
            }
        } else if (!inPack && event.isShiftClick() && clicked != null && pack.wearIfFree(clicked.clone())) {
            // As for a player: shift-clicking something wearable puts it straight on.
            event.setCancelled(true);
            event.setCurrentItem(null);
        }
        tidyNextTick(pack, event.getWhoClicked());
    }

    @EventHandler
    public void onPackDrag(InventoryDragEvent event) {
        if (event.getInventory().getHolder() instanceof CompanionPack pack) {
            if (pack.takesNothing()) {
                event.setCancelled(true);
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
     * What fits nowhere in the pack goes to the person who put it there, else to the ground at their feet
     * ({@link GiveToOwner}). What nobody takes, as when another plugin refuses the drop, is handed to {@code keep}: the
     * companion that has this pack keeps it ({@link DemoCompanion#keepUntilThereIsRoom}), so that it is not lost.
     * Returns what could not be kept either, or null: that part stays in its slot.
     */
    static ItemStack handOut(ItemStack piece, Owner viewer, Consumer<String> log, Consumer<ItemStack> keep) {
        return kept(GiveToOwner.give(viewer, piece, log).refused(), keep);
    }

    /**
     * Hands each refused part to {@code keep}; what cannot be kept (it throws) is the answer, as one stack: it stays in
     * the slot it lay in. Null if all was kept.
     */
    private static ItemStack kept(List<ItemStack> refused, Consumer<ItemStack> keep) {
        ItemStack stays = null;
        for (ItemStack part : refused) {
            try {
                keep.accept(part);
            } catch (RuntimeException cannotKeep) {
                stays = stays == null ? part.clone() : stays.asQuantity(stays.getAmount() + part.getAmount());
            }
        }
        return stays;
    }

    /**
     * The tidying of one pack, as the next tick does it: a pack whose companion was replaced or has left in between
     * ({@code number} no longer the one queued under) is not touched. Each piece that fits nowhere in the pack is
     * handed out before the next is touched: to {@code viewer}, or, with no viewer to give to (not a player), to
     * {@code keep} at once. What {@code keep} cannot keep stays in its slot. Then {@code dress} runs, also if the
     * tidying threw: what threw leaves its piece in its slot.
     */
    static void tidyNow(CompanionPack pack, int queuedUnder, Owner viewer, Consumer<String> log,
                        Consumer<ItemStack> keep, Runnable dress) {
        if (pack.number() != queuedUnder) {
            return;
        }
        try {
            pack.tidy(piece -> viewer == null ? kept(List.of(piece), keep) : handOut(piece, viewer, log, keep));
        } finally {
            dress.run();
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
        Bukkit.getScheduler().runTask(plugin, () -> tidyNow(pack, queuedUnder,
                viewer instanceof Player player ? new PlayerOwner(player) : null,
                line -> plugin.getLogger().info(line), piece -> keepWithTheCompanion(pack, piece),
                () -> companions.all().stream().filter(companion -> companion.pack() == pack)
                        .forEach(DemoCompanion::dress)));
    }

    /** The companion that has the pack keeps it; with none, it throws, and the piece stays in the slot it lay in. */
    private void keepWithTheCompanion(CompanionPack pack, ItemStack piece) {
        List<DemoCompanion> holders = companions.all().stream().filter(companion -> companion.pack() == pack).toList();
        if (holders.isEmpty()) {
            throw new IllegalStateException("no companion has this pack, so " + piece + " stays in the slot it lay in");
        }
        holders.forEach(companion -> companion.keepUntilThereIsRoom(piece));
    }
}
