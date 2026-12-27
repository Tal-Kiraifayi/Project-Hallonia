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
     * Clicks are reported before the items move, so one tick later the worn row is put right and the body
     * dressed from it. Anything that fits nowhere in the pack goes back to the person who put it there. A pack whose
     * companion was replaced in between is not touched, and no body is dressed from it: its tidying finds nothing to
     * do ({@link CompanionPack#tidy}) and no companion has its pack. Nor is one whose companion has left by itself in
     * between, also if it is back already: leaving did the tidying itself ({@link CompanionPack#number}).
     */
    /**
     * What fits nowhere in the pack goes to the person who put it there, else to the ground at their feet
     * ({@link GiveToOwner}). What nobody takes, as when another plugin refuses the drop, is handed to {@code keep}: the
     * companion that has this pack keeps it ({@link DemoCompanion#keepUntilThereIsRoom}), so that it is not lost.
     */
    static void handOut(List<ItemStack> homeless, Owner viewer, Consumer<String> log, Consumer<ItemStack> keep) {
        for (ItemStack piece : homeless) {
            GiveToOwner.give(viewer, piece, log).refused().forEach(keep);
        }
    }

    private void tidyNextTick(CompanionPack pack, HumanEntity viewer) {
        int queuedUnder = pack.number();
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (pack.number() != queuedUnder) {
                return;
            }
            List<ItemStack> homeless = pack.tidy();
            if (viewer instanceof Player player) {
                handOut(homeless, new PlayerOwner(player), line -> plugin.getLogger().info(line),
                        refused -> companions.all().stream().filter(companion -> companion.pack() == pack)
                                .forEach(companion -> companion.keepUntilThereIsRoom(refused)));
            }
            companions.all().stream()
                    .filter(companion -> companion.pack() == pack)
                    .forEach(DemoCompanion::dress);
        });
    }
}
