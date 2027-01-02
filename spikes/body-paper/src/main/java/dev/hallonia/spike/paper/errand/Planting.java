package dev.hallonia.spike.paper.errand;

import dev.hallonia.spike.core.GiveBack;
import dev.hallonia.spike.core.Pauses;
import dev.hallonia.spike.core.PutBack;
import dev.hallonia.spike.paper.owner.ProtectedPlaces;
import dev.hallonia.spike.paper.owner.ProtectedPlaces.PlantAnswer;
import dev.hallonia.spike.paper.pack.PackHandOver;
import dev.hallonia.spike.paper.pack.PackStore;
import dev.hallonia.spike.paper.work.Toolbelt;
import dev.hallonia.spike.paper.work.Worker;
import dev.hallonia.spike.paper.world.LoadedColumn;
import dev.hallonia.spike.paper.world.Workplaces;
import java.util.List;
import java.util.function.BooleanSupplier;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

/**
 * Puts a young plant back where a gathering errand took one: a sapling where a trunk stood, a crop on its
 * plot. One item of what it grows from is taken from the pack. Each errand words what happened its own way.
 *
 * <p>The seed is taken before other plugins are asked and given back on a no, and not taken after a yes: a listener can
 * turn the plant into an item or a tree, or empty the pack, and a seed not yet paid would then be had for nothing.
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
public final class Planting {
    public enum Result {
        /** The pack has nothing to plant it from. */
        NOTHING_TO_PLANT,
        /** The spot is taken, or the game says it cannot grow there. */
        CANNOT_GROW_THERE,
        /** Another plugin does not let the owner plant there. */
        PROTECTED,
        /** The owner cannot be asked now, offline or in another world. */
        OWNER_AWAY,
        /** The owner is dead: nobody is asked and the seed is in the pack. To be tried again on the next tick. */
        OWNER_DEAD,
        /**
         * The job was paused, or its body gone, while the owner was asked: the answer is not used, nothing is planted.
         */
        CANCELLED,
        /** Another plugin allowed it, but broke the plant or made something else of it: the seed went with it. */
        SEED_SPENT,
        PLANTED
    }

    private Planting() {
    }

    /**
     * Plants {@code young} at {@code spot}, taking one {@code from} out of the pack. The spot is a tree's foot or a crop's
     * plot, found loaded by its search some ticks before; a spot whose column is no longer loaded cannot be grown on, and
     * is not read ({@link LoadedColumn}). The one it takes is of that kind whatever its name: that very piece is what
     * the other plugins are asked about, as the owner, and what is planted, and no other is taken in its place. As
     * their listeners may change the spot, it is looked at again after a yes. For a dead owner nobody is asked
     * ({@link Result#OWNER_DEAD}). {@code pauses} are the job's.
     */
    public static Result plant(Worker worker, Block spot, Material from, BlockData young, Pauses pauses) {
        Inventory pack = worker.pack().getInventory();
        int slot = pack.first(from);
        if (slot < 0) {
            return Result.NOTHING_TO_PLANT;
        }
        if (!canGrowAt(spot, young)) {
            return Result.CANNOT_GROW_THERE;
        }
        ProtectedPlaces owners = worker.owner().protectedPlaces();
        if (!owners.canBeAskedAbout(spot)) {
            return Result.OWNER_AWAY;
        }
        if (owners.mustWaitToAskAbout(spot)) {
            return Result.OWNER_DEAD;
        }
        BooleanSupplier paused = pauses.sinceNow();
        ItemStack seed = takeOne(worker, slot);
        boolean seedIsOurs = true;
        try {
            PlantAnswer answer = owners.mayPlant(spot, young, seed.clone());
            seedIsOurs = !answer.seedSpent();
            if (paused.getAsBoolean() || !worker.body().isValid()) {
                return Result.CANCELLED;
            }
            if (!answer.allowed() && owners.mustWaitToAskAbout(spot)) {
                // They died inside the question: no refusal of theirs.
                return Result.OWNER_DEAD;
            }
            if (!answer.allowed()) {
                return owners.canBeAskedAbout(spot) ? Result.PROTECTED : Result.OWNER_AWAY;
            }
            if (answer.seedSpent()) {
                return Result.SEED_SPENT;
            }
            if (!canGrowAt(spot, young)) {
                return Result.CANNOT_GROW_THERE;
            }
            putInTheGround(worker, spot, young);
            seedIsOurs = false;
            worker.body().swingMainHand();
            spot.getWorld().playSound(spot.getLocation(), young.getSoundGroup().getPlaceSound(), 1.0F, 1.0F);
            return Result.PLANTED;
        } catch (GiveBack.UndoFailed inDoubt) {
            // Whether the plant stands is not known, so its seed is not given back as well.
            seedIsOurs = false;
            throw inDoubt;
        } finally {
            if (seedIsOurs) {
                giveBack(worker, seed, spot);
            }
        }
    }

    private static ItemStack takeOne(Worker worker, int slot) {
        Inventory pack = worker.pack().getInventory();
        ItemStack held = pack.getItem(slot).clone();
        worker.pack().moves().run("1 of " + held + " out of the pack, to be planted",
                () -> pack.setItem(slot, held.getAmount() == 1 ? null : held.asQuantity(held.getAmount() - 1)),
                worker.pack().asItIs());
        return held.asQuantity(1);
    }

    private static void putInTheGround(Worker worker, Block spot, BlockData young) {
        worker.pack().moves().run(young.getMaterial() + " into the ground", () -> spot.setBlockData(young),
                new PutBack(List.of(new PutBack.Place<BlockData>("the ground it grows on", spot.getBlockData(),
                        spot::getBlockData, spot::setBlockData, BlockData::equals))));
    }

    /**
     * Back into the pack. Where that cannot be, the pack full, not to be moved into, or its companion's body gone, it
     * falls where it was to grow, and is never in two places. Lost, and said so in the log, only if another plugin
     * refuses the drop as well: not supported (known issue LIM-25).
     */
    private static void giveBack(Worker worker, ItemStack seed, Block spot) {
        boolean[] isIn = {false};
        if (worker.body().isValid()) {
            PackStore pack = PackStore.of(worker.pack());
            try {
                worker.pack().moves().run(seed + " back into the pack", () -> isIn[0] = pack.add(seed) == 0,
                        pack.snapshot());
            } catch (GiveBack.UndoFailed inDoubt) {
                throw inDoubt;
            } catch (RuntimeException notMoved) {
                isIn[0] = false;
            }
        }
        if (!isIn[0]) {
            Location where = Workplaces.middleOf(spot);
            try {
                PackHandOver.drop(where, seed);
            } catch (IllegalStateException notInTheWorld) {
                Throwable cause = notInTheWorld.getCause() == null ? notInTheWorld : notInTheWorld.getCause();
                worker.say().accept("lost 1 " + Toolbelt.name(seed) + ": it was not planted, could not go back into"
                        + " the pack, and could not be dropped, as when another plugin refuses that: not supported;"
                        + " cause: " + cause);
            }
        }
    }

    private static boolean canGrowAt(Block spot, BlockData young) {
        return LoadedColumn.isLoaded(spot) && spot.getType().isAir() && spot.canPlace(young);
    }
}
