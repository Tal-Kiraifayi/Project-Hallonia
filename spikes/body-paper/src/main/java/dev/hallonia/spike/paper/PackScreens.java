package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.PutBack;
import java.util.List;
import java.util.function.Predicate;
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
            putOn(pack, held -> pack.wear(event.getSlot(), held), ItemPlaces.place("the cursor", event::getCursor,
                    event.getWhoClicked()::setItemOnCursor));
        } else if (!inPack && event.isShiftClick() && !pack.moves().inDoubt() && pack.hasFreeSlotFor(clicked)) {
            // As for a player: shift-clicking something wearable puts it straight on. Cancelled before the move: a move
            // that throws would else leave the game to make it a second time.
            event.setCancelled(true);
            putOn(pack, pack::wearIfFree,
                    ItemPlaces.place("the clicked slot", event::getCurrentItem, event::setCurrentItem));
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
        Bukkit.getScheduler().runTask(plugin, () -> companions.all().stream()
                .filter(companion -> companion.pack() == pack)
                .findFirst()
                .ifPresent(companion -> companion.tidyPackFor(
                        viewer instanceof Player player ? new PlayerOwner(player) : null, queuedUnder)));
    }
}
