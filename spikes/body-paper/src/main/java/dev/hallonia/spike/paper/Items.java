package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.Stock;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.BundleMeta;

/** Item ids as the planning rules know them ("oak_planks"), and the game's items behind them. */
public final class Items {
    private Items() {
    }

    public static String id(Material material) {
        return material.getKey().getKey();
    }

    /** The item with this id, or null if there is none. */
    public static Material material(String id) {
        Material material = Material.matchMaterial(id);
        return material != null && material.isItem() ? material : null;
    }

    public static boolean isNothing(ItemStack item) {
        return item == null || item.isEmpty();
    }

    static boolean isBundle(ItemStack item) {
        return item != null && item.getItemMeta() instanceof BundleMeta;
    }

    /** Counts a row of slots by item id, skipping empty slots and the pack's slot markers. */
    static Stock stockOf(ItemStack[] slots) {
        Stock stock = new Stock();
        for (ItemStack item : slots) {
            if (!isNothing(item) && !CompanionPack.isMarker(item)) {
                stock.add(id(item.getType()), item.getAmount());
            }
        }
        return stock;
    }
}
