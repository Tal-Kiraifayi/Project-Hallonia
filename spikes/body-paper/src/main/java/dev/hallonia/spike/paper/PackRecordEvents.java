package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.BoundedLog;
import dev.hallonia.spike.core.ComesIntoPack;
import dev.hallonia.spike.core.SlotExchange;
import io.papermc.paper.event.player.PlayerInventorySlotChangeEvent;
import java.util.HashSet;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Supplier;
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
import org.bukkit.inventory.PlayerInventory;

/**
 * The moments of section 3 of the stored-record page at which the record is written while the pack's window is open
 * (step 3 of the fix for #434): when a slot of the owner's inventory has changed, when they drop an item, when the
 * window closes. The slot change and the close are at {@code LOWEST} and change nothing. The drop is heard at
 * {@code MONITOR}, if it was not cancelled. The two keys that exchange a slot of the pack with a place of the owner's,
 * the off-hand key and a number key, are never left to the game: the exchange is made here at {@code HIGHEST}, only if
 * nobody cancelled the click, each place written once ({@link SlotExchange}; UNKNOWN is possible) and the record
 * written at once ({@link #exchange}).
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
 *     at EventPriority.LOWEST, MONITOR for the drop. The classes and their order are read in the API of 26.3 build
 *     273; the order of events within one packet (page, fact P13) is Hypothesis until the shadow's checks have run on
 *     a server.
 * @platform.neoforge pack-window-writes: Not built.
 * @platform.paper pack-key-exchange: InventoryClickEvent of ClickType SWAP_OFFHAND or NUMBER_KEY over the pack,
 *     cancelled and made here at EventPriority.HIGHEST with setCurrentItem and the owner's PlayerInventory. What the
 *     game's own exchange does in each case, and that the client is sent the slots after a cancelled click, is
 *     Hypothesis: not read in the game's source for this.
 * @platform.neoforge pack-key-exchange: Not built.
 */
final class PackRecordEvents implements Listener {
    private final CompanionRoster companions;
    private final BoundedLog log;
    /** The owners whose key's exchange is being made: a callback in the middle of it writes nothing for them. */
    private final Set<UUID> moving = new HashSet<>();

    PackRecordEvents(CompanionRoster companions, BoundedLog log) {
        this.companions = companions;
        this.log = log;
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
     * this window shows).
     */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onOffHandKey(InventoryClickEvent event) {
        if (isOverThePack(event, ClickType.SWAP_OFFHAND) && event.getWhoClicked() instanceof Player player) {
            PlayerInventory inventory = player.getInventory();
            CompanionPack pack = (CompanionPack) event.getInventory().getHolder();
            exchange(event, player, new Place(inventory::getItemInOffHand, inventory::setItemInOffHand),
                    (fromOffHand, inSlot) -> refusalOfAKey(pack, fromOffHand, inSlot, pack::refusalFor));
        }
    }

    /**
     * A number key over a slot of the pack. The game announces the hotbar slot only if it differs from before the click
     * (page, fact P13), so with a stack that another plugin changed inside the click's own event the record was behind
     * when the packet was done. Made here, both places are read as they are now and written as they are left.
     */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onNumberKey(InventoryClickEvent event) {
        if (isOverThePack(event, ClickType.NUMBER_KEY) && event.getWhoClicked() instanceof Player player) {
            PlayerInventory inventory = player.getInventory();
            CompanionPack pack = (CompanionPack) event.getInventory().getHolder();
            int button = event.getHotbarButton();
            if (!isAHotbarButton(button)) {
                // Paper documents -1 even for a number key (off hand), and a constructed event may carry 9: no slot of
                // the owner's is read or written for either, and the click is cancelled so that the game does not
                // make it either.
                event.setCancelled(true);
                return;
            }
            exchange(event, player, new Place(() -> inventory.getItem(button), item -> inventory.setItem(button, item)),
                    (fromHotbar, inSlot) -> refusalOfAKey(pack, fromHotbar, inSlot,
                            (incoming, displaced) -> refusalOfANumberKey(pack, incoming, displaced)));
        }
    }

    /** Only the nine hotbar slots, 0 to 8, are a number key's exchange; the range test is here for a unit test. */
    static boolean isAHotbarButton(int button) {
        return button >= 0 && button <= 8;
    }

