package dev.hallonia.spike.paper;

import org.bukkit.block.Block;

/**
 * Whether a block's column lies in a chunk that is loaded, so that the block may be read. Reading a block in a chunk
 * that is not loaded loads that chunk on the server thread, and generates it if it was never made; asking this loads
 * nothing. The searches round a companion or its owner ask it before each block they read, and read a column that is not
 * loaded as nothing there: no crop, no log, no leaf, no workplace, no bed, no clear floor. A block found earlier and
 * looked at again on a later tick is taken, once its column is not loaded, as each class already takes a block someone
 * broke or changed: the walk to it and the breaking hand as gone, the planting as a spot it cannot grow on. The bed given
 * back on waking is asked too ({@link Sleep}): a chunk let go keeps the mark, and it is given back once loaded. The
 * way-finding asks its own ({@link BlockTerrain}), by column numbers.
 *
 * @platform.paper way-terrain-chunk: World#isChunkLoaded(chunkX, chunkZ) on a block's column (LoadedColumn) before the
 *     searches round a companion read the block, and before the walk, the breaking hand and the planting read a block
 *     found earlier; asking loads nothing. Tested headless for the searches, the breaking hand, the planting after it
 *     and the walk to a crafting table (RimReadChecks); the clear floor is not staged. The bed given back on waking
 *     asks it too (Sleep); staged by sleep_gives_the_bed_back_when_its_area_unloads (Hypothesis: not run yet).
 * @platform.neoforge way-terrain-chunk: The mod's FullChunks.isFull (ServerChunkCache#getChunkNow) on a block's
 *     column before the same reads, true only once the full chunk is there (a chunk the server thread's own task is
 *     making full counts as there, on Paper too; FullChunks), as World#isChunkLoaded. Not built.
 */
final class LoadedColumn {
    private LoadedColumn() {
    }

    /** True if this block's chunk is loaded, so that reading the block loads nothing. */
    static boolean isLoaded(Block block) {
        return block.getWorld().isChunkLoaded(block.getX() >> 4, block.getZ() >> 4);
    }
}
