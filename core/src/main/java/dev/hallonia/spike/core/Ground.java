package dev.hallonia.spike.core;

import java.util.Optional;

/**
 * The ground of a place where no body stands yet: the worlds by name, and their chunks. Loading a chunk is an act of its
 * own here, never a side effect of asking: the terrain a world gives loads nothing ({@link Terrain}).
 */
public interface Ground {
    /** The terrain of the world with this name; empty if that world is not loaded. */
    Optional<Terrain> terrainOf(String world);

    /** True if the chunk at this position is loaded; false in a world that is not loaded. Loads nothing. */
    boolean isChunkLoadedAt(Position at);

    /** Loads the chunk at this position, as a player's arrival there would. */
    void loadChunkAt(Position at);
}
