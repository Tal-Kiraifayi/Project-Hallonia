package dev.hallonia.spike.paper.items;

import dev.hallonia.spike.core.PutBack;
import dev.hallonia.spike.paper.Items;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.stream.IntStream;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

/** The places a move of items writes to, as the core's undo wants them: what each held is a copy, name and all. */
public final class ItemPlaces {
    private ItemPlaces() {
    }

    /** One place, as it is now. */
    public static PutBack.Place<ItemStack> place(String name, Supplier<ItemStack> read, Consumer<ItemStack> write) {
        return new PutBack.Place<>(name, copyOf(read.get()), read, item -> write.accept(copyOf(item)),
                ItemPlaces::isSame);
    }

    /** The undo for a move that writes to nothing but the first slots of this inventory. */
    public static PutBack slots(String of, Inventory inventory, int slots) {
        return new PutBack(IntStream.range(0, slots).mapToObj(slot -> place("slot " + slot + " of " + of,
                () -> inventory.getItem(slot), item -> inventory.setItem(slot, item))).toList());
    }

    private static ItemStack copyOf(ItemStack item) {
        return Items.isNothing(item) ? null : item.clone();
    }

    private static boolean isSame(ItemStack before, ItemStack now) {
        return Items.isNothing(before) ? Items.isNothing(now) : !Items.isNothing(now) && now.equals(before);
    }
}