    /**
     * The game never makes these two exchanges itself. Not cancelled here means that a handler after ours at HIGHEST
     * lifted our cancel, or lifted at HIGHEST the one of a handler before ours: the game would exchange the two places
     * back, or exchange them with no door asked and no record written.
     *
     * <p><b>A written exception to Paper's rule that a MONITOR handler changes nothing.</b> This one cancels again, at
     * MONITOR. Why: without it, a handler that lifts our cancel after us at HIGHEST makes the game exchange the two
     * places a second time, unseen by the record. Limits: it cannot take back what another MONITOR handler decided
     * before it, and a lift at MONITOR after this one stays open. Look again when the shadow becomes the live record.
     * It is not watching; it puts back a decision already made. Design page:
     * docs/companion-persistence-stored-record.md.
     *
     * @platform.paper key-recancel-at-monitor: departs from the rule that a MONITOR handler changes nothing (Paper
     *     26.3, EventPriority.MONITOR): the click is cancelled again at MONITOR if a later HIGHEST handler lifted it.
     *     Whether a MONITOR handler after this one sees the click cancelled is Hypothesis until the check has run.
     * @platform.neoforge key-recancel-at-monitor: Not built.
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
     * this window shows).
     */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onOffHandKey(InventoryClickEvent event) {
        if (isOverThePack(event, ClickType.SWAP_OFFHAND) && event.getWhoClicked() instanceof Player player) {
            PlayerInventory inventory = player.getInventory();
            CompanionPack pack = (CompanionPack) event.getInventory().getHolder();
            exchange(event, player, new Place(inventory::getItemInOffHand, inventory::setItemInOffHand),
                    (fromOffHand, inSlot) -> refusalOfAKey(pack, fromOffHand, inSlot, pack::refusalFor));
        }
    }

    /**
     * A number key over a slot of the pack. The game announces the hotbar slot only if it differs from before the click
     * (page, fact P13), so with a stack that another plugin changed inside the click's own event the record was behind
     * when the packet was done. Made here, both places are read as they are now and written as they are left.
     */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onNumberKey(InventoryClickEvent event) {
        if (isOverThePack(event, ClickType.NUMBER_KEY) && event.getWhoClicked() instanceof Player player) {
            PlayerInventory inventory = player.getInventory();
            CompanionPack pack = (CompanionPack) event.getInventory().getHolder();
            int button = event.getHotbarButton();
            if (!isAHotbarButton(button)) {
                // Paper documents -1 even for a number key (off hand), and a constructed event may carry 9: no slot of
                // the owner's is read or written for either, and the click is cancelled so that the game does not
                // make it either.
                event.setCancelled(true);
                return;
            }
            exchange(event, player, new Place(() -> inventory.getItem(button), item -> inventory.setItem(button, item)),
                    (fromHotbar, inSlot) -> refusalOfAKey(pack, fromHotbar, inSlot,
                            (incoming, displaced) -> refusalOfANumberKey(pack, incoming, displaced)));
        }
    }

    /** Only the nine hotbar slots, 0 to 8, are a number key's exchange; the range test is here for a unit test. */
    static boolean isAHotbarButton(int button) {
        return button >= 0 && button <= 8;
    }

    /**
     * The game never makes these two exchanges itself. Not cancelled here means that a handler after ours at HIGHEST
     * lifted our cancel, or lifted at HIGHEST the one of a handler before ours: the game would exchange the two places
     * back, or exchange them with no door asked and no record written. MONITOR is for watching; this only puts back a
     * decision that was already made. A handler that lifts it at MONITOR after this one is the case left open.
     */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onKeyLeftToTheGame(InventoryClickEvent event) {
        if (isOverThePack(event, ClickType.SWAP_OFFHAND) || isOverThePack(event, ClickType.NUMBER_KEY)) {
            event.setCancelled(true);
        }
    }

    /** The owner's side of a key's exchange, the off hand or a hotbar slot; what is put there is a copy. */
    private record Place(Supplier<ItemStack> read, Consumer<ItemStack> write) implements SlotExchange.Place<ItemStack> {
        @Override
        public ItemStack now() {
            return read.get();
        }

        @Override
        public void put(ItemStack item) {
            write.accept(copyOf(item));
        }
    }

