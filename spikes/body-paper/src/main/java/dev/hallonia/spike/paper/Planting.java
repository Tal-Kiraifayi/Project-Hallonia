package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.Pauses;
import dev.hallonia.spike.core.PutBack;
import dev.hallonia.spike.paper.owner.ProtectedPlaces;
import java.util.List;
import java.util.function.BooleanSupplier;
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
        /** The spot is taken, or the game says it cannot grow there. */
        CANNOT_GROW_THERE,
        /** Another plugin does not let the owner plant there. */
        PROTECTED,
        /** The owner cannot be asked now, offline or in another world. */
        OWNER_AWAY,
        /**
         * The job was paused, or its body gone, while the owner was asked: the answer is not used, nothing is planted.
         */
        CANCELLED,
        PLANTED
    }

    private Planting() {
    }

    /**
     * Plants {@code young} at {@code spot}, taking one {@code from} out of the pack. The spot is a tree's foot or a crop's
     * plot, found loaded by its search some ticks before; a spot whose column is no longer loaded cannot be grown on, and
     * is not read ({@link LoadedColumn}). The one it takes is of that kind whatever its name, and it is gone from the
     * pack only if the plant stands. Other plugins are asked as the owner before anything is moved, and as their
     * listeners may move items or change the spot, both are looked at again after a yes. {@code pauses} are the job's.
     */
    static Result plant(Worker worker, Block spot, Material from, BlockData young, Pauses pauses) {
        Inventory pack = worker.pack().getInventory();
        int seed = pack.first(from);
        if (seed < 0) {
            return Result.NOTHING_TO_PLANT;
        }
        if (!canGrowAt(spot, young)) {
            return Result.CANNOT_GROW_THERE;
        }
        ProtectedPlaces owners = worker.owner().protectedPlaces();
        if (!owners.canBeAskedAbout(spot)) {
            return Result.OWNER_AWAY;
        }
        BooleanSupplier paused = pauses.sinceNow();
        boolean allowed = owners.mayPlant(spot, young, pack.getItem(seed).asQuantity(1));
        if (paused.getAsBoolean() || !worker.body().isValid()) {
            return Result.CANCELLED;
        }
        return allowed ? plantAllowed(worker, spot, from, young) : Result.PROTECTED;
    }

    private static Result plantAllowed(Worker worker, Block spot, Material from, BlockData young) {
        Inventory pack = worker.pack().getInventory();
        int slot = pack.first(from);
        if (slot < 0) {
            return Result.NOTHING_TO_PLANT;
        }
        if (!canGrowAt(spot, young)) {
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

    private static boolean canGrowAt(Block spot, BlockData young) {
        return LoadedColumn.isLoaded(spot) && spot.getType().isAir() && spot.canPlace(young);
    }
}
