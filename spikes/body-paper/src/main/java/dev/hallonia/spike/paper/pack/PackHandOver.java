package dev.hallonia.spike.paper.pack;

import dev.hallonia.spike.core.PackStage;
import dev.hallonia.spike.core.SlotHandOver;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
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
public final class PackHandOver {
    /** How the new pack's slot is written: the checks give one that refuses a slot. */
    @FunctionalInterface
    public interface PackWrite {
        void put(CompanionPack pack, int slot, ItemStack item);
    }

    /** How the new pack's slot is looked at after it was written: the checks give one that throws. */
    @FunctionalInterface
    public interface PackLook {
        ItemStack at(CompanionPack pack, int slot);
    }

    /** The plain look: what the slot holds. */
    public static final PackLook PLAIN_LOOK = (pack, slot) -> pack.getInventory().getItem(slot);

    /** The plain write: the item goes in the slot as it is, a worn slot too, so that nothing is turned away. */
    public static final PackWrite PLAIN = (pack, slot, item) -> pack.getInventory().setItem(slot, item);

    private PackHandOver() {
    }

    /**
     * @param besideOwner where an item goes that the new pack did not take; asked only then
     * @param whereItStands the place of the new body, for an item that could not be dropped beside the owner
     */
    public static SlotHandOver.Result carry(CompanionPack from, CompanionPack to, Supplier<Location> besideOwner,
                                     Supplier<Location> whereItStands, Consumer<String> log, PackWrite write) {
        from.handedOver();
        to.ownerPagesAre(from.ownerPages());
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
     * {@code /companion fresh}, first half: copies of what {@code from} holds, each at its slot, are put into
     * {@code to}, a pack nobody can see or reach yet, and the old pack is only read ({@link PackStage}). Until this
     * says yes the OLD pack has the word on every item and the copies are copies; nothing is dropped. False if any
     * slot is not surely in the new pack.
     */
    public static boolean stage(CompanionPack from, CompanionPack to, Consumer<String> log, PackWrite write,
            PackLook look) {
        to.ownerPagesAre(from.ownerPages());
        return PackStage.fill(CompanionPack.CARRIED_SLOTS, new PackStage.Ports<>(
                slot -> from.getInventory().getItem(slot),
                ItemStack::isEmpty,
                CompanionPack::isMarker,
                ItemStack::clone,
                (item, slot) -> write.put(to, slot, item),
                slot -> look.at(to, slot),
                ItemStack::equals,
                log));
    }

    /**
     * A join: the items of the stored record, each at its slot, are put into {@code to}, a new pack nobody can see or
     * reach yet, by the same rule as {@link #stage}: until every slot is surely there, the record has the word.
     *
     * @throws IllegalStateException if any slot is not surely in the pack
     */
    public static void restore(Map<Integer, ItemStack> items, CompanionPack to, PackWrite write, PackLook look) {
        List<String> why = new ArrayList<>();
        boolean whole = PackStage.fill(List.copyOf(items.keySet()), new PackStage.Ports<>(
                items::get,
                ItemStack::isEmpty,
                CompanionPack::isMarker,
                ItemStack::clone,
                (item, slot) -> write.put(to, slot, item),
                slot -> look.at(to, slot),
                ItemStack::equals,
                why::add));
        if (!whole) {
            throw new IllegalStateException("the pack is not surely as the record has it: " + String.join("; ", why));
        }
    }

    /**
     * A second login whose record has the word: every slot of {@code to}, the pack its companion has in memory, becomes
     * what {@code staged} has there, an empty slot and a marker too. What was in it is dropped, and given to nobody.
     * It is the same pack afterwards, so a job in hand looks into it as before.
     *
     * @throws IllegalStateException if a slot is not surely so; the pack may then be half filled, and is of no use
     */
    public static void replace(CompanionPack staged, CompanionPack to, PackWrite write, PackLook look) {
        to.ownerPagesAre(staged.ownerPages());
        for (int slot : CompanionPack.CARRIED_SLOTS) {
            ItemStack item = staged.getInventory().getItem(slot);
            if (item == null) {
                to.getInventory().setItem(slot, null);
            } else {
                write.put(to, slot, item.clone());
            }
            if (!Objects.equals(item, look.at(to, slot))) {
                throw new IllegalStateException("slot " + slot + " of the pack is not surely as the record has it");
            }
        }
    }

    /**
     * {@code /companion fresh}, second half, once the swap is done: from now the NEW pack has the word, and the old
     * pack is retired. No click or tidying writes to it again, and its items are cleared, each slot on its own, a throw
     * logged: they are copies of what the new pack holds, so what stays behind in a slot that would not clear is not
     * a second item anybody can reach (its screens are closed and its companion is out of the session).
     *
     * @param write how a slot is cleared, by putting nothing in it; the checks give one that throws
     */
    public static void retire(CompanionPack from, Consumer<String> log, PackWrite write) {
        from.handedOver();
        for (int slot : CompanionPack.CARRIED_SLOTS) {
            try {
                ItemStack item = from.getInventory().getItem(slot);
                if (item != null && !CompanionPack.isMarker(item)) {
                    write.put(from, slot, null);
                }
            } catch (RuntimeException notCleared) {
                try {
                    log.accept("slot " + slot + " of the retired pack could not be cleared: " + notCleared);
                } catch (RuntimeException unheard) {
                    // A log that throws changes nothing.
                }
            }
        }
    }

    /**
     * Throws if the item did not come into the world, as when another plugin refuses it: it would else count as saved.
     * It is taken out first, so that the next place it is dropped at cannot double it. A drop that threw and is in the
     * world all the same is dropped.
     */
    public static void drop(Location at, ItemStack item) {
        Item[] made = {null};
        RuntimeException threw = null;
        try {
            at.getWorld().dropItem(at, item.clone(), entity -> made[0] = entity);
        } catch (RuntimeException dropThrew) {
            threw = dropThrew;
        }
        if (made[0] != null && made[0].isValid()) {
            return;
        }
        if (made[0] != null) {
            made[0].remove();
        }
        throw new IllegalStateException("the dropped item did not come into the world", threw);
    }
}
