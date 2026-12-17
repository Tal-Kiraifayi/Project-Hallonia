package dev.hallonia.spike;

import java.util.Locale;
import net.minecraft.server.level.ServerLevel;

/**
 * The way-finding's port never reads, and never loads, a chunk that is not loaded ({@link LevelTerrain}): asked about
 * a cell far from every arena, in a chunk the check first finds not loaded, it refuses standing, room and room
 * across, and the chunk is still not loaded afterwards. The same id and the same cell on Paper.
 *
 * <p>Then the four questions of the look down a column for a standing place, asked of the same cell after those three,
 * as on Paper. It is not water, not harmful and in the way, and a body has no room at a height there; the chunk is
 * looked at after each, so a question that loads it is the one named.
 *
 * <p>Then a step across a corner where four chunks meet, the chunk of the step's start and of its end loaded by the
 * check itself ({@code Level#getChunk(x, z)}, which brings that chunk alone to full load), and the two chunks beside the
 * step found not loaded. The sweep across a corner covers a column of each of those two. Room across from a cell's
 * middle ({@link LevelTerrain#hasRoomAcross}) is refused, and neither side chunk is loaded afterwards. Paper's check
 * asks a second corner step, from where a body stands ({@code BlockTerrain#hasRoomFrom}); the mod's terrain has no such
 * question until steering moves into the core, so that step and its corner are not asked here.
 *
 * <p>If a chunk the check needs not loaded is loaded before it asks, or one it loads is not, nothing can be shown, and
 * the check fails as "cannot stage".
 */
final class UnloadedChunkCheck implements Check {
    /** Far from every arena and from where the world starts: x and z of the cell, in blocks. */
    static final int FAR = 100_000;
    private static final int FEET = Arena.FLOOR_Y + 1;
    /** The start of the step across a corner from a cell's middle: the last column of its chunk, both ways. */
    private static final int CORNER_ACROSS = FAR + 63;

    @Override
    public String id() {
        return "terrain_refuses_an_unloaded_chunk";
    }

    @Override
    public String claim() {
        return "Every question of the way-finding's terrain refuses a cell in a chunk that is not loaded (not stood in, no"
                + " room, no room across or at a height, not water, not harmful, in the way) and room across a corner beside"
                + " one, and none loads it";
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
            return Outcome.fail(fmt("cannot stage: the chunk of (%d, %d) is loaded before anything asked", FAR, FAR));
        }
        LevelTerrain terrain = new LevelTerrain(arena.level);
        boolean standing = terrain.standingHeight(FAR, FEET, FAR).isPresent();
        boolean room = terrain.hasRoom(FAR, FEET, FAR);
        boolean across = terrain.hasRoomAcross(FAR, FAR, 1, 0, FEET);
        boolean loadedAfter = isLoaded(arena);
        String detail = fmt("standing: %s, room: %s, room across: %s; the chunk loaded afterwards: %s",
                standing ? "given" : "refused", room ? "given" : "refused", across ? "given" : "refused",
                loadedAfter ? "yes" : "no");
        boolean water = terrain.isWater(FAR, FEET, FAR);
        boolean loadedAfterWater = isLoaded(arena);
        boolean harmful = terrain.isHarmful(FAR, FEET, FAR);
        boolean loadedAfterHarmful = isLoaded(arena);
        boolean inTheWay = terrain.isInTheWay(FAR, FEET, FAR);
        boolean loadedAfterInTheWay = isLoaded(arena);
        boolean roomAt = terrain.hasRoomAt(FAR, FAR, FEET);
        boolean loadedAfterRoomAt = isLoaded(arena);
        detail += fmt("; water: %s, loaded after: %s; harmful: %s, loaded after: %s; in the way: %s, loaded after: %s;"
                        + " room at a height: %s, loaded after: %s", yesNo(water), yesNo(loadedAfterWater), yesNo(harmful),
                yesNo(loadedAfterHarmful), yesNo(inTheWay), yesNo(loadedAfterInTheWay), roomAt ? "given" : "refused",
                yesNo(loadedAfterRoomAt));
        boolean columnAsExpected = !water && !harmful && inTheWay && !roomAt
                && !loadedAfterWater && !loadedAfterHarmful && !loadedAfterInTheWay && !loadedAfterRoomAt;
        if (sidesLoaded(arena.level, CORNER_ACROSS)) {
            return Outcome.fail(detail + "; cannot stage: a chunk beside a corner step is loaded before anything asked");
        }
        loadEnds(arena.level, CORNER_ACROSS);
        if (!endsLoaded(arena.level, CORNER_ACROSS) || sidesLoaded(arena.level, CORNER_ACROSS)) {
            return Outcome.fail(detail + "; cannot stage: loading the ends of a corner step did not leave its sides"
                    + " alone not loaded");
        }
        boolean cornerAcross = terrain.hasRoomAcross(CORNER_ACROSS, CORNER_ACROSS, 1, 1, FEET);
        boolean sidesAfterAcross = sidesLoaded(arena.level, CORNER_ACROSS);
        String corners = fmt("; across the corner from a cell's middle: %s, a chunk beside it loaded afterwards: %s",
                cornerAcross ? "given" : "refused", sidesAfterAcross ? "yes" : "no");
        boolean pass = !standing && !room && !across && !loadedAfter && columnAsExpected
                && !cornerAcross && !sidesAfterAcross;
        return pass ? Outcome.pass(detail + corners) : Outcome.fail(detail + corners);
    }

    private static String fmt(String pattern, Object... args) {
        return String.format(Locale.ROOT, pattern, args);
    }

    private static String yesNo(boolean answer) {
        return answer ? "yes" : "no";
    }

    private static boolean isLoaded(Arena arena) {
        return arena.level.hasChunk(FAR >> 4, FAR >> 4);
    }

    /** Loads the chunk of a corner step's start and of its end, one step across both ways, and no other. */
    private static void loadEnds(ServerLevel level, int start) {
        level.getChunk(start >> 4, start >> 4);
        level.getChunk((start + 1) >> 4, (start + 1) >> 4);
    }

    private static boolean endsLoaded(ServerLevel level, int start) {
        return level.hasChunk(start >> 4, start >> 4) && level.hasChunk((start + 1) >> 4, (start + 1) >> 4);
    }

    /** True if either chunk beside a corner step is loaded: the one along x from its start, or the one along z. */
    private static boolean sidesLoaded(ServerLevel level, int start) {
        return level.hasChunk((start + 1) >> 4, start >> 4) || level.hasChunk(start >> 4, (start + 1) >> 4);
    }
}