    /**
     * The exchange of the clicked slot of the pack with a place of the owner's, made whole here, the game's own
     * cancelled. It is done at HIGHEST, the last priority at which a handler may change anything, and only if nobody
     * before it cancelled the click: MONITOR is for watching, and a watcher may already have seen the click as it was.
     * The door is asked right here, with the two values as they are now, since a handler before this one may have
     * replaced either. Nothing is written while the exchange is made, and each place is written once and read again;
     * UNKNOWN can leave a stack twice or gone, in play and not only in the file
     * ({@link SlotExchange}); then the record is written with the slots as they really are, whatever came of it.
     *
     * @param refusal what comes into the pack and what it takes out, to why it may not; null if it may
     */
    private void exchange(InventoryClickEvent event, Player player, Place owners, Refusal refusal) {
        CompanionPack pack = (CompanionPack) event.getInventory().getHolder();
        if (pack.takesNothing() || !companions.ownsPack(player, pack)) {
            // PackScreens cancels such a click first (PackScreens.java:94) and refuses it by itself; the guard stays
            // because which of two HIGHEST handlers of ours runs first is not defined, and this one must exchange
            // nothing for someone else's view or a shut pack in either order.
            event.setCancelled(true);
            return;
        }
        if (CompanionPack.isMarker(event.getCurrentItem())) {
            // PackScreens' own case: it cancels the click, and puts on what is on the cursor.
            return;
        }
        event.setCancelled(true);
        ItemStack inSlot = copyOf(event.getCurrentItem());
        ItemStack ownersItem = copyOf(owners.now());
        if (inSlot == null && ownersItem == null) {
            return;
        }
        String why = refused(refusal, ownersItem, inSlot);
        if (why != null) {
            PackScreens.tellWhy(player, why);
            return;
        }
        SlotExchange.Outcome outcome;
        moving.add(player.getUniqueId());
        try {
            outcome = SlotExchange.make(new Place(event::getCurrentItem, event::setCurrentItem), inSlot, owners,
                    ownersItem, PackRecordEvents::isSame);
        } finally {
            moving.remove(player.getUniqueId());
        }
        companions.recordNow(player.getUniqueId());
        if (outcome != SlotExchange.Outcome.EXCHANGED) {
            // Not which write threw: SlotExchange answers with what the places hold, and says nothing of why.
            log.once("key-exchange-" + player.getUniqueId() + "-" + outcome,
                    "a key's exchange of slot " + event.getSlot() + " of the pack with the " + event.getClick()
                            + " key of owner " + player.getUniqueId() + " ended " + outcome
                            + (outcome == SlotExchange.Outcome.UNKNOWN
                                    ? ": a stack may be twice or gone, recorded as it stands; stop the companion"
                                    + " before live use (as pull request 452 does for items in doubt)" : ""));
        }
    }

    /** Why this may not come in for that, a line for the owner; null if it may. */
    @FunctionalInterface
    interface Refusal {
        String why(ItemStack incoming, ItemStack displaced);
    }

    /** The door contains its own throws and lets the item in; one that got out all the same is taken alike. */
    private static String refused(Refusal refusal, ItemStack incoming, ItemStack displaced) {
        try {
            return refusal.why(incoming, displaced);
        } catch (RuntimeException threw) {
            return null;
        }
    }

    /** What one slot of the pack holds comes first, for both keys: a larger stack than it holds is not taken in. */
    static String refusalOfAKey(CompanionPack pack, ItemStack incoming, ItemStack displaced, Refusal rest) {
        if (incoming != null && incoming.getAmount()
                > Math.min(incoming.getMaxStackSize(), pack.getInventory().getMaxStackSize())) {
            return Toolbelt.name(incoming) + " is a larger stack than one slot holds, so it is not taken in.";
        }
        return rest.why(incoming, displaced);
    }

    /**
     * The door, for what comes in by a number key ({@link ComesIntoPack}); {@link #refusalOfAKey} asks first what the
     * slot can hold: the game puts in as much of a larger stack as fits and leaves or gives back the rest, a move of
     * parts that is not made here, for either key.
     */
    private static String refusalOfANumberKey(CompanionPack pack, ItemStack fromHotbar, ItemStack inSlot) {
        return ComesIntoPack.of(ComesIntoPack.Click.NUMBER_KEY, true, inSlot, null, fromHotbar, Items::isNothing,
                Items::isBundle).map(move -> pack.refusalFor(move.incoming(), move.displaced())).orElse(null);
    }

    /** A copy that no write to the slot can change; null for nothing. */
    private static ItemStack copyOf(ItemStack item) {
        return Items.isNothing(item) ? null : item.clone();
    }

    /** The same in every way; an empty slot reads as null in one place and as an empty stack in another. */
    private static boolean isSame(ItemStack one, ItemStack other) {
        return Items.isNothing(one) ? Items.isNothing(other) : Objects.equals(one, other);
    }

    private static boolean isOverThePack(InventoryClickEvent event, ClickType key) {
        return event.getClick() == key
                && event.getInventory().getHolder() instanceof CompanionPack
                && event.getClickedInventory() == event.getInventory();
    }
}
