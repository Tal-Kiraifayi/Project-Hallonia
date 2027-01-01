package dev.hallonia.spike;

import java.util.Locale;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;

/**
 * The way-finding's port refuses a cell in a chunk that holds a ticket for full load and is not yet full, and asking
 * does not wait for that load ({@link LevelTerrain}). A mod-only id: Paper's API has no way to hold a chunk in that
 * state from a check, so Paper has no twin.
 *
 * <p>Staged in one tick on the server thread. The chunk is first found with no visible holder ({@code hasChunk} false)
 * and not full ({@code getChunkNow} null). It is given a loading ticket of radius 0 that takes effect at once
 * ({@code ServerChunkCache#addTicketAndLoadWithRadius}); {@code hasChunk} then says yes and {@code getChunkNow} still
 * null. The state holds for the whole tick because the game makes a chunk full in a task on the server thread's own
 * queue (the full step of {@code ChunkStatusTasks}), and the check runs no task between the ticket and its asks. No
 * player is online in a checks run, so nothing else holds, loads or takes away a loading ticket there. If either value
 * is not as expected, the check fails as "cannot stage", both values in the line.
 *
 * <p>Then every question of the port for one cell of that chunk, as {@code terrain_refuses_an_unloaded_chunk} asks
 * them, and after each one {@code getChunkNow} again: a read that waited for the load would have left the chunk full.
 * It passes only if each answer is the refusal and the chunk is never full afterwards. The ticket is taken away again,
 * with the same type and radius, in a {@code finally}.
 */
final class StillLoadingChunkCheck implements Check {
    /**
     * The cell's x and z, in blocks: chunk (-6250, -6250), far from every arena ({@link Arena} places each at a
     * positive x, its index times its spacing) and from {@link UnloadedChunkCheck}'s chunks (at +100000). No arena and
     * no other check comes near it, so the test world holds it on disk only if an earlier run of this check left it
     * there; read back from disk, it is made full in the same server-thread task, so the state holds the same way.
     */
    private static final int CELL = -100_000;
    private static final int CHUNK = CELL >> 4;
    private static final int FEET = Arena.FLOOR_Y + 1;
    /** Loads to full, does not simulate, is not saved and does not expire. */
    private static final TicketType TICKET = TicketType.PLAYER_LOADING;

    @Override
    public String id() {
        return "terrain_refuses_a_chunk_still_loading";
    }

    @Override
    public String claim() {
        return "The way-finding's terrain refuses a cell in a chunk that holds a ticket for full load and is not yet"
                + " full, and asking does not wait for it";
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
        ServerChunkCache chunks = arena.level.getChunkSource();
        boolean heldBefore = chunks.hasChunk(CHUNK, CHUNK);
        boolean fullBefore = isFull(chunks);
        if (heldBefore || fullBefore) {
            return Outcome.fail(fmt("cannot stage: before the ticket hasChunk %s, getChunkNow %s", heldBefore,
                    fullBefore ? "a chunk" : "null"));
        }
        ChunkPos pos = new ChunkPos(CHUNK, CHUNK);
        try {
            chunks.addTicketAndLoadWithRadius(TICKET, pos, 0);
            boolean held = chunks.hasChunk(CHUNK, CHUNK);
            boolean full = isFull(chunks);
            if (!held || full) {
                return Outcome.fail(fmt("cannot stage: after the ticket hasChunk %s, getChunkNow %s; ticket removed",
                        held, full ? "a chunk" : "null"));
            }
            LevelTerrain terrain = new LevelTerrain(arena.level);
            StringBuilder detail = new StringBuilder(fmt("chunk (%d, %d) ticketed %s, hasChunk true, getChunkNow null",
                    CHUNK, CHUNK, TICKET));
            boolean pass = true;
            boolean standing = terrain.standingHeight(CELL, FEET, CELL).isPresent();
            pass &= ask(detail, "standing", standing ? "given" : "refused", !standing, chunks);
            boolean room = terrain.hasRoom(CELL, FEET, CELL);
            pass &= ask(detail, "room", room ? "given" : "refused", !room, chunks);
            boolean across = terrain.hasRoomAcross(CELL, CELL, 1, 0, FEET);
            pass &= ask(detail, "room across", across ? "given" : "refused", !across, chunks);
            boolean water = terrain.isWater(CELL, FEET, CELL);
            pass &= ask(detail, "water", yesNo(water), !water, chunks);
            boolean harmful = terrain.isHarmful(CELL, FEET, CELL);
            pass &= ask(detail, "harmful", yesNo(harmful), !harmful, chunks);
            boolean inTheWay = terrain.isInTheWay(CELL, FEET, CELL);
            pass &= ask(detail, "in the way", yesNo(inTheWay), inTheWay, chunks);
            boolean roomAt = terrain.hasRoomAt(CELL, CELL, FEET);
            pass &= ask(detail, "room at a height", roomAt ? "given" : "refused", !roomAt, chunks);
            detail.append("; ticket removed");
            return pass ? Outcome.pass(detail.toString()) : Outcome.fail(detail.toString());
        } finally {
            chunks.removeTicketWithRadius(TICKET, pos, 0);
        }
    }

    /** Adds one answer and whether the chunk is full after it; true if the answer is the refusal and it is not. */
    private static boolean ask(StringBuilder detail, String question, String answer, boolean refused,
                               ServerChunkCache chunks) {
        boolean fullAfter = isFull(chunks);
        detail.append(fmt("; %s: %s, full afterwards: %s", question, answer, yesNo(fullAfter)));
        return refused && !fullAfter;
    }

    private static boolean isFull(ServerChunkCache chunks) {
        return chunks.getChunkNow(CHUNK, CHUNK) != null;
    }

    private static String fmt(String pattern, Object... args) {
        return String.format(Locale.ROOT, pattern, args);
    }

    private static String yesNo(boolean answer) {
        return answer ? "yes" : "no";
    }
}
