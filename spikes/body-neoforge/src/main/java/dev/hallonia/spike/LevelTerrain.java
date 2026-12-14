package dev.hallonia.spike;

import dev.hallonia.spike.core.Terrain;
import java.util.OptionalDouble;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

/**
 * The shared core's {@link Terrain}, answered from a server level's own blocks: the mod's adapter for the core's
 * way-finding. Full blocks and empty ones only, which is enough for a stone floor and a stone wall; the Paper side's
 * {@code BlockTerrain} reads every shape, and this one grows to it when steering moves into the core.
 *
 * <ul>
 *   <li>Room: the cell and the one over it have no collision shape (a body 1.8 tall takes up two cells).</li>
 *   <li>Standing: room here, and a block with a collision shape under it, whose top is taken as this cell's
 *       bottom.</li>
 *   <li>Across an edge: room in the cell crossed into, at the height crossed at.</li>
 *   <li>A chunk that is not loaded is neither stood in nor passed, and asking never loads it: the ground of a
 *       chunk that is not there is not read as the bottom of the world.</li>
 * </ul>
 *
 * <p>What it does not do, where the Paper side's terrain does: a slab or a carpet under a cell is read as a full
 * floor, not at its own height; a carpet or a snow layer in the cell is read as no room, not as a floor there; no
 * body floats at a water surface; room across an edge is asked at the far cell only, with no sweep of the body's box
 * along the step, so a board on the edge, a pane or a closed door is not seen; and a cell over the world's bottom
 * is read as standing on a floor, since a block under the bottom is not free (Paper reads nothing there, so no
 * floor).
 *
 * @platform.neoforge way-terrain: BlockState.getCollisionShape(level, pos), for full and empty blocks only, as the
 *     list above says; Shapes.joinIsNotEmpty for the sweep and the game's own
 *     WalkNodeEvaluator.getPathTypeStatic, which would follow the game's rules more closely, not built. Tested
 *     headless for a stone floor and a stone wall (core_way_finder_finds_a_route).
 * @platform.neoforge way-terrain-chunk: Level.isLoaded(pos) before a block is read, which loads nothing (and is
 *     false outside the build height); a cell in a chunk that is not loaded is neither stood in nor passed. Tested
 *     headless (terrain_refuses_an_unloaded_chunk).
 */
final class LevelTerrain implements Terrain {
    private final ServerLevel level;

    LevelTerrain(ServerLevel level) {
        this.level = level;
    }

    @Override
    public OptionalDouble standingHeight(int x, int y, int z) {
        return hasRoom(x, y, z) && !isFree(x, y - 1, z) ? OptionalDouble.of(y) : OptionalDouble.empty();
    }

    @Override
    public boolean hasRoom(int x, int y, int z) {
        return isLoaded(x, y, z) && isFree(x, y, z) && isFree(x, y + 1, z);
    }

    @Override
    public boolean hasRoomAcross(int x, int z, int dx, int dz, double feet) {
        return isLoaded(x, (int) Math.floor(feet), z) && hasRoom(x + dx, (int) Math.floor(feet), z + dz);
    }

    /** The bottom of the level: Level.getMinY. */
    @Override
    public int lowestHeight() {
        return level.getMinY();
    }

    /**
     * Not answered yet: nothing on the mod asks it before its terrain reads what Paper's does.
     *
     * @platform.neoforge water-cell: Not built. FluidState of the block, after Level.isLoaded.
     */
    @Override
    public boolean isWater(int x, int y, int z) {
        throw new UnsupportedOperationException("LevelTerrain does not answer isWater yet");
    }

    /**
     * Not answered yet: nothing on the mod asks it before its terrain reads what Paper's does.
     *
     * @platform.neoforge harmful-blocks: Not built. The same list as Paper's, by the blocks' registry names.
     */
    @Override
    public boolean isHarmful(int x, int y, int z) {
        throw new UnsupportedOperationException("LevelTerrain does not answer isHarmful yet");
    }

    /**
     * Not answered yet: nothing on the mod asks it before its terrain reads what Paper's does.
     *
     * @platform.neoforge way-terrain: Not built for isInTheWay: BlockState.getCollisionShape(level, pos) against the
     *     body's box in the cell.
     */
    @Override
    public boolean isInTheWay(int x, int y, int z) {
        throw new UnsupportedOperationException("LevelTerrain does not answer isInTheWay yet");
    }

    /**
     * Not answered yet: nothing on the mod asks it before its terrain reads what Paper's does.
     *
     * @platform.neoforge way-terrain: Not built for hasRoomAt: the body's box from its feet up 1.8 against the collision
     *     shapes and the harmful blocks of the column.
     */
    @Override
    public boolean hasRoomAt(int x, int z, double feet) {
        throw new UnsupportedOperationException("LevelTerrain does not answer hasRoomAt yet");
    }

    /**
     * True if a body may be in this block: it is in a loaded chunk and has no collision shape. A block in a chunk that
     * is not loaded is never free, and is never read.
     */
    private boolean isFree(int x, int y, int z) {
        BlockPos at = new BlockPos(x, y, z);
        return level.isLoaded(at) && level.getBlockState(at).getCollisionShape(level, at).isEmpty();
    }

    private boolean isLoaded(int x, int y, int z) {
        return level.isLoaded(new BlockPos(x, y, z));
    }
}
