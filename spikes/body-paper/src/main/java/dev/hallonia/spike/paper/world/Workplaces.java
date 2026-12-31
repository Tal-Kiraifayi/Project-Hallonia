package dev.hallonia.spike.paper.world;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;

/**
 * Finds the block a companion works at: a crafting table or a furnace that is already in the world. The
 * game's own blocks do the work, so a companion needs one near enough to walk to.
 *
 * @platform.paper workplace-search: World.getBlockAt and Block.getType over a small box. Tested.
 * @platform.neoforge workplace-search: BlockPos.betweenClosed and level.getBlockState over the same box. Not built.
 */
public final class Workplaces {
    /** How far a companion looks for a table or furnace. The same reach as its search for a bed. */
    public static final int SEARCH_RADIUS = 8;
    private static final int SEARCH_HEIGHT = 2;

    private Workplaces() {
    }

    /**
     * The nearest block of this type within reach of a place, or null if there is none. A block whose column is not
     * loaded is none, and is not read ({@link LoadedColumn}).
     */
    public static Block nearest(Location from, Material type) {
        Block centre = from.getBlock();
        Block nearest = null;
        double nearestDistance = Double.MAX_VALUE;
        for (int dx = -SEARCH_RADIUS; dx <= SEARCH_RADIUS; dx++) {
            for (int dy = -SEARCH_HEIGHT; dy <= SEARCH_HEIGHT; dy++) {
                for (int dz = -SEARCH_RADIUS; dz <= SEARCH_RADIUS; dz++) {
                    Block block = centre.getRelative(dx, dy, dz);
                    double distance = middleOf(block).distanceSquared(from);
                    if (distance < nearestDistance && LoadedColumn.isLoaded(block) && block.getType() == type) {
                        nearest = block;
                        nearestDistance = distance;
                    }
                }
            }
        }
        return nearest;
    }

    public static Location middleOf(Block block) {
        return block.getLocation().add(0.5, 0.0, 0.5);
    }
}
