package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.Cell;
import dev.hallonia.spike.core.Ground;
import dev.hallonia.spike.core.Position;
import dev.hallonia.spike.core.Terrain;
import java.util.Optional;
import org.bukkit.Bukkit;
import org.bukkit.World;

/**
 * The core's {@link Ground}, over the server's loaded worlds: each world found by its name, its terrain a
 * {@link BlockTerrain} made fresh at each ask, as the blocks change between asks.
 *
 * @platform.paper home-world-loaded: Bukkit#getWorld(String) is null for a name with no loaded world, so such a world
 *     gives no terrain and no loaded chunk; nothing is loaded to look. The home try after a death (HomeArrival) still
 *     tests Location#isWorldLoaded first. A kept place and where a body stood reach terrainOf or isChunkLoadedAt with
 *     a world that is not loaded and get the empty answer: no place, and the body waits, nothing thrown and nothing
 *     loaded. Not staged on a server; the core's unit tests hold the rules that ask it:
 *     StandingPlaceTest.aSpotInAWorldNotLoadedHasNoNearestAndLoadsNothing,
 *     ArrivalTest.whereItStoodInAWorldNotLoadedWaits and
 *     BodyPresenceTest.aBodyGoneWithItsChunkInAWorldNotLoadedWaitsAndTellsNothing.
 * @platform.paper ground-chunk-loaded: World#isChunkLoaded for the chunk at a position, which loads nothing; false in
 *     a world that is not loaded. Asked while a body gone with its chunk waits where it stood. Tested headless
 *     (demo_unloaded_body_comes_back_where_it_stood).
 * @platform.neoforge ground-chunk-loaded: The mod's FullChunks.isFull (ServerChunkCache#getChunkNow) on the level of
 *     that dimension, true only once the full chunk is there, as World#isChunkLoaded; the mod's terrain already asks
 *     it (way-terrain-chunk). Not built.
 */
final class WorldGround implements Ground {
    @Override
    public Optional<Terrain> terrainOf(String world) {
        return Optional.ofNullable(Bukkit.getWorld(world)).map(BlockTerrain::new);
    }

    @Override
    public boolean isChunkLoadedAt(Position at) {
        World world = Bukkit.getWorld(at.world());
        Cell cell = at.cell();
        return world != null && world.isChunkLoaded(cell.x() >> 4, cell.z() >> 4);
    }

    /**
     * Loads the chunk at a position in a loaded world. The core asks for a world's terrain first, so a world that is not
     * loaded is never asked to load a chunk; asked anyway, it is refused, never loaded.
     *
     * @platform.paper standing-near: World#getChunkAt loads the chunk before BlockTerrain reads it. Tested headless.
     *     The refusal in a world that is not loaded is not reached on a server: the core asks for a world's terrain
     *     first. The core's unit test StandingPlaceTest.aSpotInAWorldNotLoadedHasNoNearestAndLoadsNothing holds that
     *     order.
     * @platform.neoforge standing-near: ServerLevel.getChunk(x, z) loads it. Not built.
     */
    @Override
    public void loadChunkAt(Position at) {
        World world = Bukkit.getWorld(at.world());
        if (world == null) {
            throw new IllegalArgumentException("No world named " + at.world() + " is loaded to load a chunk in");
        }
        Cell cell = at.cell();
        world.getChunkAt(cell.x() >> 4, cell.z() >> 4);
    }
}
