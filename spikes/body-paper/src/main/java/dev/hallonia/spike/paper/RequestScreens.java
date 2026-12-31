package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.DeathLines;
import dev.hallonia.spike.core.Presence;
import dev.hallonia.spike.core.Stock;
import dev.hallonia.spike.core.TickParts;
import dev.hallonia.spike.core.loop.TypedOrder;
import dev.hallonia.spike.paper.errand.RecipeBook;
import dev.hallonia.spike.paper.errand.SmeltErrand;
import dev.hallonia.spike.paper.pack.CompanionPack;
import dev.hallonia.spike.paper.player.PlayerOwner;
import dev.hallonia.spike.paper.work.Errand;
import dev.hallonia.spike.paper.world.LoadedColumn;
import dev.hallonia.spike.paper.world.Workplaces;
import io.papermc.paper.event.server.ServerResourcesReloadedEvent;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.logging.Level;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.Furnace;
import org.bukkit.entity.HumanEntity;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryInteractEvent;
import org.bukkit.event.inventory.TradeSelectEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.Merchant;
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
 * @platform.paper request-reach: the screen is opened only within {@link ScreenReaches}' distance and closed by a
 *     per-tick check when it is out of it; Player#closeInventory gives the slots back. Not tested on a server.
 * @platform.neoforge request-reach: no request screen is built, so no rule. Not built.
 * @platform.paper furnace-screen: Player.openInventory(the furnace's inventory) opens the real furnace
 *     screen from any distance. Untested.
 * @platform.neoforge furnace-screen: player.openMenu(the furnace block entity), which closes again beyond
 *     the block's reach unless the menu's distance check is relaxed. Not built.
 */
final class RequestScreens implements Listener {
    /** In a trade screen's own numbering, slots 0 and 1 take the price and slot 2 holds the result. */
    private static final int RESULT_SLOT = 2;

    /** A request screen, and the player it was opened for, who has it until its close event ({@link #onClose}). */
    private record Screen(RequestMenu menu, Merchant merchant, DemoCompanion companion, Player player) {
    }

    private final Plugin plugin;
    private final LoopCompanions loop;
    private final Map<UUID, Screen> open = new HashMap<>();

    private final CompanionRoster companions;
    /** The screens whose failed closing was logged, each once, until they close or are forgotten. */
    private final Set<Screen> failureLogged = Collections.newSetFromMap(new IdentityHashMap<>());

    RequestScreens(Plugin plugin, LoopCompanions loop, CompanionRoster companions) {
        this.plugin = plugin;
        this.loop = loop;
        this.companions = companions;
    }

    /**
     * Not while the companion stands still: the owner is told why. Not from beyond the reach of a chest either
     * ({@link ScreenReaches}, issue 115): "Ranger is too far away", the line the screen's own orders get.
     */
    void open(Player player, DemoCompanion companion) {
        if (companion.saysItStandsStill() || companion.refusesToMoveItems()) {
            return;
        }
        if (refusedAsDead(companion)) {
            return;
        }
        if (!ScreenReaches.covers(player, companion)) {
            player.sendMessage(Component.text(companion.unlessRefused(DeathLines.tooFarAwayLine(companion.name()))));
            return;
        }
        Stock ownerHolds = CompanionPack.stockOf(player.getInventory().getStorageContents());
        RequestMenu menu = RequestMenu.of(companion.name(), companion.pack(), ownerHolds, RecipeBook.ofServer());
        if (menu.offers().isEmpty()) {
            // "Right-click Ranger", not "them": straight after "logs, planks or ore", "them" would point at the logs.
            player.sendMessage(Component.text(companion.name() + " can make nothing from their pack or from what you"
                    + " carry. Put logs, planks or ore in their pack (right-click " + companion.name() + ") and ask again."));
            return;
        }
        Screen screen = new Screen(menu, menu.newMerchant(), companion, player);
        player.openMerchant(screen.merchant(), true);
        if (!showsMenuOf(screen)) {
            // Another plugin cancelled the opening: the game then answers the player's own view, not null. No screen
            // of ours is open, so none is recorded, and what is open instead is left alone.
            return;
        }
        open.put(player.getUniqueId(), screen);
    }

    /**
     * Before a companion is replaced: every request screen that was opened for it is forgotten and closed for its
     * player, each on its own, so that a hand-over clicked there afterwards cannot put the owner's items in a pack
     * nobody has. The same as a companion leaves by itself. A screen that did not close is not forgotten: the game
     * would take the next click on it for a trade, and here it is refused ({@link CompanionPack#takesNothing}).
     */
    void closeScreensOf(DemoCompanion old) {
        closeScreens(screen -> screen.companion == old);
    }

    /**
     * After the server's data has been reloaded: every request screen lists what the recipes from before could make, so
     * each is closed, as above. The game gives back what lies in a closed screen's slots (known issue HAL-DEF-17).
     */
    @EventHandler
    public void onServerReloaded(ServerResourcesReloadedEvent event) {
        closeScreens(screen -> true);
    }

    /**
     * Every tick: a screen whose owner or companion has gone out of reach, or whose companion has no body or is dead,
     * closes the way {@link #closeScreensOf} closes one: {@code closeInventory}, so that the game gives back what lies
     * in its slots, as when the owner closes it. This class moves no item. A screen that will not close stays recorded
     * and is tried again each tick; each screen's failure is logged once, with its exception (so a screen that
     * cannot be closed neither floods the log nor keeps the tick's other steps from running).
     */
    void closeScreensOutOfReach() {
        failureLogged.removeIf(screen -> !open.containsValue(screen));
        for (Map.Entry<UUID, Screen> entry : List.copyOf(open.entrySet())) {
            Screen screen = entry.getValue();
            try {
                if (ScreenReaches.keepsOpen(screen.player(), screen.companion())) {
                    continue;
                }
                closeIfStillShown(entry.getKey(), screen);
            } catch (RuntimeException failed) {
                if (failureLogged.add(screen)) {
                    plugin.getLogger().log(Level.WARNING, "a request screen out of reach could not be closed;"
                            + " it is tried again each tick", failed);
                }
            }
        }
    }

    /**
     * The first throw goes on, after the rest were closed. A screen that did not close is not forgotten.
     */
    private void closeScreens(Predicate<Screen> which) {
        TickParts parts = new TickParts();
        for (Map.Entry<UUID, Screen> entry : List.copyOf(open.entrySet())) {
            if (which.test(entry.getValue())) {
                parts.run(() -> closeIfStillShown(entry.getKey(), entry.getValue()));
            }
        }
        parts.finish();
    }

    /**
     * Closes the player's open view only if it is this menu's: when it is another (a chest another plugin opened
     * instead), the entry is forgotten and nothing is closed. Only the entry that was looked at is removed.
     */
    private boolean closeIfStillShown(UUID owner, Screen screen) {
        boolean shown = showsMenuOf(screen);
        if (shown) {
            screen.player().closeInventory();
        }
        open.remove(owner, screen);
        return shown;
    }

    private static boolean showsMenuOf(Screen screen) {
        return screen.player().getOpenInventory().getTopInventory() instanceof MerchantInventory slots
                && slots.getMerchant() == screen.merchant();
    }

    /** The merchant this player's screen was opened with; null for none. For the checks of issue 115. */
    Merchant merchantOf(HumanEntity who) {
        Screen screen = screenOf(who);
        return screen == null ? null : screen.merchant();
    }

    /**
     * The one place for a dead companion's refusal: the owner is told what {@code come} tells them while the companion
     * is dead (the owner's own DeathLines, 2026-12-07), and no screen opens, since it would close at the next tick.
     */
    private static boolean refusedAsDead(DemoCompanion companion) {
        return companion.tellsItIsDead();
    }

    /** The screen opened for this very player; null for none, and for an older login of the same owner's. */
    private Screen screenOf(HumanEntity who) {
        Screen screen = open.get(who.getUniqueId());
        return screen != null && screen.player() == who ? screen : null;
    }

    /**
     * Its companion has left by itself, or the screen is one an older login never closed: the companion serves the
     * present login by then, whose record an order from here would write. Or the companion stands still.
     */
    private boolean ordersNothing(Screen screen) {
        return screen.companion.pack().movesNothing() || !companions.isThePresentLogin(screen.player());
    }

    @EventHandler
    public void onLineChosen(TradeSelectEvent event) {
        Screen screen = screenOf(event.getWhoClicked());
        if (screen == null || !(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        if (ordersNothing(screen)) {
            event.setCancelled(true);
            return;
        }
        screen.menu.choose(event.getIndex()).ifPresent(errand -> {
            event.setCancelled(true);
            ask(player, screen, () -> Optional.of(errand));
        });
    }

    @EventHandler
    public void onResultClicked(InventoryClickEvent event) {
        Screen screen = screenOf(event.getWhoClicked());
        if (screen != null && event.getInventory() instanceof MerchantInventory && ordersNothing(screen)) {
            event.setCancelled(true);
            return;
        }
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
        ask(player, screen, () -> handedOver(player, screen, chosen, tradeSlots));
    }

    /** Its slots take no drag either while the companion stands still. */
    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        refusesWhileItStandsStill(event);
    }

    /**
     * Asked again at the last priority at which a handler may change anything, as {@link PackScreens} does: a handler
     * since NORMAL may have lifted our cancel, and the game would then move the owner's items into the two slots or
     * make the trade itself, with no order given and no record written. A handler after this one at HIGHEST, or one at
     * MONITOR, is the case left open.
     */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onLineChosenLast(TradeSelectEvent event) {
        refusesWhileItStandsStill(event);
    }

    /** As {@link #onLineChosenLast}, for a click on any of the screen's slots. */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onClickLast(InventoryClickEvent event) {
        refusesWhileItStandsStill(event);
    }

    /** As {@link #onLineChosenLast}, for a drag. */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onDragLast(InventoryDragEvent event) {
        refusesWhileItStandsStill(event);
    }

    private void refusesWhileItStandsStill(InventoryInteractEvent event) {
        Screen screen = screenOf(event.getWhoClicked());
        if (screen != null && event.getInventory() instanceof MerchantInventory
                && screen.companion.standstill().isPresent()) {
            event.setCancelled(true);
        }
    }

    /** The owner's items handed over for the line clicked, and its errand; or why not, told to the owner, and nothing. */
    private static Optional<Errand> handedOver(Player player, Screen screen, MerchantRecipe chosen,
                                               MerchantInventory tradeSlots) {
        return switch (screen.menu.handOver(chosen.getResult().getType(), tradeSlots, screen.companion.pack(),
                screen.companion::roomForAnErrand)) {
            case RequestMenu.HandOver.Accepted accepted -> Optional.of(accepted.errand());
            case RequestMenu.HandOver.Refused refused -> {
                player.sendMessage(Component.text(refused.why()));
                yield Optional.empty();
            }
            case RequestMenu.HandOver.RefusedAndTold ignored -> Optional.empty();
        };
    }

    @EventHandler
    public void onClose(InventoryCloseEvent event) {
        Screen screen = screenOf(event.getPlayer());
        if (screen != null && event.getInventory() instanceof MerchantInventory slots
                && slots.getMerchant() == screen.merchant()) {
            open.remove(event.getPlayer().getUniqueId(), screen);
        }
    }

    /**
     * The one point every order of the screen passes through, a line chosen or a hand-over on the result slot. While the
     * companion is away, their body gone with an unloaded area, it is answered as the typed word it stands for is then:
     * "Ranger is too far away", and nothing is handed over or asked (the Epic 0 design, decision 37; the loop contract,
     * section 3, the row {@code refused_unloaded}). Otherwise the order is the typed {@code craft} or {@code smelt} it is
     * ({@link Errand#orderWord}), weighed by the same triage table and noted to the AI loop by the same rule as that word
     * typed ({@link LoopCompanions#ownerOrdered}): taken on, it raises the version and does to queued events what a typed
     * order does (contract, section 6; N11). A screen may not be closed from inside one of its own events, so that waits
     * for the next tick. A hand-over asks first whether the backlog has room ({@link DemoCompanion#roomForAnErrand}),
     * the same rule that refuses the errand, so that a refused one moves no items; a refused smelt opens no furnace,
     * nor does one whose companion stands still by the next tick.
     * What waits for the next tick is dropped if the companion has left by itself in between, also if it is back
     * already: leaving closed the screen and dropped the job ({@link CompanionPack#number}). So it is with items in
     * doubt: the job is over, and the screen stays as the owner has it.
     *
     * @param order the errand the screen's action makes, run only if the companion is there; empty if it made none
     */
    private void ask(Player player, Screen screen, Supplier<Optional<Errand>> order) {
        DemoCompanion companion = screen.companion();
        if (!ScreenReaches.covers(player, companion)) {
            player.sendMessage(Component.text(companion.unlessRefused(DeathLines.tooFarAwayLine(companion.name()))));
            return;
        }
        try {
            order.get().ifPresent(errand -> {
                Optional<TypedOrder> taken = companion.take(errand);
                loop.ownerOrdered(player.getUniqueId(), taken);
                int orderedUnder = companion.pack().number();
                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (companion.pack().number() != orderedUnder || companion.pack().takesNothing()
                            || companion.pack().moves().inDoubt()) {
                        return;
                    }
                    // The same test as the tick's closing: only this screen is closed. If the tick closed it already
                    // and the owner has something else open (a chest), that stays, and no furnace is shown over it.
                    if (!closeIfStillShown(player.getUniqueId(), screen)) {
                        return;
                    }
                    // A refused smelt has no furnace to show: the companion is not going to use one. Nor is one that
                    // stands still by now, also if closing the screen is what began that.
                    if (taken.isPresent() && errand instanceof SmeltErrand && companion.standstill().isEmpty()) {
                        showFurnace(player, companion);
                    }
                });
            });
        } finally {
            // The items leave the request slots now and the screen closes a tick later: a save in between must not
            // find them nowhere (section 10.4, the rule's list).
            companions.recordNow(player.getUniqueId());
        }
    }

    /**
     * The furnace the companion is about to use: the one nearest to them. Nothing, if their body has gone with its area
     * since the order: there is no body to stand beside.
     */
    private void showFurnace(Player player, DemoCompanion companion) {
        // A companion replaced since the order has no body: the one in its place was not given this errand.
        Mannequin body = companion.body();
        if (companion.presence() == Presence.AWAY || body == null) {
            return;
        }
        Block nearest = Workplaces.nearest(body.getLocation(), Material.FURNACE);
        // Asked before it opens, in the owner's name; a refusal is silent here, as the smelt asks again on arrival and
        // tells the owner once for the job.
        if (nearest == null) {
            return;
        }
        Inventory viewBefore = player.getOpenInventory().getTopInventory();
        if (new PlayerOwner(player).protectedPlaces().mayUse(nearest) && stillAsOnAsking(player, nearest, viewBefore)
                && nearest.getState(false) instanceof Furnace furnace) {
            player.openInventory(furnace.getInventory());
        }
    }

    /**
     * Another plugin's listener ran inside the question: it may have taken the furnace or its chunk away, opened a chest
     * for the player, or the player may have left and come back. Then nothing opens over what is there now. The view is
     * the same only if it shows the same inventory: a plugin's own screen can have the kind and size of the one before.
     *
     * @platform.paper same-screen: Inventory#equals, which for the server's own class compares the container behind it
     *     (CraftInventory, read in 26.3 build 273); the wrapper around it may be a new one each time.
     * @platform.neoforge same-screen: ServerPlayer.containerMenu is one object while a screen is open. Not built.
     */
    private boolean stillAsOnAsking(Player player, Block furnace, Inventory viewBefore) {
        return LoadedColumn.isLoaded(furnace) && furnace.getType() == Material.FURNACE
                && companions.isThePresentLogin(player)
                && player.getOpenInventory().getTopInventory().equals(viewBefore);
    }
}
