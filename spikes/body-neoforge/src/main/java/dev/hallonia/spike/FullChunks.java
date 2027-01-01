package dev.hallonia.spike;

import net.minecraft.server.level.ServerLevel;

/**
 * Whether a chunk's blocks may be read without loading it or waiting for it: the one place the mod asks. The
 * way-finding's terrain asks it before it reads a block ({@link LevelTerrain}); the ground the third step of S0.4.1
 * adds will ask the same.
 */
final class FullChunks {
    private FullChunks() {
    }

    /**
     * True only if the full chunk at these chunk coordinates is there now: ServerChunkCache#getChunkNow, which looks in
     * the visible chunk map, never loads and never waits, and gives nothing off the server thread. A chunk that holds a
     * ticket for full load and is still loading is not full. NeoForge's getChunkNow also gives a chunk while the server
     * thread's own task is making it full (its currentlyLoading marker, set around the work after the load and the
     * chunk-load event), and that counts as there: a block read from it comes back at once, by the same shortcut in
     * getChunk, so nothing loads and nothing waits.
     */
    static boolean isFull(ServerLevel level, int chunkX, int chunkZ) {
        return level.getChunkSource().getChunkNow(chunkX, chunkZ) != null;
    }
}
