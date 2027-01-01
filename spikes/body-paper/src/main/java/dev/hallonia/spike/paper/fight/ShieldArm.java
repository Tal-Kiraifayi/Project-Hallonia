package dev.hallonia.spike.paper.fight;

import io.papermc.paper.datacomponent.DataComponentTypes;
import org.bukkit.entity.Mannequin;
import org.bukkit.inventory.EquipmentSlot;

/**
 * Raises and lowers whatever blocking item is in the off hand, through the item-use call a player's client
 * triggers. The game then blocks hits from the front as it does for a player. Two things it does only for
 * players: wearing the shield down, and the cooldown after an axe knocks it aside.
 *
 * @platform.paper shield-raise: startUsingItem(EquipmentSlot.OFF_HAND) and clearActiveItem. Tested.
 * @platform.neoforge shield-raise: The game's startUsingItem(InteractionHand.OFF_HAND) and stopUsingItem, in the mod's
 *     ShieldArm. Tested headless on the mod (GitHub run 53082608062).
 * @platform.both shield-wear: The game wears a shield down, and lets an axe knock it aside, for players only.
 *     A companion's shield does neither unless Hallonia adds it: only Player#blockUsingItem calls
 *     BlocksAttacks#disable. Read from code.
 */
public final class ShieldArm {
    private ShieldArm() {
    }

    static void raise(Mannequin body) {
        if (!body.hasActiveItem() && body.getEquipment().getItemInOffHand().hasData(DataComponentTypes.BLOCKS_ATTACKS)) {
            body.startUsingItem(EquipmentSlot.OFF_HAND);
        }
    }

    public static void lower(Mannequin body) {
        if (isRaised(body)) {
            body.clearActiveItem();
        }
    }

    public static boolean isRaised(Mannequin body) {
        return body.hasActiveItem() && body.getActiveItemHand() == EquipmentSlot.OFF_HAND;
    }
}
