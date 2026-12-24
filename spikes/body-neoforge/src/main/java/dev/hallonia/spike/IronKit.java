package dev.hallonia.spike;

import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * The companion's starting kit, on every body the session makes for it: an iron helmet, chestplate, leggings and boots
 * on their four armour slots, an iron sword in the main hand and a shield in the off hand. One of each, as the game
 * makes it new: no enchantment, wear or name. The mod has no pack, so the kit is not stored anywhere: each new body is
 * given it again.
 *
 * @platform.neoforge equipment: LivingEntity#setItemSlot(EquipmentSlot, ItemStack) puts worn and held items on the
 *     mannequin. Tested headless on 26.3 for the four armour slots and the main hand (armour_reduces_damage,
 *     attack_damage_attribute); all six on a companion's body: session_companion_wears_the_iron_kit, not run yet. A
 *     mannequin's worn items are not dropped on its death (Read, 26.3 source).
 * @platform.neoforge starting-kit: The six items are written here a second time, until the pack moves into the core
 *     (TD-29): the Paper plugin's pack gives them and puts them on the body from it. Held to these values by
 *     session_companion_wears_the_iron_kit, which writes its own six.
 */
final class IronKit {
    /** The six slots and what each wears or holds. */
    private enum Piece {
        HELMET(EquipmentSlot.HEAD, Items.IRON_HELMET),
        CHESTPLATE(EquipmentSlot.CHEST, Items.IRON_CHESTPLATE),
        LEGGINGS(EquipmentSlot.LEGS, Items.IRON_LEGGINGS),
        BOOTS(EquipmentSlot.FEET, Items.IRON_BOOTS),
        SWORD(EquipmentSlot.MAINHAND, Items.IRON_SWORD),
        SHIELD(EquipmentSlot.OFFHAND, Items.SHIELD);

        private final EquipmentSlot slot;
        private final Item item;

        Piece(EquipmentSlot slot, Item item) {
            this.slot = slot;
            this.item = item;
        }
    }

    private IronKit() {
    }

    /** Puts the six items on the body, each a new stack of one. */
    static void putOn(MannequinBody body) {
        for (Piece piece : Piece.values()) {
            body.mannequin().setItemSlot(piece.slot, new ItemStack(piece.item));
        }
    }
}
