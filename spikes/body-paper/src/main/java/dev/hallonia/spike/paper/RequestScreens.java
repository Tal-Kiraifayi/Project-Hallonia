package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.Stock;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.Furnace;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.TradeSelectEvent;
import org.bukkit.inventory.MerchantInventory;
import org.bukkit.inventory.MerchantRecipe;
import org.bukkit.plugin.Plugin;

/**
 * Opens the request screen for a player and turns what they do on it into errands. See {@link RequestMenu}
 * for what the screen means. Every request closes the screen: the list was made from the pack as it was,
 * and the companion is about to change it.
 *
 * <p>After a request to smelt, the furnace's own screen opens for the owner, so that they can add material
 * or fuel of their own while the companion works at it. An unmodded client shows one container beside the
 * player's inventory, so the companion's pack cannot be on that screen as well: it is the pack screen, the
 * request screen and the furnace screen in turn.
 *
 * @platform.paper request-choice: TradeSelectEvent reports the line a player picks in a trade list, before
 *     the game moves any items; cancelling it leaves the trade slots alone. A click on the result is an
 *     InventoryClickEvent on raw slot 2, cancelled so that nothing is bought. A refused hand-over is
 *     answered with a chat line that says why. No client has clicked it yet. Read from code.
 * @platform.neoforge request-choice: The select-trade packet calls MerchantMenu.setSelectionHint and
 *     tryMoveItems with no event, so a menu subclass has to report the choice; a result slot subclass
 *     refuses the take. Not built.
 * @platform.paper furnace-screen: Player.openInventory(the furnace's inventory) opens the real furnace
 *     screen from any distance. Untested.
 * @platform.neoforge furnace-screen: player.openMenu(the furnace block entity), which closes again beyond
 *     the block's reach unless the menu's distance check is relaxed. Not built.
 */
final class RequestScreens implements Listener {
    /** In a trade screen's own numbering, slots 0 and 1 take the price and slot 2 holds the result. */
    private static final int RESULT_SLOT = 2;

    private record Screen(RequestMenu menu, DemoCompanion companion) {
    }

    private final Plugin plugin;
    private final LoopCompanions loop;
    private final Map<UUID, Screen> open = new HashMap<>();

    RequestScreens(Plugin plugin, LoopCompanions loop) {
        this.plugin = plugin;
        this.loop = loop;
    }

    void open(Player player, DemoCompanion companion) {
        Stock ownerHolds = Items.stockOf(player.getInventory().getStorageContents());
        RequestMenu menu = RequestMenu.of(companion.pack(), ownerHolds, RecipeBook.ofServer());
        if (menu.offers().isEmpty()) {
            player.sendMessage(Component.text(DemoCompanion.NAME + " can make nothing from its pack or from what you"
                    + " carry. Put logs, planks or ore in its pack (right-click it) and ask again."));
            return;
        }
        player.openMerchant(menu.merchant(), true);
        open.put(player.getUniqueId(), new Screen(menu, companion));
    }

    @EventHandler
    public void onLineChosen(TradeSelectEvent event) {
        Screen screen = open.get(event.getWhoClicked().getUniqueId());
        if (screen == null || !(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        screen.menu.choose(event.getIndex()).ifPresent(errand -> {
            event.setCancelled(true);
            if (screen.companion.presence() == DemoCompanion.Presence.AWAY) {
                // The screen was open when the body went: the line is the typed word it stands for, so it is answered as
                // that word is while the companion is away, and nothing is asked (the Epic 0 design, decision 37).
                player.sendMessage(Component.text(DemoCompanion.tooFarAwayLine()));
                return;
            }
            ask(player, screen.companion, errand);
        });
    }

    @EventHandler
    public void onResultClicked(InventoryClickEvent event) {
        Screen screen = open.get(event.getWhoClicked().getUniqueId());
        if (screen == null || event.getRawSlot() != RESULT_SLOT
                || !(event.getInventory() instanceof MerchantInventory tradeSlots)
                || !(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        event.setCancelled(true);
        MerchantRecipe chosen = tradeSlots.getSelectedRecipe();
        if (chosen == null) {
            // The result slot is empty: there was nothing to click.
            return;
        }
        switch (screen.menu.handOver(chosen.getResult().getType(), tradeSlots, screen.companion.pack())) {
            case RequestMenu.HandOver.Accepted accepted -> ask(player, screen.companion, accepted.errand());
            case RequestMenu.HandOver.Refused refused -> player.sendMessage(Component.text(refused.why()));
        }
    }

    @EventHandler
    public void onClose(InventoryCloseEvent event) {
        if (event.getInventory() instanceof MerchantInventory) {
            open.remove(event.getPlayer().getUniqueId());
        }
    }

    /**
     * The order a line stands for: the typed {@code craft} or {@code smelt} it is ({@link Errand#orderWord}), weighed by the
     * same triage table and noted to the AI loop by the same rule as that word typed ({@link LoopCompanions#ownerOrdered}):
     * taken on, it raises the version and does to queued events what a typed order does (contract, section 6; N11). A
     * screen may not be closed from inside one of its own events, so that waits for the next tick.
     */
    private void ask(Player player, DemoCompanion companion, Errand errand) {
        loop.ownerOrdered(player.getUniqueId(), errand.orderWord(), companion.start(errand));
        Bukkit.getScheduler().runTask(plugin, () -> {
            player.closeInventory();
            if (errand instanceof SmeltErrand) {
                showFurnace(player, companion);
            }
        });
    }

    /** The furnace the companion is about to use: the one nearest to it. */
    private static void showFurnace(Player player, DemoCompanion companion) {
        Block nearest = Workplaces.nearest(companion.body().getLocation(), Material.FURNACE);
        if (nearest != null && nearest.getState(false) instanceof Furnace furnace) {
            player.openInventory(furnace.getInventory());
        }
    }
}
