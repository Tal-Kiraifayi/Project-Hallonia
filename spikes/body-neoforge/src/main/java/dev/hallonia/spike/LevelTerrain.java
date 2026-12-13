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
 *   <li>Standing: room here, and a block with a collision shape under it, whose top is this cell's bottom.</li>
 *   <li>Across an edge: room in the cell crossed into, at the height crossed at. Nothing thinner than a block is
 *       looked for on the edge.</li>
 *   <li>A chunk that is not loaded is neither stood in nor passed, and asking never loads it: the ground of a
 *       chunk that is not there is not read as the bottom of the world.</li>
 * </ul>
 *
 * @platform.neoforge way-terrain-chunk: Level.isLoaded(pos) before a block is read, which loads nothing (and is
 *     false outside the build height); a cell in a chunk that is not loaded is neither stood in nor passed. Tested
 *     headless.
 */
final class LevelTerrain implements Terrain {
    private final ServerLevel level;

    LevelTerrain(ServerLevel level) {
        this.level = level;
    }

    @Override
    public OptionalDouble standingHeight(int x, int y, int z) {
        return hasRoom(x, y, z) && !isEmpty(x, y - 1, z) ? OptionalDouble.of(y) : OptionalDouble.empty();
    }

    @Override
    public boolean hasRoom(int x, int y, int z) {
        return isEmpty(x, y, z) && isEmpty(x, y + 1, z);
    }

    @Override
    public boolean hasRoomAcross(int x, int z, int dx, int dz, double feet) {
        return hasRoom(x + dx, (int) Math.floor(feet), z + dz);
    }

    /** True if the block has no collision shape. A block in a chunk that is not loaded is never empty. */
    private boolean isEmpty(int x, int y, int z) {
        BlockPos at = new BlockPos(x, y, z);
        if (!level.isLoaded(at)) {
            return false;
        }
        return level.getBlockState(at).getCollisionShape(level, at).isEmpty();
    }
}
