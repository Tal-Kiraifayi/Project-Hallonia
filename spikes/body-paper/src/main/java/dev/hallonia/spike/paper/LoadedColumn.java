package dev.hallonia.spike.paper;

import org.bukkit.block.Block;

/**
 * Whether a block's column lies in a chunk that is loaded, so that the block may be read. Reading a block in a chunk
 * that is not loaded loads that chunk on the server thread, and generates it if it was never made; asking this loads
 * nothing. The searches round a companion or its owner ask it before each block they read, and read a column that is not
 * loaded as nothing there: no crop, no log, no leaf, no workplace, no bed, no clear floor. A block found earlier and
 * looked at again on a later tick (by the walk to it, the breaking hand, the planting, the bed marked occupied) is gone
 * once its column is not loaded, by the path each already has for a block someone broke or changed. The way-finding asks
 * its own ({@link BlockTerrain}), by column numbers.
 *
 * @platform.paper way-terrain-chunk: World#isChunkLoaded(chunkX, chunkZ) on a block's column (LoadedColumn) before the
 *     searches round a companion read the block, and before a block found earlier is read again; asking loads nothing.
 *     Tested headless for the searches and for the breaking hand's re-read (the six rim checks, RimReadChecks); the other
 *     guarded re-reads (the walk, the planting, the clear floor, the bed marked occupied) are not staged.
 * @platform.neoforge way-terrain-chunk: LevelReader.hasChunk(chunkX, chunkZ) on a block's column before the same reads.
 *     Not built.
 */
final class LoadedColumn {
    private LoadedColumn() {
    }

    /** True if this block's chunk is loaded, so that reading the block loads nothing. */
    static boolean isLoaded(Block block) {
        return block.getWorld().isChunkLoaded(block.getX() >> 4, block.getZ() >> 4);
    }
}
