package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.Terrain;
import java.util.OptionalDouble;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Openable;
import org.bukkit.util.BoundingBox;

/**
 * The world as the way-finding sees it ({@link Terrain}), for a body 0.6 wide and 1.8 tall: the game's own
 * walk-node rules for a mob, restated over the shapes the Paper API can read. Made fresh for each search,
 * since blocks change between searches.
 *
 * <p>Where a body stands, following {@code WalkNodeEvaluator} in the 26.1.2 source:
 * <ul>
 *   <li>On the top of what it would collide with in the block below ({@code getFloorLevel}: the block below's
 *       collision shape, its highest point). A fence, a wall or a closed fence gate is 1.5 tall, so the cell over
 *       one is 0.5 higher than a jump from the ground clears.</li>
 *   <li>On something low inside its own block, such as a carpet, a slab or a snow layer: the game finds these
 *       pathfindable ({@code BlockBehaviour.isPathfindable} for land is true for any shape that is not a full
 *       block, and {@code SlabBlock}, {@code StairBlock} and others say otherwise for themselves). Restated
 *       here as: anything in the cell whose top is lower than the cell's top is stood on. A stair is as tall as
 *       its block, so its cell is not stood in, and the cell above it is, as in the game.</li>
 *   <li>Only where the body's own space, from that floor up 1.8, is free of collision.</li>
 *   <li>Floating in water whose surface is in this cell, at half a block up ({@code getFloorLevel} for a mob that
 *       can float). Not under water.</li>
 *   <li>Not in or on anything harmful, by {@link StandingPlace}'s list.</li>
 *   <li>Fences and walls stop it by their shape, as {@code getPathTypeFromState} marks them {@code FENCE} and a
 *       walking mob does not jump them. An open fence gate has no shape and is passed. A door is thin, so its
 *       shape alone would let a body through a closed one: a closed door is a wall here, as the game marks
 *       {@code DOOR_WOOD_CLOSED} and {@code DOOR_IRON_CLOSED} unpassable for a mob that does not open doors.
 *       An open door is passed ({@code DOOR_OPEN}).</li>
 * </ul>
 *
 * <p>Left out of the game's rules: the extra cost of water and of cells beside fire or harm, rails, honey,
 * trapdoors and lily pads as their own kinds, and big mobs. A chunk that is not loaded is neither stood in nor
 * passed.
 *
 * @platform.paper way-terrain: Block#getCollisionShape with VoxelShape#overlaps for the body's room, Tag.DOORS with
 *     Openable for a closed door, World#isChunkLoaded before a block is read. The API has no pathfinding type
 *     for a block. Tested headless.
 * @platform.neoforge way-terrain: BlockState.getCollisionShape(level, pos), and the game's own
 *     WalkNodeEvaluator.getPathTypeStatic and BlockState.isPathfindable(PathComputationType.LAND), which would let
 *     it follow the game's rules more closely. Not built.
 */
final class BlockTerrain implements Terrain {
    private static final double HALF_WIDTH = 0.3;
    private static final double BODY_HEIGHT = 1.8;
    /** A floor this close under the body is under it, not in it. */
    private static final double TOUCHING = 1.0E-3;
    /**
     * Passing through a cell, the body rises over what is lower than this without a jump: the game's step height.
     * Hallonia's reading of "room to pass": below it is floor to step on, above it is in the way.
     */
    private static final double STEP_HEIGHT = 0.6;

    private final World world;

    BlockTerrain(World world) {
        this.world = world;
    }

    @Override
    public OptionalDouble standingHeight(int x, int y, int z) {
        if (!isLoaded(x, z)) {
            return OptionalDouble.empty();
        }
        Block here = world.getBlockAt(x, y, z);
        OptionalDouble floor = here.getType() == Material.WATER ? surfaceOf(here) : floorFor(here);
        if (floor.isEmpty() || !isFree(x, z, floor.getAsDouble() + TOUCHING, floor.getAsDouble() + BODY_HEIGHT)) {
            return OptionalDouble.empty();
        }
        return floor;
    }

    @Override
    public boolean hasRoom(int x, int y, int z) {
        return isLoaded(x, z) && isFree(x, z, y + STEP_HEIGHT, y + BODY_HEIGHT);
    }

    /** Swimming: the surface is in this cell when the block over it is not water too. */
    private static OptionalDouble surfaceOf(Block water) {
        Block above = water.getRelative(0, 1, 0);
        return above.getType() == Material.WATER ? OptionalDouble.empty() : OptionalDouble.of(water.getY() + 0.5);
    }

    /** The floor a body in this block stands on: something low in it, or the top of the block below it. */
    private static OptionalDouble floorFor(Block here) {
        if (StandingPlace.isHarmful(here) || isClosedDoor(here)) {
            return OptionalDouble.empty();
        }
        double inHere = topOf(here);
        if (inHere >= 1.0) {
            return OptionalDouble.empty();
        }
        if (inHere > 0.0) {
            return OptionalDouble.of(here.getY() + inHere);
        }
        Block below = here.getRelative(0, -1, 0);
        double belowTop = topOf(below);
        if (belowTop < 1.0 || StandingPlace.isHarmful(below)) {
            return OptionalDouble.empty();
        }
        return OptionalDouble.of(below.getY() + belowTop);
    }

    /** The highest point of what a body collides with in this block, from its bottom; 0 if nothing. */
    private static double topOf(Block block) {
        double top = 0.0;
        for (BoundingBox box : block.getCollisionShape().getBoundingBoxes()) {
            top = Math.max(top, box.getMaxY());
        }
        return top;
    }

    /** True if a body standing in this column has nothing it collides with, and nothing harmful, between the two heights. */
    private boolean isFree(int x, int z, double bottom, double top) {
        for (int y = (int) Math.floor(bottom); y < top; y++) {
            Block block = world.getBlockAt(x, y, z);
            if (StandingPlace.isHarmful(block) || isClosedDoor(block) || collides(block, bottom, top)) {
                return false;
            }
        }
        return true;
    }

    /** The body's box, as seen from inside this block, against the block's own collision shape. */
    private static boolean collides(Block block, double bottom, double top) {
        BoundingBox body = new BoundingBox(0.5 - HALF_WIDTH, bottom - block.getY(), 0.5 - HALF_WIDTH,
                0.5 + HALF_WIDTH, top - block.getY(), 0.5 + HALF_WIDTH);
        return block.getCollisionShape().overlaps(body);
    }

    private static boolean isClosedDoor(Block block) {
        BlockData data = block.getBlockData();
        return Tag.DOORS.isTagged(block.getType()) && data instanceof Openable door && !door.isOpen();
    }

    private boolean isLoaded(int x, int z) {
        return world.isChunkLoaded(x >> 4, z >> 4);
    }
}
