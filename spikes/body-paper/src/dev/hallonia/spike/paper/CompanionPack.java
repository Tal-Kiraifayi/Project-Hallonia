package dev.hallonia.spike.paper;

import java.util.List;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Mannequin;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;

/**
 * A companion's inventory, laid out like a player's: four rows of pack, then a row of worn and held items.
 * What sits in the worn and held slots is what the body shows.
 */
final class CompanionPack implements InventoryHolder {
    private static final int SIZE = 45;
    private static final int HELMET = 36;
    private static final int CHESTPLATE = 37;
    private static final int LEGGINGS = 38;
    private static final int BOOTS = 39;
    private static final int MAIN_HAND = 40;
    private static final int OFF_HAND = 41;
    private static final List<Integer> LABEL_SLOTS = List.of(42, 43, 44);

    private final Inventory inventory;

    CompanionPack(String companionName) {
        inventory = Bukkit.createInventory(this, SIZE, Component.text(companionName + "'s pack"));
        ItemStack label = new ItemStack(Material.GRAY_STAINED_GLASS_PANE);
        label.editMeta(meta -> meta.displayName(
                Component.text("This row: helmet, chestplate, leggings, boots, main hand, off hand")));
        LABEL_SLOTS.forEach(slot -> inventory.setItem(slot, label));
    }

    @Override
    public Inventory getInventory() {
        return inventory;
    }

    boolean isLabel(int slot) {
        return LABEL_SLOTS.contains(slot);
    }

    void giveIronKit() {
        inventory.setItem(HELMET, new ItemStack(Material.IRON_HELMET));
        inventory.setItem(CHESTPLATE, new ItemStack(Material.IRON_CHESTPLATE));
        inventory.setItem(LEGGINGS, new ItemStack(Material.IRON_LEGGINGS));
        inventory.setItem(BOOTS, new ItemStack(Material.IRON_BOOTS));
        inventory.setItem(MAIN_HAND, new ItemStack(Material.IRON_SWORD));
        inventory.setItem(OFF_HAND, new ItemStack(Material.SHIELD));
    }

    /** Puts the worn and held items on the body. */
    void dress(Mannequin body) {
        EntityEquipment equipment = body.getEquipment();
        equipment.setHelmet(inventory.getItem(HELMET));
        equipment.setChestplate(inventory.getItem(CHESTPLATE));
        equipment.setLeggings(inventory.getItem(LEGGINGS));
        equipment.setBoots(inventory.getItem(BOOTS));
        equipment.setItemInMainHand(inventory.getItem(MAIN_HAND));
        equipment.setItemInOffHand(inventory.getItem(OFF_HAND));
    }
}
