package dev.hallonia.spike.paper;

import io.papermc.paper.datacomponent.DataComponentTypes;
import java.util.Optional;
import java.util.UUID;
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
 * leaves the totem where it is. Read from Paper 26.3's bytecode: one event per death, raised after both hands were
 * searched and before the game shrinks the stack it found, so the named hand still shows what is being used and one
 * rescue takes one totem. Only an item with death protection is taken from the pack, so a rescue that another plugin
 * un-cancelled with no totem takes nothing.
 *
 * @platform.paper used-totem: EntityResurrectEvent, not cancelled, at EventPriority.MONITOR: one of what the body holds
 *     in the hand that was used goes from the pack, and the owner's record is written in the same call (a kill right
 *     after finds it written). The order is read from Paper 26.3's bytecode; its checks passed in GitHub run
 *     53111885139 (5 of 5 Paper starts). A whole stop and start between the rescue and the write: Hypothesis.
 * @platform.neoforge used-totem: Not needed. The body holds the pack's own stacks, so what the game uses up is gone
 *     from the pack in the same moment. Tested on the mod by pack_totem_is_used_up (GitHub run 53094152712).
 */
final class UsedTotems implements Listener {
    private final CompanionRoster companions;

    UsedTotems(CompanionRoster companions) {
        this.companions = companions;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onResurrect(EntityResurrectEvent event) {
        if (!(event.getEntity() instanceof Mannequin body)) {
            return;
        }
        Optional<UUID> owner = companions.ownerOf(body);
        if (owner.isEmpty()) {
            return;
        }
        EquipmentSlot hand = event.getHand();
        if (hand == null) {
            return;
        }
        // Another plugin can un-cancel a rescue with no totem: the game then takes nothing, and neither do we.
        ItemStack shown = body.getEquipment().getItem(hand);
        if (shown.isEmpty() || !shown.hasData(DataComponentTypes.DEATH_PROTECTION)) {
            return;
        }
        if (companions.of(owner.get()).pack().usedUpOne(hand, shown.getType())) {
            companions.recordNow(owner.get());
        }
    }
}
