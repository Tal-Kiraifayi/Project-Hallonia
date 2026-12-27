package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.ComesIntoPack;
import dev.hallonia.spike.core.DragImage;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Supplier;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.entity.HumanEntity;
import org.bukkit.entity.Mannequin;
import org.bukkit.event.Cancellable;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;

/**
 * The pack and request screens: which click opens which, and what the pack screen allows.
 *
 * <p>Section 10.4 of the stored-record page: a click or a drag that puts something into the pack is written before the
 * game moves anything. If that write isn't held, it is cancelled and nothing has moved; one that throws after the move
 * freezes the record, and that move alone is in doubt. A record that is a shadow holds nothing back
 * ({@link CompanionRoster#letsMoveOn}).
 *
 * <p><b>A written exception to Paper's rule that a MONITOR handler changes nothing,</b> as the keys' is
 * ({@link PackRecordEvents#onKeyLeftToTheGame}): a click or a drag is cancelled at MONITOR too, if the companion stands
 * still by then or if the write there isn't held. Why: a click that takes something out has its only write before the
 * move there, and a handler after ours at HIGHEST may have lifted our cancel; the game would then move an item that no
 * record follows. Limit: a lift at MONITOR after ours stays open.
 *
 * @platform.paper standstill-recancel-at-monitor: InventoryClickEvent#setCancelled and InventoryDragEvent#setCancelled
 *     at EventPriority.MONITOR, only over a live record. Hypothesis: the checks of a standstill ran once, and no
 *     fault of this place has been shown yet.
 * @platform.neoforge standstill-recancel-at-monitor: Not built.
 */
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
        if (companion == null || !companions.isThePresentLogin(event.getPlayer()) || !companion.hasBody(clicked)) {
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
            companion.showsItsPackTo(event.getPlayer());
        }
    }

    /**
     * Whether no click may be, whoever makes it: its companion was replaced, has left or stands still. The one answer
     * for the click's three handlers, and the place for the one click a pack that stands still is to allow later: a
     * whole piece taken with an empty cursor, if {@code RecordKeeper#goesOut} lets it out (section 3 of the page;
     * slice 7, not built: it needs the click's event here). Until then it takes none.
     */
    private static boolean takesNoClick(CompanionPack pack) {
        return pack.movesNothing();
    }

    /** A click already cancelled by an earlier handler is left alone: nothing is worn, moved or written for it. */
    @EventHandler(ignoreCancelled = true)
    public void onPackClick(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder() instanceof CompanionPack pack)) {
            return;
        }
        if (takesNoClick(pack)) {
            // Its companion was replaced, and what it held is the new one's, or it has left, or stands still.
            event.setCancelled(true);
            return;
        }
        if (ownerOf(event.getWhoClicked(), pack) == null) {
            // Someone else's view of this pack (another plugin opened it): nothing of it may move, ours is theirs only.
            event.setCancelled(true);
            return;
        }
        // The size limit is judged once, at HIGHEST ({@link #onPackClickLast}), with what the click is by then: a
        // handler since here may have changed the stack, and one that cancelled us would hide it from that question.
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
        if (takesNoClick(pack) || ownerOf(event.getWhoClicked(), pack) == null) {
            // Asked again: a handler since NORMAL may have lifted the cancel of a shut pack or someone else's view, and
            // the game would then move the item with no door asked and no record written.
            event.setCancelled(true);
            return;
        }
        if (event.getClick() == ClickType.NUMBER_KEY && !PackRecordEvents.isAHotbarButton(event.getHotbarButton())) {
            // -1 (Paper documents it even for a number key) or 9: no hotbar slot, so no slot is read, worn or moved.
            event.setCancelled(true);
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
                    companions.recordNow(event.getWhoClicked().getUniqueId());
                }
            }
        } else if (!inPack && event.isShiftClick() && !Items.isNothing(clicked)) {
            // Asked again with the item as it is now, for the way it really goes (section 10.4, rule 1): worn, or into
            // the storage. A handler since NORMAL may have changed the stack or the slot.
            boolean wears = pack.wearsOnShiftClick(clicked);
            String why = pack.refusalForShiftClick(clicked);
            if (why != null) {
                event.setCancelled(true);
                tellWhy(event.getWhoClicked(), why);
            } else if (wears) {
                event.setCancelled(true);
                if (pack.wearIfFree(clicked.clone())) {
                    event.setCurrentItem(null);
                    companions.recordNow(event.getWhoClicked().getUniqueId());
                }
            }
        } else if (refusesWhatComesIn(event, pack, inPack)) {
            event.setCancelled(true);
        } else if (inPack && cursorMovesIn(event)) {
            UUID owner = ownerOf(event.getWhoClicked(), pack);
            if (owner != null) {
                // Section 10.4: from here every write counts the cursor beside the pack, until the move's end.
                cancelUnlessHeld(event, owner, () -> companions.moveUnderWay(owner));
            }
        }
    }

    /**
     * A click that was started at HIGHEST is reconciled here whatever became of it: cancelled, its cursor emptied by
     * a handler that moved the stack to a place the window does not announce, or its target changed. A click that
     * can put the cursor into a pack slot and is not cancelled is under way now, if no earlier handler let it be: no
     * door was asked for it, and it is written whole. Anything else is only written again. A click that is still to be
     * made is cancelled here if that write isn't held, or if the companion stands still.
     */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onPackClickSeen(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder() instanceof CompanionPack pack) || pack.takesNothing()) {
            return;
        }
        if (takesNoClick(pack)) {
            event.setCancelled(true);
            return;
        }
        UUID owner = ownerOf(event.getWhoClicked(), pack);
        if (owner == null) {
            return;
        }
        boolean inPack = event.getClickedInventory() == event.getInventory();
        boolean movesIn = inPack && cursorMovesIn(event) && !event.isCancelled();
        cancelUnlessHeld(event, owner,
                () -> movesIn ? companions.moveUnderWay(owner) : companions.recordNow(owner));
    }

    /**
     * Before the game moves anything: a move whose write isn't held isn't made, and what was noted of it is over. A
     * write that throws (an Error: {@link CompanionRoster#recordNow} lets it pass) is no held one, and goes on from
     * here with the event cancelled: the server logs what a handler throws and goes on with the event as it is.
     *
     * @param write the write before the move, made here
     */
    private void cancelUnlessHeld(Cancellable move, UUID owner, Supplier<WriteOutcome> write) {
        WriteOutcome before = WriteOutcome.FAILED;
        try {
            before = write.get();
        } finally {
            if (!move.isCancelled() && !companions.letsMoveOn(before)) {
                move.setCancelled(true);
                companions.moveEnded(owner);
            }
        }
    }

    /** A left or right click on a pack slot with something on the cursor: the click that adds to a slot by itself. */
    private static boolean cursorMovesIn(InventoryClickEvent event) {
        return (event.getClick() == ClickType.LEFT || event.getClick() == ClickType.RIGHT)
                && !Items.isNothing(event.getCursor());
    }

    /** True if this person may drag nothing in this pack: it moves nothing now, or it is not their companion's. */
    private boolean takesNoDrag(HumanEntity who, CompanionPack pack) {
        return pack.movesNothing() || ownerOf(who, pack) == null;
    }

    /** The person's id if the pack is their own companion's, else null: no one else's click is noted. */
    private UUID ownerOf(HumanEntity who, CompanionPack pack) {
        return companions.ownsPack(who, pack) ? who.getUniqueId() : null;
    }

    /** The slots of the pack a drag fills, with what the event says each will hold. */
    private static Map<Integer, ItemStack> intoPack(InventoryDragEvent event) {
        Map<Integer, ItemStack> into = new TreeMap<>();
        int packSlots = event.getInventory().getSize();
        event.getNewItems().forEach((slot, item) -> {
            if (slot < packSlots) {
                into.put(slot, item);
            }
        });
        return into;
    }

    /** Section 10.4: the pack as the drag will leave it, from what its slots hold now and the event's own numbers. */
    private static DragImage<ItemStack> imageOf(CompanionPack pack, Map<Integer, ItemStack> into) {
        Map<Integer, ItemStack> before = new TreeMap<>();
        Map<Integer, ItemStack> after = new TreeMap<>();
        into.forEach((slot, item) -> {
            ItemStack there = pack.getInventory().getItem(slot);
            if (!Items.isNothing(there)) {
                before.put(slot, there.clone());
            }
            after.put(slot, item.clone());
        });
        return new DragImage<>(into.keySet(), before, after, ItemStack::equals);
    }

    /** The drag's door asked again with the values as they are now; then the pack as the drag leaves it is written. */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPackDragLast(InventoryDragEvent event) {
        if (!(event.getInventory().getHolder() instanceof CompanionPack pack)) {
            return;
        }
        if (takesNoDrag(event.getWhoClicked(), pack)) {
            // A handler since NORMAL may have lifted the cancel of a shut or retired pack or of someone else's.
            event.setCancelled(true);
            return;
        }
        UUID owner = ownerOf(event.getWhoClicked(), pack);
        Map<Integer, ItemStack> into = intoPack(event);
        if (into.isEmpty()) {
            return;
        }
        List<ItemStack> displaced = new ArrayList<>();
        into.keySet().forEach(slot -> displaced.add(pack.getInventory().getItem(slot)));
        String why = pack.refusalForAll(new ArrayList<>(into.values()), displaced);
        if (why != null) {
            event.setCancelled(true);
            tellWhy(event.getWhoClicked(), why);
            return;
        }
        cancelUnlessHeld(event, owner, () -> companions.dragUnderWay(owner, imageOf(pack, into)));
    }

    /**
     * A drag refused or cancelled since is not saved: its stack is back on the cursor, and a cursor is in no file. One
     * that is still to be made is cancelled here as a click is ({@link #onPackClickSeen}).
     */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onPackDragSeen(InventoryDragEvent event) {
        if (!(event.getInventory().getHolder() instanceof CompanionPack pack) || pack.takesNothing()) {
            return;
        }
        if (pack.movesNothing()) {
            event.setCancelled(true);
            return;
        }
        Map<Integer, ItemStack> into = intoPack(event);
        UUID owner = ownerOf(event.getWhoClicked(), pack);
        if (into.isEmpty() || owner == null) {
            return;
        }
        if (event.isCancelled()) {
            companions.moveEnded(owner);
        } else {
            cancelUnlessHeld(event, owner, () -> companions.dragUnderWay(owner, imageOf(pack, into)));
        }
    }

    /**
     * The door of the stored record's shadow for a click (section 5 of the page): what this click would put into the
     * pack, asked of the pack's door. The owner is told why. Nothing else of the click is touched. The off-hand key and
     * a number key are not asked here: {@link PackRecordEvents} makes those exchanges, and asks as it makes them.
     *
     * @platform.paper pack-door: InventoryClickEvent#getClick (its action is fixed when the event is made, and a
     *     handler that changes the cursor or the hotbar outdates it) says which item a click moves into the pack
     *     window's top inventory: the cursor (a place or a swap with the cursor) or, for a shift-click in the owner's
     *     own inventory, the clicked item. Hypothesis: the page's checks for these have not run on a server yet.
     * @platform.neoforge pack-door: Not built.
     */
    private static boolean refusesWhatComesIn(InventoryClickEvent event, CompanionPack pack, boolean inPack) {
        // By the click's own type and what the slot and the cursor hold now: the action the event named when it was
        // made is out of date as soon as a handler changes the cursor.
        ItemStack notAskedHere = null;
        Optional<ComesIntoPack.Move<ItemStack>> move = ComesIntoPack.of(
                ComesIntoPack.Click.named(event.getClick().name()), inPack, event.getCurrentItem(), event.getCursor(),
                notAskedHere, Items::isNothing, Items::isBundle);
        if (move.isEmpty()) {
            return false;
        }
        if (move.get().shift()) {
            // A shift-click is added as the pack's own add does it: one that merges adds no row.
            String why = pack.refusalForShiftClick(move.get().incoming());
            if (why == null) {
                return false;
            }
            tellWhy(event.getWhoClicked(), why);
            return true;
        }
        return refusal(pack, move.get().incoming(), move.get().displaced(), event.getWhoClicked());
    }

    /** The refusal stands whether or not the line reaches them. */
    static void tellWhy(HumanEntity who, String why) {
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
            if (takesNoDrag(event.getWhoClicked(), pack)) {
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
        if (event.getInventory().getHolder() instanceof CompanionPack pack && !pack.movesNothing()
                && ownerOf(event.getPlayer(), pack) != null) {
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
            if (pack.number() != queuedUnder || !companions.ownsPack(viewer, pack)) {
                return;
            }
            for (ItemStack homeless : pack.tidy()) {
                viewer.getInventory().addItem(homeless).values()
                        .forEach(dropped -> viewer.getWorld().dropItem(viewer.getLocation(), dropped));
            }
            companions.all().stream()
                    .filter(companion -> companion.pack() == pack)
                    .forEach(DemoCompanion::dress);
            // The tidying gave the owner an item outside our tick, and may have moved one in the pack. It is the end of
            // the move each click queues it for: the pack is read after the move and written without the cursor.
            companions.moveEnded(viewer.getUniqueId());
            companions.recordNow(viewer.getUniqueId());
        });
    }
}
