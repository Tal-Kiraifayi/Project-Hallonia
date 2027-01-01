package dev.hallonia.spike;

import net.minecraft.core.component.DataComponents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.decoration.Mannequin;

/**
 * Raises and lowers whatever blocking item is in the off hand, as a player's right click does. The game then blocks
 * hits from the front by itself.
 *
 * @platform.neoforge shield-raise: LivingEntity#startUsingItem(InteractionHand.OFF_HAND) for an item with the
 *     BLOCKS_ATTACKS component, and stopUsingItem. Taking it up posts NeoForge's LivingEntityUseItemEvent.Start;
 *     letting it go posts no event, and only tells the item. While it is up the game posts the event's Tick in the
 *     body's own tick, where a throw is not ours to end (LIM-29). Read (26.3 source); not run yet: Hypothesis
 *     (shield_alone_blocks).
 * @platform.neoforge shield-block: No rule of our own: LivingEntity#hurtServer applies the block for any living entity
 *     (applyItemBlocking), with the shield's own delay, arc and damage types. Read (26.3 source); not run yet:
 *     Hypothesis (shield_alone_blocks).
 */
final class ShieldArm {
    private ShieldArm() {
    }

    static void raise(Mannequin body, Contained contained) {
        if (!body.isUsingItem() && body.getOffhandItem().has(DataComponents.BLOCKS_ATTACKS)) {
            contained.run("raising a companion's shield", () -> body.startUsingItem(InteractionHand.OFF_HAND));
        }
    }

    static void lower(Mannequin body, Contained contained) {
        if (isRaised(body)) {
            contained.run("lowering a companion's shield", body::stopUsingItem);
        }
    }

    static boolean isRaised(Mannequin body) {
        return body.isUsingItem() && body.getUsedItemHand() == InteractionHand.OFF_HAND;
    }
}
