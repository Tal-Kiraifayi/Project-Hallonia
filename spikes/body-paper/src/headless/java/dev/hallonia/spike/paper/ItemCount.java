package dev.hallonia.spike.paper;

import dev.hallonia.spike.paper.items.Items;
import dev.hallonia.spike.paper.pack.CompanionPack;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.block.Furnace;
import org.bukkit.entity.Item;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

/**
 * Every item a companion and its owner have between them, wherever it is, by kind and custom name: taken before and
 * after a step, it shows an item lost and an item doubled alike, also in a place the check did not think of. A slot
 * marker is no item. The hand counts only while it holds something the pack's main hand does not: what a companion
 * wears and holds is otherwise shown from its pack. The two are told apart by likeness, so a meal in hand that is just
 * like the item in the main hand's slot is not counted: this counts what a check has staged, with a meal unlike that
 * item, and not any pack a player may have.
 *
 * <p>An item in a chunk below full is not found: a check of one counts again once that chunk is full.
 *
 * <p>Not counted, as a stand-in player has none: what a real player holds on the pointer and what lies in the slots of
 * an open trade screen.
 */
final class ItemCount {
    /** How far round a place items on the ground count. */
    private static final double REACH = 20.0;
    private static final int MAIN_HAND_SLOT = 40;

    private final Map<String, Integer> amounts = new TreeMap<>();

    Map<String, Integer> amounts() {
        return amounts;
    }

    private void add(ItemStack item) {
        if (!Items.isNothing(item) && !CompanionPack.isMarker(item)) {
            amounts.merge(kindOf(item), item.getAmount(), Integer::sum);
        }
    }

    private static String kindOf(ItemStack item) {
        String kind = Items.id(item.getType());
        return item.hasItemMeta() && item.getItemMeta().hasCustomName()
                ? kind + " named " + PlainTextComponentSerializer.plainText().serialize(item.getItemMeta().customName())
                : kind;
    }

    /** Its pack, worn row included, what it keeps beside the pack, and a meal in hand. */
    ItemCount with(DemoCompanion companion) {
        companion.pack().getInventory().forEach(this::add);
        companion.keptForThePack().forEach(this::add);
        Mannequin body = companion.body();
        if (body != null) {
            ItemStack inHand = body.getEquipment().getItemInMainHand();
            ItemStack shown = companion.pack().getInventory().getItem(MAIN_HAND_SLOT);
            if (shown == null || !inHand.isSimilar(shown)) {
                add(inHand);
            }
        }
        return this;
    }

    /** What is in this inventory, as a stand-in owner carries one. */
    ItemCount with(Inventory inventory) {
        inventory.forEach(this::add);
        return this;
    }

    ItemCount with(Player owner) {
        Arrays.asList(owner.getInventory().getStorageContents()).forEach(this::add);
        return this;
    }

    /** What lies round any of these places, each item once, but for those given. */
    ItemCount lyingRound(Collection<Location> places, Set<UUID> notThese) {
        Map<UUID, Item> lying = new HashMap<>();
        for (Location place : places) {
            place.getWorld().getNearbyEntitiesByType(Item.class, place, REACH)
                    .forEach(item -> lying.put(item.getUniqueId(), item));
        }
        lying.keySet().removeAll(notThese);
        lying.values().forEach(item -> add(item.getItemStack()));
        return this;
    }

    /** What is in this furnace's three slots. */
    ItemCount in(Block furnace) {
        ((Furnace) furnace.getState(false)).getInventory().forEach(this::add);
        return this;
    }
}
