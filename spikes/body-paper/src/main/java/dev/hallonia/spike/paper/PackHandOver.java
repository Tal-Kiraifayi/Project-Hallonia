package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.SlotHandOver;
import java.util.function.Consumer;
import java.util.function.Supplier;
import org.bukkit.Location;
import org.bukkit.entity.Item;
import org.bukkit.inventory.ItemStack;

/**
 * The old companion's pack, handed to the new one's slot by slot ({@link SlotHandOver}), with Paper's own reads and
 * writes: every carried and worn slot, each at the same slot; a marker is not an item and is passed over. What the old
 * companion has is read from its pack, not from its body, so a tool an errand shows in hand (a copy of the pack's own)
 * is not handed over a second time. A piece its owner had just put in the wrong worn slot goes over as it lies, and is
 * put right the next time the new pack is used ({@link CompanionPack#tidy}).
 */
final class PackHandOver {
    /** How the new pack's slot is written: the checks give one that refuses a slot. */
    @FunctionalInterface
    interface PackWrite {
        void put(CompanionPack pack, int slot, ItemStack item);
    }

    /** The plain write: the item goes in the slot as it is, a worn slot too, so that nothing is turned away. */
    static final PackWrite PLAIN = (pack, slot, item) -> pack.getInventory().setItem(slot, item);

    private PackHandOver() {
    }

    /**
     * @param besideOwner where an item goes that the new pack did not take; asked only then
     * @param whereItStands the place of the new body, for an item that could not be dropped beside the owner
     */
    static SlotHandOver.Result carry(CompanionPack from, CompanionPack to, Supplier<Location> besideOwner,
                                     Supplier<Location> whereItStands, Consumer<String> log, PackWrite write) {
        from.handedOver();
        return SlotHandOver.carry(CompanionPack.CARRIED_SLOTS, new SlotHandOver.Ports<>(
                slot -> from.getInventory().getItem(slot),
                ItemStack::isEmpty,
                CompanionPack::isMarker,
                ItemStack::clone,
                (item, slot) -> write.put(to, slot, item),
                (slot, item) -> item.equals(to.getInventory().getItem(slot)),
                item -> drop(besideOwner.get(), item),
                item -> drop(whereItStands.get(), item),
                slot -> from.getInventory().setItem(slot, null),
                ItemStack::toString,
                log));
    }

    /**
     * Throws if the item did not come into the world, as when another plugin refuses it: it would else count as saved.
     * It is taken out first, so that the next place it is dropped at cannot double it.
     */
    private static void drop(Location at, ItemStack item) {
        Item dropped = at.getWorld().dropItem(at, item.clone());
        if (!dropped.isValid()) {
            dropped.remove();
            throw new IllegalStateException("the dropped item did not come into the world");
        }
    }
}
