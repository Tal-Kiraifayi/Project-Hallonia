package dev.hallonia.spike.paper;

import org.bukkit.block.Block;

/**
 * Whether a block's column lies in a chunk that is loaded, so that the block may be read. Reading a block in a chunk
 * that is not loaded loads that chunk on the server thread, and generates it if it was never made; asking this loads
 * nothing. The searches round a companion or its owner ask it before each block they read, and read a column that is not
 * loaded as nothing there: no crop, no log, no leaf, no workplace, no bed, no clear floor. A block found earlier and
 * looked at again on a later tick is taken, once its column is not loaded, as each class already takes a block someone
 * broke or changed: the walk to it and the breaking hand as gone, the planting as a spot it cannot grow on. The bed given
 * back on waking is written without asking, on purpose, and so loads its chunk if that was let go ({@link Sleep}). The
 * way-finding asks its own ({@link BlockTerrain}), by column numbers.
 *
 * @platform.paper way-terrain-chunk: World#isChunkLoaded(chunkX, chunkZ) on a block's column (LoadedColumn) before the
 *     searches round a companion read the block, and before the walk, the breaking hand and the planting read a block
 *     found earlier; asking loads nothing. Tested headless for the searches and for the breaking hand's re-read (the
 *     six rim checks, RimReadChecks); the walk, the planting and the clear floor are not staged. The bed given back on
 *     waking is written without asking (Sleep), on purpose; not staged.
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
