package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.SlotHandOver;
import java.util.function.Consumer;
import java.util.function.Supplier;
import org.bukkit.Location;
import org.bukkit.inventory.ItemStack;

/**
 * The old companion's pack, handed to the new one's slot by slot ({@link SlotHandOver}), with Paper's own reads and
 * writes: every carried and worn slot, each at the same slot; a marker is not an item and is passed over. The old pack
 * is never worn out by this: what it holds is read from the pack, not from the body, so a tool an errand shows in hand
 * (a copy of the pack's own) is not handed over a second time.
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

    private static void drop(Location at, ItemStack item) {
        at.getWorld().dropItem(at, item.clone());
    }
}
