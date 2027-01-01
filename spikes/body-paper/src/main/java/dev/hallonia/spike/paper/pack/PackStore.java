package dev.hallonia.spike.paper.pack;

import dev.hallonia.spike.core.GiveBack;
import dev.hallonia.spike.core.ItemMoves;
import dev.hallonia.spike.core.PutBack;
import dev.hallonia.spike.core.Stock;
import dev.hallonia.spike.paper.items.ItemPlaces;
import dev.hallonia.spike.paper.items.Items;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

/**
 * The carried part of a companion's pack: every slot above the bottom row, which holds what it wears and
 * holds, and their markers (see {@link CompanionPack}). Crafting and smelting take from these slots and
 * add to them and to no others, so a companion never crafts with its sword or stacks bread into its hand.
 *
 * <p>Items are taken by kind and handed on as plain items, so a custom name on an ingredient is lost.
 * A move into or out of it goes through {@link #move}, which puts exactly these slots back if a later write throws:
 * undoing by kind would take or put back the wrong stack when a named item and a plain one share a material.
 */
public final class PackStore {
    private final Inventory inventory;
    private final int slots;
    private final ItemMoves moves;

    private PackStore(Inventory inventory, int slots, ItemMoves moves) {
        this.inventory = inventory;
        this.slots = slots;
        this.moves = moves;
    }

    public static PackStore of(CompanionPack pack) {
        return new PackStore(pack.getInventory(), CompanionPack.STORAGE_SLOTS, pack.moves());
    }

    /** A copy to try something on first, so that a craft that turns out not to fit changes nothing. */
    public PackStore copy() {
        Inventory scratch = Bukkit.createInventory(null, slots);
        for (int slot = 0; slot < slots; slot++) {
            ItemStack item = inventory.getItem(slot);
            scratch.setItem(slot, item == null ? null : item.clone());
        }
        return new PackStore(scratch, slots, new ItemMoves());
    }

    /** What puts exactly these slots back as they are now, names and all, each slot on its own. */
    public PutBack snapshot() {
        return ItemPlaces.slots("the pack", inventory, slots);
    }

    /** One move between these slots and {@code others}, all of it or nothing ({@link ItemMoves}). */
    public void move(String what, Runnable move, PutBack others) {
        moves.run(what, move, snapshot().and(others));
    }

    /**
     * {@link Inventory#addItem} for one item, whole or not at all: what found no room, or, if it throws, a throw with
     * every slot as it was, so that an item the caller then still has is not in the inventory as well. If the slots
     * could not be put back, {@link GiveBack.UndoFailed}: how much of it is in is not known.
     *
     * @param slots how many slots, from the first, the inventory may add to
     */
    public static Collection<ItemStack> addWhole(Inventory inventory, int slots, ItemStack item) {
        List<ItemStack> noRoom = new ArrayList<>();
        GiveBack.run(() -> noRoom.addAll(inventory.addItem(item.clone()).values()),
                ItemPlaces.slots("the inventory", inventory, slots));
        return noRoom;
    }

    public Stock stock() {
        ItemStack[] carried = new ItemStack[slots];
        for (int slot = 0; slot < slots; slot++) {
            carried[slot] = inventory.getItem(slot);
        }
        return CompanionPack.stockOf(carried);
    }

    /** Takes up to {@code wanted} of one kind of item and returns how many it took. */
    public int take(Material type, int wanted) {
        int taken = 0;
        for (int slot = 0; slot < slots && taken < wanted; slot++) {
            ItemStack item = inventory.getItem(slot);
            if (Items.isNothing(item) || item.getType() != type) {
                continue;
            }
            int fromHere = Math.min(wanted - taken, item.getAmount());
            inventory.setItem(slot, fromHere == item.getAmount() ? null : item.asQuantity(item.getAmount() - fromHere));
            taken += fromHere;
        }
        return taken;
    }

    /** How many more a stack takes: none if another plugin made it larger than a stack is. */
    public static int roomOn(int held, int most) {
        return Math.max(0, most - held);
    }

    /** How many of {@code left} a stack of {@code held} takes; 0 means the slot is not written. */
    static int addedTo(int held, int most, int left) {
        return Math.min(left, roomOn(held, most));
    }

    /** Adds to stacks of the same item first, then to empty slots. Returns how many did not fit. */
    public int add(ItemStack item) {
        int left = item.getAmount();
        for (int slot = 0; slot < slots && left > 0; slot++) {
            ItemStack there = inventory.getItem(slot);
            if (!Items.isNothing(there) && there.isSimilar(item)) {
                int added = addedTo(there.getAmount(), there.getMaxStackSize(), left);
                if (added > 0) {
                    inventory.setItem(slot, there.asQuantity(there.getAmount() + added));
                    left -= added;
                }
            }
        }
        for (int slot = 0; slot < slots && left > 0; slot++) {
            if (Items.isNothing(inventory.getItem(slot))) {
                int added = Math.min(left, item.getMaxStackSize());
                inventory.setItem(slot, item.asQuantity(added));
                left -= added;
            }
        }
        return left;
    }

    /** Adds plain items of one kind, a full stack at a time. Returns how many did not fit. */
    public int add(Material type, int amount) {
        int left = amount;
        while (left > 0) {
            int stack = Math.min(left, type.getMaxStackSize());
            int noRoomFor = add(new ItemStack(type, stack));
            left -= stack - noRoomFor;
            if (noRoomFor > 0) {
                break;
            }
        }
        return left;
    }

    /** True if every one of these would fit as a plain item, with nothing taken out first. */
    public boolean hasRoomFor(Stock items) {
        PackStore scratch = copy();
        return items.ids().stream().allMatch(id -> scratch.add(Items.material(id), items.count(id)) == 0);
    }

    /**
     * True if every one of these items would fit as it is, with nothing taken out first. A named or worn
     * item does not stack with a plain one of its kind, so it can need a slot that a plain one would not.
     */
    public boolean hasRoomForItems(List<ItemStack> items) {
        PackStore scratch = copy();
        return items.stream().allMatch(item -> scratch.add(item) == 0);
    }
}
