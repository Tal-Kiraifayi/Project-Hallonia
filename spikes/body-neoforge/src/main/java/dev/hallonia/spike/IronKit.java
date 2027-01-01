package dev.hallonia.spike;

import dev.hallonia.spike.core.PackRules.Worn;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * A new companion's starting kit: an iron helmet, chestplate, leggings and boots, an iron sword for the main hand and a
 * shield for the off hand. One of each, as the game makes it new: no enchantment, wear or name. In the play start it
 * lies in a new companion's pack ({@link CompanionPack}), once, and the body wears what the pack holds. A check whose
 * session has no packs puts it on each body itself ({@link #putOn}).
 *
 * @platform.neoforge equipment: LivingEntity#setItemSlot(EquipmentSlot, ItemStack) puts worn and held items on the
 *     mannequin. Tested headless on 26.3 for the four armour slots and the main hand (armour_reduces_damage,
 *     attack_damage_attribute); all six on a companion's body: session_companion_wears_the_iron_kit. A
 *     mannequin's worn items are not dropped on its death (Read, 26.3 source).
 * @platform.neoforge starting-kit: The six items are written here a second time (TD-29): the core has no game types.
 *     Held to these values by session_companion_wears_the_iron_kit and pack_of_a_new_companion, which write their own.
 */
final class IronKit {
    /** The six worn slots and what lies in each. */
    private enum Piece {
        HELMET(Worn.HELMET, Items.IRON_HELMET),
        CHESTPLATE(Worn.CHESTPLATE, Items.IRON_CHESTPLATE),
        LEGGINGS(Worn.LEGGINGS, Items.IRON_LEGGINGS),
        BOOTS(Worn.BOOTS, Items.IRON_BOOTS),
        SWORD(Worn.MAIN_HAND, Items.IRON_SWORD),
        SHIELD(Worn.OFF_HAND, Items.SHIELD);

        private final Worn worn;
        private final Item item;

        Piece(Worn worn, Item item) {
            this.worn = worn;
            this.item = item;
        }
    }

    private IronKit() {
    }

    /** The kit's piece for this slot, a new stack of one. */
    static ItemStack pieceFor(Worn worn) {
        for (Piece piece : Piece.values()) {
            if (piece.worn == worn) {
                return new ItemStack(piece.item);
            }
        }
        throw new IllegalArgumentException("The kit has nothing for " + worn);
    }

    /** Puts the six items on the body, each a new stack of one. */
    static void putOn(MannequinBody body) {
        for (Worn worn : Worn.values()) {
            body.mannequin().setItemSlot(CompanionPack.slotOf(worn), pieceFor(worn));
        }
    }
}
