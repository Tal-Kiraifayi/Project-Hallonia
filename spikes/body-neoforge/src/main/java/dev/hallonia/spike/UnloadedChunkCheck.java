package dev.hallonia.spike;

import java.util.Locale;
import net.minecraft.core.BlockPos;

/**
 * The way-finding's port never reads, and never loads, a chunk that is not loaded ({@link LevelTerrain}): asked about
 * a cell far from every arena, in a chunk the check first finds not loaded, it refuses standing, room and room
 * across, and the chunk is still not loaded afterwards. The same id and the same cell on Paper.
 *
 * <p>If the chunk is loaded before the check asks, nothing can be shown, and the check fails as "cannot stage".
 */
final class UnloadedChunkCheck implements Check {
    /** Far from every arena and from where the world starts: x and z of the cell, in blocks. */
    static final int FAR = 100_000;
    private static final int FEET = Arena.FLOOR_Y + 1;

    @Override
    public String id() {
        return "terrain_refuses_an_unloaded_chunk";
    }

    @Override
    public String claim() {
        return "The way-finding's terrain refuses standing, room and room across in a chunk that is not loaded, and"
                + " asking does not load it";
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
        if (isLoaded(arena)) {
            return Outcome.fail(String.format(Locale.ROOT,
                    "cannot stage: the chunk of (%d, %d) is loaded before anything asked", FAR, FAR));
        }
        LevelTerrain terrain = new LevelTerrain(arena.level);
        boolean standing = terrain.standingHeight(FAR, FEET, FAR).isPresent();
        boolean room = terrain.hasRoom(FAR, FEET, FAR);
        boolean across = terrain.hasRoomAcross(FAR, FAR, 1, 0, FEET);
        boolean loadedAfter = isLoaded(arena);
        String detail = String.format(Locale.ROOT,
                "standing: %s, room: %s, room across: %s; the chunk loaded afterwards: %s",
                standing ? "given" : "refused", room ? "given" : "refused", across ? "given" : "refused",
                loadedAfter ? "yes" : "no");
        return !standing && !room && !across && !loadedAfter ? Outcome.pass(detail) : Outcome.fail(detail);
    }

    private static boolean isLoaded(Arena arena) {
        return arena.level.isLoaded(new BlockPos(FAR, FEET, FAR));
    }
}
