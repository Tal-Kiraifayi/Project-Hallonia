package dev.hallonia.spike.paper.world;

import java.util.Comparator;
import java.util.Set;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.block.Block;
import org.bukkit.block.data.Ageable;

/**
 * The crops a companion harvests: what a farmer villager harvests. A plant on farmland that is fully grown
 * and that grows from one of the seeds the game lets a villager plant: wheat, carrots, potatoes, beetroot,
 * and the two sniffer plants. Melon and pumpkin stems are left alone: a stem is not the harvest.
 *
 * @platform.paper crop-search: The CROPS block tag, Ageable#getAge against getMaximumAge on the block data,
 *     and BlockData#getPlacementMaterial with the ITEMS_VILLAGER_PLANTABLE_SEEDS tag for the seed. Tested for wheat.
 * @platform.neoforge crop-search: CropBlock.isMaxAge(state), and the seed from the block's own item with
 *     ItemTags.VILLAGER_PLANTABLE_SEEDS, as the game's HarvestFarmland does. Not built.
 */
public final class Crops {
    private static final int SEARCH_UP_AND_DOWN = 4;

    private Crops() {
    }

    /**
     * The ripe crop nearest to {@code from}, among those within {@code range} blocks of {@code centre} and
     * not in {@code skip}. Null if there is none.
     */
    public static Block nearestRipe(Location from, Location centre, double range, Set<Block> skip) {
        Block middle = centre.getBlock();
        Block nearest = null;
        double nearestDistance = Double.MAX_VALUE;
        int reach = (int) Math.ceil(range);
        for (int dx = -reach; dx <= reach; dx++) {
            for (int dz = -reach; dz <= reach; dz++) {
                for (int dy = -SEARCH_UP_AND_DOWN; dy <= SEARCH_UP_AND_DOWN && Math.hypot(dx, dz) <= range; dy++) {
                    Block block = middle.getRelative(dx, dy, dz);
                    double distance = block.getLocation().add(0.5, 0.0, 0.5).distanceSquared(from);
                    if (distance < nearestDistance && isRipe(block) && !skip.contains(block)) {
                        nearest = block;
                        nearestDistance = distance;
                    }
                }
            }
        }
        return nearest;
    }

    /**
     * True for a ripe crop a villager would harvest. A block whose column is not loaded is not ripe, and nothing in it is
     * read ({@link LoadedColumn}): asked of every block the search covers, and of the chosen plot each harvest tick.
     */
    public static boolean isRipe(Block block) {
        return LoadedColumn.isLoaded(block)
                && Tag.CROPS.isTagged(block.getType())
                && block.getRelative(0, -1, 0).getType() == Material.FARMLAND
                && block.getBlockData() instanceof Ageable plant
                && plant.getAge() == plant.getMaximumAge()
                && Tag.ITEMS_VILLAGER_PLANTABLE_SEEDS.isTagged(seedFor(block.getType()));
    }

    /** The item that plants this crop: wheat seeds for wheat, a carrot for carrots. */
    public static Material seedFor(Material crop) {
        return crop.createBlockData().getPlacementMaterial();
    }
}
