package dev.hallonia.spike.paper;

import java.util.Comparator;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Stream;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.util.BoundingBox;

/**
 * Where a companion's body may be put beside its owner: on ground it can stand on, never in the air. Every
 * placement of the body goes through here: joining, coming back after death, {@code /companion come}, the
 * catch-up when its owner is out of walking reach, and {@code /companion fresh}.
 *
 * <p>The usual spot is just in front of the owner ({@link CompanionBody#besideOwner}). Under it, and under
 * the owner, it looks straight down for the first ground, as far as the bottom of the world, and takes the
 * one of the two nearer the usual spot. Ground right under the usual spot is the usual spot itself. The first
 * ground is the first block with something to stand on, or water, which a body floats in. It is a standing
 * place only if nothing on it or in the two blocks over it does harm and the body fits there. Nothing under
 * the owner but the void, or lava, fire or the like as the first thing below, is no standing place: then the
 * body is not put anywhere.
 *
 * @platform.paper standing-place: Block#getCollisionShape for the height of a floor and Block#isPassable for
 *     the room above it; World#getMinHeight for the bottom of the world. Tested over flat stone, a lava pit and
 *     with the owner in the air.
 * @platform.neoforge standing-place: BlockState.getCollisionShape(level, pos) and its max(Direction.Axis.Y);
 *     BlockState.getCollisionShape(...).isEmpty() for the room above; Level.getMinY. Not built.
 */
final class StandingPlace {
    /** A player's standing height, which a companion's body has too. */
    private static final double BODY_HEIGHT = 1.8;
    /** Blocks that hurt a body standing on them or in them. */
    private static final Set<Material> HARMFUL = Set.of(
            Material.LAVA, Material.FIRE, Material.SOUL_FIRE, Material.MAGMA_BLOCK, Material.CAMPFIRE,
            Material.SOUL_CAMPFIRE, Material.CACTUS, Material.SWEET_BERRY_BUSH, Material.WITHER_ROSE,
            Material.POWDER_SNOW, Material.POINTED_DRIPSTONE);

    private StandingPlace() {
    }

    /** True if this block hurts a body standing on it or in it. The way-finding keeps out of it too ({@link BlockTerrain}). */
    static boolean isHarmful(Block block) {
        return HARMFUL.contains(block.getType());
    }

    /** Where to put the body beside its owner, facing them; null if there is no standing place. */
    static Location besideOwner(Owner owner) {
        Location usual = CompanionBody.besideOwner(owner);
        Location underOwner = owner.location();
        underOwner.setYaw(usual.getYaw());
        underOwner.setPitch(usual.getPitch());
        return Stream.of(groundBelow(usual), groundBelow(underOwner))
                .filter(Objects::nonNull)
                .min(Comparator.comparingDouble(place -> place.distanceSquared(usual)))
                .orElse(null);
    }

    /** The spot moved down onto the first ground under it, if that is a standing place; null otherwise. */
    static Location groundBelow(Location spot) {
        World world = spot.getWorld();
        for (int y = spot.getBlockY(); y >= world.getMinHeight(); y--) {
            Block block = world.getBlockAt(spot.getBlockX(), y, spot.getBlockZ());
            if (isHarmful(block)) {
                return null;
            }
            Double top = topOf(block);
            if (top != null) {
                return hasRoomAbove(block, top) ? atHeight(spot, top) : null;
            }
        }
        return null;
    }

    /** The height a body stands at on this block: the top of what it collides with, or of water. Null if it falls through. */
    private static Double topOf(Block block) {
        if (block.getType() == Material.WATER) {
            return block.getY() + 1.0;
        }
        double highest = -1.0;
        for (BoundingBox box : block.getCollisionShape().getBoundingBoxes()) {
            highest = Math.max(highest, box.getMaxY());
        }
        return highest < 0.0 ? null : block.getY() + highest;
    }

    /** True if every block a body standing at this height would be in is free to stand in and does no harm. */
    private static boolean hasRoomAbove(Block floor, double top) {
        int highest = (int) Math.floor(top + BODY_HEIGHT);
        for (int y = floor.getY() + 1; y <= highest; y++) {
            Block space = floor.getWorld().getBlockAt(floor.getX(), y, floor.getZ());
            if (!space.isPassable() || isHarmful(space)) {
                return false;
            }
        }
        return true;
    }

    private static Location atHeight(Location spot, double height) {
        Location place = spot.clone();
        place.setY(height);
        return place;
    }
}
