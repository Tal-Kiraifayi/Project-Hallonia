package dev.hallonia.spike.paper;

import java.util.Optional;
import java.util.UUID;
import org.bukkit.Material;
import org.bukkit.entity.Mannequin;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityResurrectEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

/**
 * A totem that saved a companion is gone from its pack and from the record at once (HAL-DEF-41). The body holds copies
 * of the pack's items, so the game uses up the body's copy and the pack, which holds the original, would give the same
 * totem to the next dressing. Heard at {@code MONITOR} and only if nobody cancelled the resurrection: a cancelled one
 * leaves the totem where it is. The game raises the event for the main hand, and for the off hand only if the main
 * hand's was cancelled, so one rescue takes one totem. It is raised before the game takes its totem from the body's
 * hand, so the body's hand still shows what is being used ({@link #handOf}).
 *
 * @platform.paper used-totem: EntityResurrectEvent, not cancelled, at EventPriority.MONITOR: one of what the body holds
 *     in the hand that was used goes from the pack, and the owner's record is written in the same call (a kill right
 *     after finds it written). The order of the game's event and its taking the totem from the hand, and that the
 *     event's hand is null only for a totem the game did not find in a hand, are read from memory of the game's code:
 *     Hypothesis until a server ran the checks.
 * @platform.neoforge used-totem: Not needed. The body holds the pack's own stacks, so what the game uses up is gone from
 *     the pack in the same moment. Tested on the mod by pack_totem_is_used_up (GitHub run 53094152712).
 */
final class UsedTotems implements Listener {
    private final DemoMode demo;

    UsedTotems(DemoMode demo) {
        this.demo = demo;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onResurrect(EntityResurrectEvent event) {
        if (!(event.getEntity() instanceof Mannequin body)) {
            return;
        }
        Optional<UUID> owner = demo.ownerOfBody(body);
        if (owner.isEmpty()) {
            return;
        }
        EquipmentSlot hand = handOf(event, body);
        ItemStack shown = body.getEquipment().getItem(hand);
        Material kind = shown.isEmpty() ? null : shown.getType();
        if (demo.of(owner.get()).pack().usedUpOne(hand, kind)) {
            demo.recordNow(owner.get());
        }
    }

    /** The hand the game used; with none named, the main hand, or the off hand if the main hand shows nothing. */
    private static EquipmentSlot handOf(EntityResurrectEvent event, Mannequin body) {
        EquipmentSlot named = event.getHand();
        if (named != null) {
            return named;
        }
        return body.getEquipment().getItemInMainHand().isEmpty() ? EquipmentSlot.OFF_HAND : EquipmentSlot.HAND;
    }
}
