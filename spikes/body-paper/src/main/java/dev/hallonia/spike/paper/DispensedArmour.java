package dev.hallonia.spike.paper;

import dev.hallonia.spike.paper.pack.CompanionPack;
import java.util.UUID;
import org.bukkit.entity.Mannequin;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockDispenseArmorEvent;
import org.bukkit.inventory.ItemStack;

/**
 * Armour or a shield that a dispenser puts on a companion goes into the slot of its pack, as if its owner had put it
 * there (HAL-DEF-42; the owner, 2026-12-31): else the next dressing would take it off, and it would be nowhere. What
 * the pack cannot take the dispenser throws out as it does any item: its slot is filled, it is too heavy, items are in
 * doubt, the companion stands still or leaves, or its owner is not here, whose file is written.
 *
 * <p><b>A written exception to Paper's rule that a MONITOR handler changes nothing,</b> as the keys' is
 * ({@link PackRecordEvents#onKeyLeftToTheGame}). Why: the event comes before the piece leaves the dispenser, so taken
 * into the pack earlier it would be twice if a later handler cancelled the event. Limits: a handler at MONITOR after
 * this one that cancels, and a plugin that changes the piece into one the game dispenses in another way.
 *
 * @platform.paper dispenser-armour: BlockDispenseArmorEvent at EventPriority.MONITOR, called before the game sets the
 *     body's slot and takes the piece out of the dispenser; cancelled, the game throws the piece out as an ordinary
 *     item. Read in Paper's 26.3 patch of EquipmentDispenseItemBehavior; Tested headless by the dispenser_armour_
 *     checks (GitHub run
 *     53103259403).
 */
final class DispensedArmour implements Listener {
    private final CompanionRoster companions;

    DispensedArmour(CompanionRoster companions) {
        this.companions = companions;
    }

    /** Cancelled before the move and let go after it: a move that throws was undone, and the piece is thrown out. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDispense(BlockDispenseArmorEvent event) {
        if (!(event.getTargetEntity() instanceof Mannequin body)) {
            return;
        }
        companions.ownerOf(body).ifPresent(ownerId -> {
            event.setCancelled(true);
            if (isTakenIn(ownerId, event.getItem())) {
                event.setCancelled(false);
                companions.recordNow(ownerId);
            }
        });
    }

    private boolean isTakenIn(UUID ownerId, ItemStack piece) {
        CompanionPack pack = companions.of(ownerId).pack();
        if (!companions.isHere(ownerId) || pack.movesNothing() || pack.moves().inDoubt()
                || !pack.hasFreeSlotFor(piece) || pack.refusalFor(piece, null) != null) {
            return false;
        }
        pack.moves().run(piece + " from a dispenser", () -> pack.wearIfFree(piece), pack.asItIs());
        return true;
    }
}
