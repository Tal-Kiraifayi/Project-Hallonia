package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.Cell;
import dev.hallonia.spike.paper.world.BlockTerrain;
import java.util.List;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.data.BlockData;

/**
 * A column of the swept footprint's hull that the sweep never enters, lies clear of by the margin and is in a chunk
 * that is not loaded, does not refuse room, and a column the sweep does enter, or passes within it, still does
 * ({@link BlockTerrain#hasRoomFrom}, issue #237). The same
 * id and the same cells on NeoForge.
 *
 * <p>Three chunks of a 2 by 2 block are loaded by the check itself ({@code World#getChunkAt}); the fourth is not. Its
 * only column of the 3 by 3 columns that a step from the middle of one cell to the middle of the one two over along
 * both axes covers is the corner column (2, 0), which the sweep does not enter. With the other eight columns clear,
 * the step is given room (it is refused today, for the chunk), and the fourth chunk is still not loaded afterwards.
 * Then a step from the middle of (1, 0) to the middle of (2, 1), whose sweep does enter (2, 0): refused, and the chunk
 * still not loaded afterwards. Then a step that skirts the corner by a hair: from 0.5 before the corner along x and
 * 0.248 past it along z, to the middle of the cell past it along both, where the body's box, 0.299 each side, enters
 * that column by 0.00035 of projected width and the sweep's own 0.001 allowance would let it pass: refused too, and
 * the chunk still not loaded afterwards.
 *
 * <p>If the chunk that must not be loaded is loaded before the check asks, or one that the check loads is not, nothing
 * can be shown and it fails as "cannot stage".
 */
final class RoomBesideUnloadedChunkCheck implements Check {
    /** A multiple of 16, far from every arena and from {@link UnloadedChunkCheck}'s cells. */
    private static final int BASE = UnloadedChunkCheck.FAR + 4096;
    /** The start cell: its x is two columns before a chunk's edge, its z one column before. */
    private static final int X0 = BASE + 14;
    private static final int Z0 = BASE + 15;
    /** Where four chunks meet, along both axes: the fourth chunk holds x from here on and z before it. */
    private static final int CORNER = BASE + 16;
    private static final int FEET = Arena.FLOOR_Y + 1;

    static List<Check> all() {
        return List.of(new RoomBesideUnloadedChunkCheck());
    }

    @Override
    public String id() {
        return "terrain_room_beside_an_unloaded_chunk";
    }

    @Override
    public String claim() {
        return "The way-finding's terrain gives room across a corner past a column in a chunk that is not loaded when"
                + " the sweep never enters that column, refuses it when the sweep does, and loads no chunk";
    }

    @Override
    public int timeoutTicks() {
        return 5;
    }

    @Override
    public void start(Arena arena) {
    }

    @Override
    public Outcome tick(Arena arena, int tick) {
        World world = arena.world;
        if (world.isChunkLoaded((X0 + 2) >> 4, Z0 >> 4) || world.isChunkLoaded(X0 >> 4, Z0 >> 4)
                || world.isChunkLoaded(X0 >> 4, (Z0 + 2) >> 4) || world.isChunkLoaded((X0 + 2) >> 4, (Z0 + 2) >> 4)) {
            return Outcome.fail("cannot stage: a chunk of the four is loaded before anything asked");
        }
        world.getChunkAt(X0 >> 4, Z0 >> 4);
        world.getChunkAt(X0 >> 4, (Z0 + 2) >> 4);
        world.getChunkAt((X0 + 2) >> 4, (Z0 + 2) >> 4);
        if (isTheFourthLoaded(world)) {
            return Outcome.fail("cannot stage: loading three chunks of the four loaded the fourth");
        }
        BlockData air = Material.AIR.createBlockData();
        for (int dx = 0; dx <= 2; dx++) {
            for (int dz = 0; dz <= 2; dz++) {
                if (dx == 2 && dz == 0) {
                    continue;
                }
                arena.blockWithoutUpdates(world.getBlockAt(X0 + dx, FEET, Z0 + dz), air);
                arena.blockWithoutUpdates(world.getBlockAt(X0 + dx, FEET + 1, Z0 + dz), air);
            }
        }
        BlockTerrain terrain = new BlockTerrain(world);
        boolean never = terrain.hasRoomFrom(X0 + 0.5, Z0 + 0.5, new Cell(X0 + 2, FEET, Z0 + 2), FEET);
        boolean loadedAfterNever = isTheFourthLoaded(world);
        boolean hair = terrain.hasRoomFrom(CORNER - 0.5, CORNER + 0.248, new Cell(CORNER, FEET, CORNER), FEET);
        boolean loadedAfterHair = isTheFourthLoaded(world);
        boolean enters = terrain.hasRoomFrom(X0 + 1.5, Z0 + 0.5, new Cell(X0 + 2, FEET, Z0 + 1), FEET);
        boolean loadedAfterEnters = isTheFourthLoaded(world);
        String detail = String.format("a column the sweep never enters in a chunk not loaded: %s, the chunk loaded"
                        + " afterwards: %s; a column the sweep enters in it: %s, the chunk loaded afterwards: %s;"
                        + " a column the footprint enters by a hair: %s, the chunk loaded afterwards: %s",
                never ? "room" : "refused", loadedAfterNever ? "yes" : "no", enters ? "room" : "refused",
                loadedAfterEnters ? "yes" : "no", hair ? "room" : "refused", loadedAfterHair ? "yes" : "no");
        boolean pass = never && !loadedAfterNever && !enters && !loadedAfterEnters
                && !hair && !loadedAfterHair;
        return pass ? Outcome.pass(detail) : Outcome.fail(detail);
    }

    /** The chunk of the corner column (2, 0), the one of the four that nothing loads. */
    private static boolean isTheFourthLoaded(World world) {
        return world.isChunkLoaded((X0 + 2) >> 4, Z0 >> 4);
    }
}
