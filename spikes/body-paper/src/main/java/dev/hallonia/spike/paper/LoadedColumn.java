package dev.hallonia.spike.paper;

import org.bukkit.block.Block;

/**
 * Whether a block's column lies in a chunk that is loaded, so that the block may be read. Reading a block in a chunk
 * that is not loaded loads that chunk on the server thread, and generates it if it was never made; asking this loads
 * nothing. The searches round a companion or its owner ask it before each block they read ({@link Crops},
 * {@link PlayerFixtures}, {@link Tree}, {@link Workplaces}, {@link Sleep}), and read a column that is not loaded as
 * nothing there: no crop, no log, no leaf, no workplace, no bed. The way-finding asks its own ({@link BlockTerrain}).
 *
 * @platform.paper way-terrain-chunk: World#isChunkLoaded(chunkX, chunkZ) on a block's column (LoadedColumn) before the
 *     searches round a companion read the block; asking loads nothing. Tested headless
 *     (harvest_crop_search_reads_no_unloaded_chunk_and_loads_none and the four rim checks beside it).
 * @platform.neoforge way-terrain-chunk: Level.isLoaded(pos), as LevelTerrain asks it, before the same searches read a
 *     block. Not built.
 */
final class LoadedColumn {
    private LoadedColumn() {
    }

    /** True if this block's chunk is loaded, so that reading the block loads nothing. */
    static boolean isLoaded(Block block) {
        return block.getWorld().isChunkLoaded(block.getX() >> 4, block.getZ() >> 4);
    }
}
