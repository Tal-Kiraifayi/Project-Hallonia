package dev.hallonia.spike.paper;

import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.datacomponent.item.FoodProperties;
import java.util.ArrayList;
import java.util.List;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Mannequin;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

/**
 * A companion's inventory, laid out like a player's: four rows of pack, then a row of worn and held items.
 * What sits in the worn and held slots is what the body shows.
 *
 * <p>A chest screen cannot draw a player's empty-slot icons, so every empty worn slot holds a named marker
 * pane that says what goes there. Markers are not items: they never leave the screen and the body never
 * wears one.
 *
 * @platform.paper pack-screen: Bukkit.createInventory with this class as the holder; clicks arrive as
 *     inventory events (see DemoMode). Seen in a client.
 * @platform.neoforge pack-screen: A SimpleContainer shown through one of the game's chest menus, with the
 *     click rules in the menu. Not built.
 * @platform.paper equipment: getEquipment().setItem(slot, item) puts worn and held items on the body. Seen in a client.
 * @platform.neoforge equipment: setItemSlot(slot, stack). Tested for armour on 26.1.2.
 */
final class CompanionPack implements InventoryHolder {
    /** The worn and held slots, in the order they sit in the bottom row. */
    private enum Worn {
        HELMET(36, EquipmentSlot.HEAD, "Helmet"),
        CHESTPLATE(37, EquipmentSlot.CHEST, "Chestplate"),
        LEGGINGS(38, EquipmentSlot.LEGS, "Leggings"),
        BOOTS(39, EquipmentSlot.FEET, "Boots"),
        MAIN_HAND(40, EquipmentSlot.HAND, "Main hand"),
        OFF_HAND(41, EquipmentSlot.OFF_HAND, "Off hand");

        private final int index;
        private final EquipmentSlot slot;
        private final String label;

        Worn(int index, EquipmentSlot slot, String label) {
            this.index = index;
            this.slot = slot;
            this.label = label;
        }

        /** Either hand holds anything; an armour slot takes only what a player could wear there. */
        boolean accepts(ItemStack item) {
            return this == MAIN_HAND || this == OFF_HAND || item.getType().getEquipmentSlot() == slot;
        }

        static Worn at(int index) {
            for (Worn worn : values()) {
                if (worn.index == index) {
                    return worn;
                }
            }
            return null;
        }
    }

    private static final int SIZE = 45;
    private static final int STORAGE_SLOTS = 36;
    private static final int RATION_PIECES = 8;
    private static final List<Integer> FILLER_SLOTS = List.of(42, 43, 44);
    private static final NamespacedKey MARKER = new NamespacedKey("hallonia_spike", "marker");

    private final Inventory inventory;

    CompanionPack(String companionName) {
        inventory = Bukkit.createInventory(this, SIZE, Component.text(companionName + "'s pack"));
        ItemStack filler = marker(Material.GRAY_STAINED_GLASS_PANE, "Worn and held items are in this row");
        FILLER_SLOTS.forEach(slot -> inventory.setItem(slot, filler));
        markEmptySlots();
    }

    @Override
    public Inventory getInventory() {
        return inventory;
    }

    static boolean isMarker(ItemStack item) {
        return item != null && item.hasItemMeta()
                && item.getItemMeta().getPersistentDataContainer().has(MARKER, PersistentDataType.BYTE);
    }

    /** Puts an item into the worn slot at this index if it belongs there. Returns false if it does not. */
    boolean wear(int index, ItemStack item) {
        Worn worn = Worn.at(index);
        if (worn == null || !worn.accepts(item)) {
            return false;
        }
        inventory.setItem(index, item);
        return true;
    }

    /** Puts a wearable item straight into its own slot, as a shift-click does for a player. */
    boolean wearIfFree(ItemStack item) {
        Worn home = freeArmourSlotFor(item);
        if (home == null) {
            return false;
        }
        inventory.setItem(home.index, item);
        return true;
    }

    /**
     * Puts the worn row right after a click: a piece in the wrong worn slot moves to its own slot, or into the
     * pack, and empty worn slots get their marker back. Returns what did not fit anywhere.
     */
    List<ItemStack> tidy() {
        List<ItemStack> homeless = new ArrayList<>();
        for (Worn worn : Worn.values()) {
            ItemStack item = inventory.getItem(worn.index);
            if (item == null || isMarker(item) || worn.accepts(item)) {
                continue;
            }
            inventory.setItem(worn.index, null);
            if (!wearIfFree(item)) {
                homeless.addAll(inventory.addItem(item).values());
            }
        }
        markEmptySlots();
        return homeless;
    }

    void giveIronKit() {
        inventory.setItem(Worn.HELMET.index, new ItemStack(Material.IRON_HELMET));
        inventory.setItem(Worn.CHESTPLATE.index, new ItemStack(Material.IRON_CHESTPLATE));
        inventory.setItem(Worn.LEGGINGS.index, new ItemStack(Material.IRON_LEGGINGS));
        inventory.setItem(Worn.BOOTS.index, new ItemStack(Material.IRON_BOOTS));
        inventory.setItem(Worn.MAIN_HAND.index, new ItemStack(Material.IRON_SWORD));
        inventory.setItem(Worn.OFF_HAND.index, new ItemStack(Material.SHIELD));
    }

    /** Bread to eat when hurt, unless the pack already has some. */
    void giveRations() {
        if (!inventory.contains(Material.BREAD)) {
            inventory.addItem(new ItemStack(Material.BREAD, RATION_PIECES));
        }
    }

    /**
     * One piece of the first food in the pack that would not be wasted on this much missing health,
     * or null if there is none. The piece stays in the pack until it has been eaten.
     */
    ItemStack foodFor(double missingHealth) {
        for (int slot = 0; slot < STORAGE_SLOTS; slot++) {
            ItemStack item = inventory.getItem(slot);
            if (item != null && nutrition(item) > 0 && nutrition(item) <= missingHealth) {
                return item.asOne();
            }
        }
        return null;
    }

    static int nutrition(ItemStack item) {
        FoodProperties food = item.getData(DataComponentTypes.FOOD);
        return food == null ? 0 : food.nutrition();
    }

    /** Puts the worn and held items on the body. */
    void dress(Mannequin body) {
        EntityEquipment equipment = body.getEquipment();
        for (Worn worn : Worn.values()) {
            ItemStack item = inventory.getItem(worn.index);
            equipment.setItem(worn.slot, isMarker(item) ? null : item);
        }
    }

    private Worn freeArmourSlotFor(ItemStack item) {
        for (Worn worn : Worn.values()) {
            boolean ownSlot = worn != Worn.MAIN_HAND && item.getType().getEquipmentSlot() == worn.slot;
            if (ownSlot && isFree(worn)) {
                return worn;
            }
        }
        return null;
    }

    private boolean isFree(Worn worn) {
        ItemStack item = inventory.getItem(worn.index);
        return item == null || isMarker(item);
    }

    private void markEmptySlots() {
        for (Worn worn : Worn.values()) {
            if (inventory.getItem(worn.index) == null) {
                inventory.setItem(worn.index, marker(Material.LIGHT_GRAY_STAINED_GLASS_PANE, worn.label + " (empty)"));
            }
        }
    }

    private static ItemStack marker(Material material, String name) {
        ItemStack item = new ItemStack(material);
        item.editMeta(meta -> {
            meta.displayName(Component.text(name));
            meta.getPersistentDataContainer().set(MARKER, PersistentDataType.BYTE, (byte) 1);
        });
        return item;
    }
}
