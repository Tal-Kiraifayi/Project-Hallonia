package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.Stock;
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
 */
final class PackStore {
    private static final int SLOTS_IN_A_ROW = 9;

    private final Inventory inventory;
    private final int slots;

    private PackStore(Inventory inventory, int slots) {
        this.inventory = inventory;
        this.slots = slots;
    }

    static PackStore of(CompanionPack pack) {
        Inventory inventory = pack.getInventory();
        return new PackStore(inventory, inventory.getSize() - SLOTS_IN_A_ROW);
    }

    /** A copy to try something on first, so that a craft that turns out not to fit changes nothing. */
    PackStore copy() {
        Inventory scratch = Bukkit.createInventory(null, slots);
        for (int slot = 0; slot < slots; slot++) {
            ItemStack item = inventory.getItem(slot);
            scratch.setItem(slot, item == null ? null : item.clone());
        }
        return new PackStore(scratch, slots);
    }

    Stock stock() {
        ItemStack[] carried = new ItemStack[slots];
        for (int slot = 0; slot < slots; slot++) {
            carried[slot] = inventory.getItem(slot);
        }
        return Items.stockOf(carried);
    }

    /** Takes up to {@code wanted} of one kind of item and returns how many it took. */
    int take(Material type, int wanted) {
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

    /** Adds to stacks of the same item first, then to empty slots. Returns how many did not fit. */
    int add(ItemStack item) {
        int left = item.getAmount();
        for (int slot = 0; slot < slots && left > 0; slot++) {
            ItemStack there = inventory.getItem(slot);
            if (!Items.isNothing(there) && there.isSimilar(item)) {
                int added = Math.min(left, there.getMaxStackSize() - there.getAmount());
                inventory.setItem(slot, there.asQuantity(there.getAmount() + added));
                left -= added;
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
    int add(Material type, int amount) {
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
    boolean hasRoomFor(Stock items) {
        PackStore scratch = copy();
        return items.ids().stream().allMatch(id -> scratch.add(Items.material(id), items.count(id)) == 0);
    }

    /**
     * True if every one of these items would fit as it is, with nothing taken out first. A named or worn
     * item does not stack with a plain one of its kind, so it can need a slot that a plain one would not.
     */
    boolean hasRoomForItems(List<ItemStack> items) {
        PackStore scratch = copy();
        return items.stream().allMatch(item -> scratch.add(item) == 0);
    }
}
