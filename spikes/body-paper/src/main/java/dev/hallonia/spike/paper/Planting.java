package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.PutBack;
import java.util.List;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

/**
 * Puts a young plant back where a gathering errand took one: a sapling where a trunk stood, a crop on its
 * plot. One item of what it grows from is taken from the pack. Each errand words what happened its own way.
 *
 * @platform.paper sapling-place: Block#canPlace(BlockData) for the game's own "can this grow here", then
 *     setBlockData and the block's place sound. Tested for the block; the sound and the arm swing are untested.
 * @platform.neoforge sapling-place: BlockState.canSurvive(level, pos), level.setBlockAndUpdate and the
 *     block's place sound. Not built.
 * @platform.paper crop-plant: Block#canPlace(BlockData) for the game's own "can this grow here", then
 *     setBlockData with the crop at age 0, and one seed taken from the pack. Tested for wheat.
 * @platform.neoforge crop-plant: BlockState.canSurvive(level, pos) and level.setBlockAndUpdate with the
 *     crop's default state, as the game's HarvestFarmland does. Not built.
 */
final class Planting {
    enum Result {
        /** The pack has nothing to plant it from. */
        NOTHING_TO_PLANT,
        /** The spot is taken, the game says it cannot grow there, or a plugin refused the change. */
        CANNOT_GROW_THERE,
        PLANTED
    }

    private Planting() {
    }

    /**
     * Plants {@code young} at {@code spot}, taking one {@code from} out of the pack. The spot is a tree's foot or a crop's
     * plot, found loaded by its search some ticks before; a spot whose column is no longer loaded cannot be grown on, and
     * is not read ({@link LoadedColumn}). The one it takes is of that kind whatever its name, and it is gone from the
     * pack only if the plant stands.
     */
    static Result plant(Worker worker, Block spot, Material from, BlockData young) {
        Inventory pack = worker.pack().getInventory();
        int slot = pack.first(from);
        if (slot < 0) {
            return Result.NOTHING_TO_PLANT;
        }
        if (!LoadedColumn.isLoaded(spot) || !spot.getType().isAir() || !spot.canPlace(young)
                || !BlockChanges.allowed(worker.body(), spot, young)) {
            return Result.CANNOT_GROW_THERE;
        }
        ItemStack held = pack.getItem(slot).clone();
        worker.pack().moves().run("1 of " + held + " into the ground", () -> {
            pack.setItem(slot, held.getAmount() == 1 ? null : held.asQuantity(held.getAmount() - 1));
            spot.setBlockData(young);
        }, worker.pack().asItIs().and(new PutBack(List.of(new PutBack.Place<BlockData>("the ground it grows on",
                spot.getBlockData(), spot::getBlockData, spot::setBlockData, BlockData::equals)))));
        worker.body().swingMainHand();
        spot.getWorld().playSound(spot.getLocation(), young.getSoundGroup().getPlaceSound(), 1.0F, 1.0F);
        return Result.PLANTED;
    }
}
