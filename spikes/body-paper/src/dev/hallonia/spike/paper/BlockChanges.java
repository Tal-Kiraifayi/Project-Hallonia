package dev.hallonia.spike.paper;

import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Mannequin;
import org.bukkit.event.entity.EntityChangeBlockEvent;

/**
 * Asks the other plugins on the server before a companion breaks or places a block.
 *
 * <p>A block-break event names a player, and a companion is not one, so nothing on the server would hear of
 * a companion's block changes: a land-protection plugin could not stop them. The server already has an event
 * for a block changed by something that is not a player, and raises it itself when a villager harvests or
 * plants a crop (read from Paper's patch to HarvestFarmland). The companion raises the same event and
 * leaves the block alone if any plugin cancels it.
 *
 * @platform.paper block-change-event: Block#breakNaturally and setBlockData raise no event that names who did
 *     it, so the adapter raises EntityChangeBlockEvent for the body first and honours a cancel. Tested: one
 *     event per block, a cancelled one leaves the block standing, and no BlockBreakEvent, BlockDestroyEvent
 *     or BlockDropItemEvent is raised. Protection plugins see a mannequin, not the owner: whether they should
 *     be asked in the owner's name is an open product question.
 * @platform.neoforge block-change-event: The game's break event (BlockEvent.BreakEvent) names a player too. Which
 *     event the adapter raises for a companion has not been looked up. Not built.
 */
final class BlockChanges {
    private BlockChanges() {
    }

    /** True if no plugin objects to this body turning this block into {@code becomes}. */
    static boolean allowed(Mannequin body, Block block, BlockData becomes) {
        return new EntityChangeBlockEvent(body, block, becomes).callEvent();
    }
}
