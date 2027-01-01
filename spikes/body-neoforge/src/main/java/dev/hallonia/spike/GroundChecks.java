package dev.hallonia.spike;

import static dev.hallonia.spike.CheckAnswers.fmt;

import dev.hallonia.spike.core.Position;
import dev.hallonia.spike.core.Terrain;
import java.util.List;
import java.util.Optional;
import java.util.OptionalDouble;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;

/**
 * The mod's {@link LevelGround} asked directly: its loaded test, its load and its terrain by a level's name. Mod ids:
 * Paper's ground is asked through its demo's checks, never on its own.
 */
final class GroundChecks {
    /** The overworld's name for the core, written here, never read from the mod's code. */
    private static final String OVERWORLD = "minecraft:overworld";
    /**
     * Cells in chunks far from every arena (all at positive x near z 0) and from the other checks' far chunks (at
     * +100000, and -100000 on both axes), at the arenas' standing height. Each chunk is asked by this check only.
     */
    private static final int FAR_X = -200_000;
    private static final int NOT_LOADED_Z = 0;
    private static final int STILL_LOADING_Z = 1_600;
    private static final int LOADED_ON_ASKING_Z = 3_200;
    private static final double FEET = Arena.FLOOR_Y + 1;

    private GroundChecks() {
    }

    static List<Check> all() {
        return List.of(new LoadedOnlyWhenFull(), new LoadsAChunkWhenAsked(), new TerrainByName());
    }

    /** Whether the full chunk of this cell is there now, read as the game's own test, beside the ground's answer. */
    private static boolean isFull(ServerChunkCache chunks, int x, int z) {
        return chunks.getChunkNow(x >> 4, z >> 4) != null;
    }

    private static Position at(String world, double x, double z) {
        return new Position(world, x + 0.5, FEET, z + 0.5);
    }

    /**
     * False for a chunk not loaded and for one that holds a ticket for full load and is not full yet, and asking loads
     * neither and waits for neither; true for the arena's own chunk, held full; false in a level not loaded. The chunk
     * still loading is staged as {@code terrain_refuses_a_chunk_still_loading} stages it, in one tick: a loading ticket
     * of radius 0 that takes effect at once, with no task run between it and the asks; no player is online in a checks
     * run.
     */
    private static final class LoadedOnlyWhenFull implements Check {
        /** Loads to full, does not simulate, is not saved and does not expire. */
        private static final TicketType TICKET = TicketType.PLAYER_LOADING;

        @Override
        public String id() {
            return "ground_chunk_loaded_only_when_full";
        }

        @Override
        public String claim() {
            return "The mod's ground calls a chunk loaded only once it is full: not a chunk not loaded, not one still"
                    + " loading, and asking loads and waits for neither";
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
            LevelGround ground = new LevelGround(arena.level.getServer());
            CheckAnswers answers = new CheckAnswers();
            if (isFull(chunks, FAR_X, NOT_LOADED_Z) || isFull(chunks, FAR_X, STILL_LOADING_Z)
                    || chunks.hasChunk(FAR_X >> 4, STILL_LOADING_Z >> 4)) {
                answers.cannotStage("a far chunk is already held before the check");
                return answers.outcome();
            }
            boolean notLoaded = ground.isChunkLoadedAt(at(OVERWORLD, FAR_X, NOT_LOADED_Z));
            boolean fullAfter = isFull(chunks, FAR_X, NOT_LOADED_Z);
            answers.record(fmt("a chunk not loaded: loaded %s, full afterwards %s", notLoaded, fullAfter),
                    !notLoaded && !fullAfter);
            ChunkPos stillLoading = new ChunkPos(FAR_X >> 4, STILL_LOADING_Z >> 4);
            try {
                chunks.addTicketAndLoadWithRadius(TICKET, stillLoading, 0);
                boolean held = chunks.hasChunk(stillLoading.x(), stillLoading.z());
                if (!held || isFull(chunks, FAR_X, STILL_LOADING_Z)) {
                    answers.cannotStage(fmt("after the ticket hasChunk %s, full %s", held,
                            isFull(chunks, FAR_X, STILL_LOADING_Z)));
                }
                boolean loading = ground.isChunkLoadedAt(at(OVERWORLD, FAR_X, STILL_LOADING_Z));
                boolean loadingFullAfter = isFull(chunks, FAR_X, STILL_LOADING_Z);
                answers.record(fmt("a chunk ticketed and still loading: loaded %s, full afterwards %s", loading,
                        loadingFullAfter), !loading && !loadingFullAfter);
            } finally {
                chunks.removeTicketWithRadius(TICKET, stillLoading, 0);
            }
            double arenaX = arena.x(0);
            double arenaZ = arena.z(0);
            boolean arenaFull = isFull(chunks, (int) Math.floor(arenaX), (int) Math.floor(arenaZ));
            if (!arenaFull) {
                answers.cannotStage("the arena's own chunk is not full");
            }
            boolean arenaLoaded = ground.isChunkLoadedAt(new Position(OVERWORLD, arenaX, FEET, arenaZ));
            answers.record(fmt("the arena's chunk, held full: loaded %s", arenaLoaded), arenaLoaded);
            boolean nowhere = ground.isChunkLoadedAt(new Position("minecraft:nowhere", arenaX, FEET, arenaZ));
            answers.record(fmt("the same place in a level not loaded: loaded %s", nowhere), !nowhere);
            answers.note("tickets removed");
            return answers.outcome();
        }
    }

