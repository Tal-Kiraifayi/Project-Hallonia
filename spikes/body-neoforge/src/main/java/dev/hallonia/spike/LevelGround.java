package dev.hallonia.spike;

import dev.hallonia.spike.core.Cell;
import dev.hallonia.spike.core.Doors;
import dev.hallonia.spike.core.Ground;
import dev.hallonia.spike.core.Position;
import dev.hallonia.spike.core.Terrain;
import java.util.Optional;
import java.util.Set;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;

/**
 * The core's {@link Ground} over the server's loaded levels: each found by its dimension id ({@link Levels}), its
 * terrain a {@link LevelTerrain} made fresh at each ask, as the blocks change between asks.
 *
 * @param server the server whose levels these are
 * @platform.neoforge ground-chunk-loaded: The mod's FullChunks.isFull (ServerChunkCache#getChunkNow) for the chunk at a
 *     position's cell, on the level of that dimension: true only once the full chunk is there (a chunk the server
 *     thread's own task is making full counts as there, on Paper too; FullChunks), as World#isChunkLoaded; it loads
 *     nothing and waits for nothing, and a chunk ticketed for full load and still loading is not loaded here.
 *     False in a level that is not loaded. Tested headless (ground_chunk_loaded_only_when_full).
 */
record LevelGround(MinecraftServer server) implements Ground {
    @Override
    public Optional<Terrain> terrainOf(String world) {
        return Levels.named(server, world).map(LevelTerrain::new);
    }

    @Override
    public Optional<Terrain> terrainAsIfOpened(String world, Set<Doors.Place> asTheyStand) {
        return Levels.named(server, world).map(level -> LevelTerrain.asIfOpened(level, asTheyStand));
    }

    @Override
    public boolean isChunkLoadedAt(Position at) {
        Cell cell = at.cell();
        return Levels.named(server, at.world())
                .map(level -> FullChunks.isFull(level, cell.x() >> 4, cell.z() >> 4))
                .orElse(false);
    }

    /**
     * Loads the chunk at a position in a loaded level, to full. It waits on the server thread until the chunk is full,
     * as the port's contract allows: the core asks it for one chunk, of a kept place, where its owner's companion
     * stood, or of the home a dead companion comes back at, once in each try of its return. The game holds the chunk
     * so loaded for about one tick (a ticket that ends after one tick); after that, in play, what holds it is the
     * owner's own tickets: a kept place is within 16 blocks of the owner, a home within 128 of them, or any distance
     * while they are dead (beyond the view distance the body goes with its chunk again, as on Paper). A level that is
     * not loaded is refused, never loaded.
     *
     * @platform.neoforge standing-near: ServerLevel#getChunk(chunkX, chunkZ), which loads the chunk to full with the
     *     game's UNKNOWN ticket, which ends after one tick (TicketType, 26.3 source). A level that is not loaded throws
     *     IllegalArgumentException, as Paper's does. Tested headless (ground_loads_a_chunk_when_asked).
     */
    @Override
    public void loadChunkAt(Position at) {
        ServerLevel level = Levels.named(server, at.world()).orElseThrow(() ->
                new IllegalArgumentException("No level named " + at.world() + " is loaded to load a chunk in"));
        Cell cell = at.cell();
        level.getChunk(cell.x() >> 4, cell.z() >> 4);
    }
}
