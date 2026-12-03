package dev.hallonia.spike.paper;

import io.papermc.paper.datacomponent.DataComponentTypes;
import org.bukkit.entity.Mannequin;
import org.bukkit.inventory.EquipmentSlot;

/**
 * Raises and lowers whatever blocking item is in the off hand, through the item-use call a player's client
 * triggers. The game then blocks hits from the front as it does for a player. Two things it does only for
 * players: wearing the shield down, and the cooldown after an axe knocks it aside.
 */
final class ShieldArm {
    private ShieldArm() {
    }

    static void raise(Mannequin body) {
        if (!body.hasActiveItem() && body.getEquipment().getItemInOffHand().hasData(DataComponentTypes.BLOCKS_ATTACKS)) {
            body.startUsingItem(EquipmentSlot.OFF_HAND);
        }
    }

    static void lower(Mannequin body) {
        if (isRaised(body)) {
            body.clearActiveItem();
        }
    }

    static boolean isRaised(Mannequin body) {
        return body.hasActiveItem() && body.getActiveItemHand() == EquipmentSlot.OFF_HAND;
    }
}
