package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.Reading;
import dev.hallonia.spike.paper.items.Items;
import dev.hallonia.spike.paper.pack.CompanionPack;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;

/**
 * The live record in a stand-in player's container, for the checks whose owner is one: read as a join reads it, and
 * held against the pack in memory. A stand-in has no file; its container is what the game would save with it.
 */
final class StoredPack {
    private StoredPack() {
    }

    /** Empty if the container holds no record, or one that cannot be read. */
    static Optional<PlayerRecord.Items> of(StandInPlayer player) {
        Reading read = new PlayerRecord(PlayerRecord.KEY).read(player.asPlayer().getPersistentDataContainer());
        return Optional.ofNullable(read.record()).map(PlayerRecord.Items::of);
    }

    /** What is wrong with the record as the word on this companion's pack; empty if it is the pack, slot by slot. */
    static Optional<String> differenceFrom(DemoCompanion companion, StandInPlayer player) {
        Optional<PlayerRecord.Items> stored = of(player);
        if (stored.isEmpty()) {
            return Optional.of("there is no record that can be read");
        }
        Map<Integer, ItemStack> pack = carried(companion);
        List<ItemStack> beside = beside(companion);
        PlayerRecord.Items items = stored.get();
        boolean same = items.slots().equals(pack) && items.beside().equals(beside);
        return same ? Optional.empty() : Optional.of("the record has " + items.slots() + " and beside it "
                + items.beside() + ", the pack " + pack + " and beside it " + beside);
    }

    /** How many of this kind the record holds, in the pack's slots and beside it. */
    static int count(StandInPlayer player, Material kind) {
        List<ItemStack> all = new ArrayList<>();
        of(player).ifPresent(items -> {
            all.addAll(items.slots().values());
            all.addAll(items.beside());
        });
        return all.stream().filter(item -> item.getType() == kind).mapToInt(ItemStack::getAmount).sum();
    }

    /** The carried slots of a companion's pack, copied, empty ones and markers left out, each by its number. */
    static Map<Integer, ItemStack> carried(DemoCompanion companion) {
        Map<Integer, ItemStack> slots = new TreeMap<>();
        for (int slot : CompanionPack.CARRIED_SLOTS) {
            ItemStack item = companion.pack().getInventory().getItem(slot);
            if (!Items.isNothing(item) && !CompanionPack.isMarker(item)) {
                slots.put(slot, item.clone());
            }
        }
        return slots;
    }

    private static List<ItemStack> beside(DemoCompanion companion) {
        List<ItemStack> beside = new ArrayList<>(companion.keptForThePack());
        Optional.ofNullable(companion.mealInHand()).ifPresent(beside::add);
        return beside;
    }
}