    /**
     * A chunk not full before is full once the ground is asked to load it, and then counts as loaded; a load in a level
     * not loaded is refused with an IllegalArgumentException. The game holds a chunk so loaded for about a tick.
     */
    private static final class LoadsAChunkWhenAsked implements Check {
        @Override
        public String id() {
            return "ground_loads_a_chunk_when_asked";
        }

        @Override
        public String claim() {
            return "The mod's ground loads a chunk to full when asked, and refuses a load in a level not loaded";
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
            LevelGround ground = new LevelGround(arena.level.getServer());
            CheckAnswers answers = new CheckAnswers();
            if (isFull(chunks, FAR_X, LOADED_ON_ASKING_Z)) {
                answers.cannotStage("the far chunk is already full before the check");
                return answers.outcome();
            }
            Position far = at(OVERWORLD, FAR_X, LOADED_ON_ASKING_Z);
            ground.loadChunkAt(far);
            boolean full = isFull(chunks, FAR_X, LOADED_ON_ASKING_Z);
            boolean loaded = ground.isChunkLoadedAt(far);
            answers.record(fmt("a chunk not full, asked to load: full afterwards %s, loaded %s", full, loaded),
                    full && loaded);
            String refusal;
            try {
                ground.loadChunkAt(at("minecraft:nowhere", FAR_X, LOADED_ON_ASKING_Z));
                refusal = "nothing thrown";
            } catch (IllegalArgumentException refused) {
                refusal = "IllegalArgumentException";
            }
            answers.record(fmt("a load in a level not loaded: %s", refusal),
                    refusal.equals("IllegalArgumentException"));
            return answers.outcome();
        }
    }

    /**
     * The overworld by its dimension id gives a terrain of that level: it stands a body on the arena's floor, at the
     * floor's top. An id no level has, and a name that is not an id at all, give none, and nothing is thrown.
     */
    private static final class TerrainByName implements Check {
        @Override
        public String id() {
            return "ground_terrain_by_dimension_name";
        }

        @Override
        public String claim() {
            return "The mod's ground gives a level's terrain by its dimension id, and none for a name no level has";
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
            if (tick < 2) {
                return null;
            }
            LevelGround ground = new LevelGround(arena.level.getServer());
            CheckAnswers answers = new CheckAnswers();
            int x = (int) Math.floor(arena.x(0));
            int z = (int) Math.floor(arena.z(0));
            Optional<Terrain> overworld = ground.terrainOf(OVERWORLD);
            OptionalDouble standing = overworld.map(terrain -> terrain.standingHeight(x, Arena.FLOOR_Y + 1, z))
                    .orElse(OptionalDouble.empty());
            answers.record(fmt("%s: a terrain %s, the arena's floor stood on at %s (101.0 expected)", OVERWORLD,
                    overworld.isPresent(), standing.isPresent() ? fmt("%.4f", standing.getAsDouble()) : "none"),
                    overworld.isPresent() && standing.isPresent() && standing.getAsDouble() == 101.0);
            answer(answers, ground, "minecraft:nowhere");
            answer(answers, ground, "Not A Name!");
            return answers.outcome();
        }

        private static void answer(CheckAnswers answers, LevelGround ground, String name) {
            String answer;
            try {
                answer = ground.terrainOf(name).isPresent() ? "a terrain" : "none";
            } catch (RuntimeException e) {
                answer = "threw " + e.getClass().getSimpleName();
            }
            answers.record(fmt("\"%s\": %s", name, answer), answer.equals("none"));
        }
    }
}
