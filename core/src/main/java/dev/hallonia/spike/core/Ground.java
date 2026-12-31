package dev.hallonia.spike.core;

import java.util.Optional;
import java.util.Set;

/**
 * The ground of a place where no body stands yet: the worlds by name, and their chunks. Loading a chunk is an act of its
 * own here, never a side effect of asking: the terrain a world gives loads nothing ({@link Terrain}).
 */
public interface Ground {
    /** The terrain of the world with this name; empty if that world is not loaded. */
    Optional<Terrain> terrainOf(String world);

    /**
     * The terrain of that world as if every closed door and gate a hand may open stood open, for a search by a body
     * that opens them on its way ({@link DoorsOnTheWay}); those in {@code asTheyStand} are read as they stand. A step
     * across a corner is no step where one that is shut stands in either of its cells or at either corner. No block is
     * changed. Asked only for a body that opens doors, so by default, on a side where none does, it is the world as it
     * stands.
     */
    default Optional<Terrain> terrainAsIfOpened(String world, Set<Doors.Place> asTheyStand) {
        return terrainOf(world);
    }

    /** True if the chunk at this position is loaded; false in a world that is not loaded. Loads nothing. */
    boolean isChunkLoadedAt(Position at);

    /**
     * Loads the chunk at this position, as a player's arrival there would. Asked only of a world whose terrain
     * {@link #terrainOf} has just given: the world is tested first, then the chunk loaded. An adapter refuses a load in
     * a world that is not loaded with an {@link IllegalArgumentException}.
     */
    void loadChunkAt(Position at);
}
