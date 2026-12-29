package dev.hallonia.spike.paper.items;

import dev.hallonia.spike.core.ChangedSlots;
import java.util.Optional;
import org.bukkit.inventory.ItemStack;

/**
 * An item as the bytes Paper makes of it, and back. Paper's own bytes carry the game's data version: an older item is
 * upgraded when read, a newer one, or one whose data pack is gone, is refused with an exception.
 *
 * @platform.paper item-bytes: ItemStack.serializeAsBytes and ItemStack.deserializeBytes (the game's own data fixers
 *     upgrade older bytes). Tested only by the record checks; not played.
 * @platform.neoforge item-bytes: Our own upgrade of the items, since NeoForge runs no data fixers on a mod's data.
 *     Not built.
 */
public final class ItemBytes {
    private ItemBytes() {
    }

    /** The bytes of a filled stack. */
    public static byte[] write(ItemStack item) {
        return item.serializeAsBytes();
    }

    /** The item, or empty if this server cannot read the bytes as one (an error, or air). */
    public static Optional<ItemStack> read(byte[] bytes) {
        try {
            ItemStack item = ItemStack.deserializeBytes(bytes);
            // Bytes that decode to air with no error are no item this server can give back: they stay unread.
            return item.isEmpty() ? Optional.empty() : Optional.of(item);
        } catch (RuntimeException unreadable) {
            return Optional.empty();
        }
    }

    /** What changed since the last write, over the game's items: a changed stack only is encoded again. */
    public static ChangedSlots<ItemStack> changes() {
        return new ChangedSlots<>(ItemStack::clone, ItemStack::equals, ItemBytes::write);
    }
}
