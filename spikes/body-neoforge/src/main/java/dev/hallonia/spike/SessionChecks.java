package dev.hallonia.spike;

import static dev.hallonia.spike.CheckAnswers.fmt;

import com.mojang.authlib.GameProfile;
import dev.hallonia.spike.core.BodyLife;
import dev.hallonia.spike.core.BodyPose;
import dev.hallonia.spike.core.CompanionSession;
import dev.hallonia.spike.core.CompanionSettings;
import dev.hallonia.spike.core.Facing;
import dev.hallonia.spike.core.Gait;
import dev.hallonia.spike.core.Ground;
import dev.hallonia.spike.core.HeldBodies;
import dev.hallonia.spike.core.KnownError;
import dev.hallonia.spike.core.Pose;
import dev.hallonia.spike.core.Position;
import dev.hallonia.spike.core.SessionCompanion;
import dev.hallonia.spike.core.Standing;
import dev.hallonia.spike.core.SteeredBody;
import dev.hallonia.spike.core.Terrain;
import io.netty.channel.embedded.EmbeddedChannel;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.players.PlayerList;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * The join and the leave on the mod: each check makes its own session and drives it with check-only owners
 * ({@link SessionCheck}). An owner on the arena's floor faces +X, so the place beside them, the core's place in front
 * of them, is 2 blocks along +X; there is no other ground beside them nearer than their own block.
 */
final class SessionChecks {
    private static final BlockState AIR = Blocks.AIR.defaultBlockState();
    private static final BlockState STONE = Blocks.STONE.defaultBlockState();
    private static final BlockState MAGMA = Blocks.MAGMA_BLOCK.defaultBlockState();
    private static final String WAIT_LOGGED = SessionCheck.LINE
            + "waiting: no ground beside their owner or within 16 blocks of them";
    private static final String WAIT_TOLD = "Ranger is waiting: there is no ground under you they can stand on.";
    private static final String UNKNOWN_ERROR = "HALLONIA|error|unknown|joining|";
    private static final String JOIN_THREW = SessionCheck.LINE + "joining threw; the companion is taken out: ";
    private static final String TICK_THREW = SessionCheck.LINE
            + "its tick threw; the other companions carry on, and this is not logged again while it lasts: ";
    private static final String TELL_THREW = SessionCheck.LINE + "telling their owner threw: ";
    private static final String IN_TROUBLE = "Ranger has run into a problem and may not respond.";
    private static final String COULD_NOT_JOIN = "Ranger could not join you because of a problem on the server."
            + " Leave and join again to try once more.";
    private static final String TAKE_OUT_THREW = SessionCheck.LINE
            + "taking the body out threw; it is kept and taken out again: ";

    private SessionChecks() {
    }

    static List<Check> all(HeldBodies held) {
        return List.of(new FirstJoin(held), new SearchLoadsNoChunk(held), new NoGround(held), new HurtBodyRejoin(held),
                new Leave(held), new Sneaks(held), new SecondJoin(held), new ThrowingOnJoin(held),
                new ThrowingOnTick(held), new TroubleTakingOut(held), new Stopping(held),
                new CompanionIdIsNotAPlayers(held), new IronKitCheck(held));
    }

    private static long count(List<String> lines, String start) {
        return lines.stream().filter(line -> line.startsWith(start)).count();
    }

    /**
     * A first join on the arena, which offers a harmful place and a place with no floor within 16 blocks: 2 blocks
     * behind the owner the floor is a magma block, and 2 blocks in front of them, the place beside them, there is no
     * floor and nothing under it for 5 blocks. One body is made, within 16 blocks of the owner and at neither place, its
     * name plate "Ranger" and shown; the lines read, in order: the joining line, "body spawned", the welcome.
     */
    static final class FirstJoin extends SessionCheck {
        FirstJoin(HeldBodies held) {
            super(held);
        }

        @Override
        public String id() {
            return "session_first_join_one_body_within_16_blocks_not_harmful_not_unstandable";
        }

        @Override
        public String claim() {
            return "A first join makes one body, named Ranger, within 16 blocks of the owner and not at a harmful place"
                    + " or one with no floor, and tells the welcome after the body spawns";
        }

        @Override
        public int timeoutTicks() {
            return 5;
        }

        @Override
        public void start(Arena arena) {
            for (int dy = -5; dy <= 0; dy++) {
                arena.block(2, dy, 0, AIR);
            }
            arena.block(-2, 0, 0, MAGMA);
        }

        @Override
        Outcome step(Arena arena, int tick) {
            CompanionSession<ModOwner, SessionCompanion<MannequinBody>> session = session(arena.level.getServer());
            UUID id = idOf("first join");
            BlockPos noFloor = arena.pos(2, 1, 0);
            answers.note(fmt("the place with no floor is the cell %d %d %d", noFloor.getX(), noFloor.getY(),
                    noFloor.getZ()));
            session.joined(id, ownerAt(arena, 0, 0));
            answers.record(fmt("bodies made by the join: %d (1)", made.size()), made.size() == 1);
            MannequinBody body = bodyOf(session, id).orElse(null);
            if (body == null) {
                answers.record("the companion's body: none (one)", false);
                return finish(arena.level);
            }
            double across = Math.hypot(body.mannequin().getX() - arena.x(0), body.mannequin().getZ() - arena.z(0));
            answers.record(fmt("across from the owner: %.2f blocks (at most 16)", across), across <= 16.0);
            boolean harmful = isAt(body, arena.x(-2), FEET, arena.z(0));
            answers.record(fmt("at the harmful place: %s (no)", yesNo(harmful)), !harmful);
            boolean floorless = isAt(body, arena.x(2), FEET, arena.z(0));
            answers.record(fmt("at the place with no floor: %s (no)", yesNo(floorless)), !floorless);
            String plate = body.mannequin().getCustomName() == null ? "none"
                    : body.mannequin().getCustomName().getString();
            boolean shown = body.mannequin().isCustomNameVisible();
            answers.record(fmt("name plate: \"%s\", shown %s (\"Ranger\", yes)", plate, yesNo(shown)),
                    plate.equals("Ranger") && shown);
            List<String> expected = List.of(JOINING, SPAWNED, WELCOME);
            answers.record(fmt("lines: %s (%s)", lines, expected), lines.equals(expected));
            session.stopping();
            return finish(arena.level);
        }
    }

    /**
     * A join whose search finds no place waits. Its search for a place within 16 blocks asks the ground for no load
     * during the join, and no chunk of the nine round the owner is full after the join, in the same tick. An owner joins in the first
     * block of a far chunk that is not loaded, so there is no ground beside them and the search looks round them. The
     * session's ground is the mod's own, each call passed through, with the loads asked of it counted ({@link
     * LoadCountingGround}). Of the nine chunks round and including theirs, those within 16 blocks are reached (six with
     * the owner in the first block of their chunk). None of the nine is full before the join; the one to their west is
     * given a loading ticket that takes effect at once and is not yet full, as {@code
     * terrain_refuses_a_chunk_still_loading} stages it. Judged: the join's lines, the no-ground check's for its join
     * (the joining line, the waiting line logged and told, then the welcome); no body made; the loads asked of the
     * ground during the join, none; and no chunk of the nine full after the join. That the search reads no block of a
     * chunk that is not loaded is the terrain's own check. The ticket is taken away in a {@code finally}.
     */
    static final class SearchLoadsNoChunk extends SessionCheck {
        /** The first block of chunk (-12500, 3000): far from every arena and from every other check's chunks. */
        private static final int X = -200_000;
        private static final int Z = 48_000;
        private static final TicketType TICKET = TicketType.PLAYER_LOADING;

        SearchLoadsNoChunk(HeldBodies held) {
            super(held);
        }

        @Override
        public String id() {
            return "session_join_search_loads_no_chunk";
        }

        @Override
        public String claim() {
            return "A join whose search looks round the owner beside a chunk not loaded and one still loading waits,"
                    + " asks the ground for no load and leaves no chunk of the nine full";
        }

        @Override
        public int timeoutTicks() {
            return 5;
        }

        @Override
        Outcome step(Arena arena, int tick) {
            ServerLevel level = arena.level;
            ServerChunkCache chunks = level.getChunkSource();
            List<ChunkPos> reached = new ArrayList<>();
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    reached.add(new ChunkPos((X >> 4) + dx, (Z >> 4) + dz));
                }
            }
            for (ChunkPos chunk : reached) {
                if (FullChunks.isFull(level, chunk.x(), chunk.z())) {
                    answers.cannotStage(fmt("the chunk %d %d is full before the join", chunk.x(), chunk.z()));
                    return finish(level);
                }
            }
            ChunkPos west = new ChunkPos((X >> 4) - 1, Z >> 4);
            chunks.addTicketAndLoadWithRadius(TICKET, west, 0);
            try {
                if (!chunks.hasChunk(west.x(), west.z()) || FullChunks.isFull(level, west.x(), west.z())) {
                    answers.cannotStage("the west chunk is not held and still loading after its ticket");
                    return finish(level);
                }
                LoadCountingGround ground = new LoadCountingGround(new LevelGround(level.getServer()));
                CompanionSession<ModOwner, SessionCompanion<MannequinBody>> session = session(level.getServer(),
                        ground);
                session.joined(idOf("search"), new CheckOwner(new Position(OVERWORLD, X + 0.5, FEET, Z + 0.5), lines));
                List<String> expected = List.of(JOINING, WAIT_LOGGED, WAIT_TOLD, WELCOME);
                answers.record(fmt("lines of the join: %s (%s)", lines, expected), lines.equals(expected));
                answers.record(fmt("bodies made by the join: %d (0)", made.size()), made.isEmpty());
                answers.record(fmt("loads asked of the ground during the join: %d (0)", ground.loads),
                        ground.loads == 0);
                List<String> full = new ArrayList<>();
                for (ChunkPos chunk : reached) {
                    if (FullChunks.isFull(level, chunk.x(), chunk.z())) {
                        full.add(chunk.x() + " " + chunk.z());
                    }
                }
                answers.record(fmt("chunks of the nine full after the join: %s (none)", full.isEmpty() ? "none" : full),
                        full.isEmpty());
                session.stopping();
            } finally {
                chunks.removeTicketWithRadius(TICKET, west, 0);
            }
            return finish(level);
        }

        /** The mod's own ground, every call passed through, with the loads asked of it counted: a test spy. */
        private static final class LoadCountingGround implements Ground {
            private final Ground real;
            private int loads;

            LoadCountingGround(Ground real) {
                this.real = real;
            }

            @Override
            public Optional<Terrain> terrainOf(String world) {
                return real.terrainOf(world);
            }

            @Override
            public boolean isChunkLoadedAt(Position at) {
                return real.isChunkLoadedAt(at);
            }

            @Override
            public void loadChunkAt(Position at) {
                loads++;
                real.loadChunkAt(at);
            }
        }
    }

    /**
     * A join with no ground within 16 blocks waits, then appears once there is ground. The owner stands 300 blocks up
     * over the arena's middle, every column within 18 blocks of them lower than 296 but for two magma blocks just under
     * them and under the place beside them, so the first thing under each is harmful, and a stone 17 blocks across from
     * them, below the height of their feet: ground beyond 16 blocks, the only ground a search reaching past 16 would
     * find. Judged: at the join the lines read the joining line, the waiting line logged and told, then the welcome; 45
     * ticks later, after two tries more, the waiting line was told once and no body was made. A stone is then put 10
     * blocks across from the owner, below the height of their feet. After the tick in which a body appears, at most 25
     * ticks later, the companion's own body is read from the session ({@code bodyOf}): it is there, in the world, and
     * on the stone. Paper's relative is {@code demo_join_with_no_ground_within_16_blocks_waits_then_appears}, the same
     * claim by another route: there the owner is 30 blocks up over a pit of lava, the stone is put 10 blocks across at
     * tick 60, and the body appears within 20 ticks; here the bound is 25 ticks, so that the bound has room for the
     * tick it was put in.
     *
     * <p>The four blocks it sets, the two magma blocks and the two stones, are made air before it stages, so a world an
     * earlier run left them in is mended, and again on every way out (the end, "cannot stage", a timeout, a throw),
     * so a second run in the same world finds none of them.
     */
    static final class NoGround extends SessionCheck {
        private static final int HIGH = 300;
        private static final int WAIT = 45;
        private static final int BODY_WITHIN = 25;
        /** How many columns each way from the owner's own are lower than their feet, but for the blocks it sets. */
        private static final int CLEAR = 18;
        /**
         * The x offsets from the middle, at HIGH - 1, of the blocks it sets: magma, magma, the stone put after the wait,
         * then the stone beyond 16 blocks, put at the join.
         */
        private static final int[] SET_AT = {0, 2, 10, 17};
        private static final UUID ID = idOf("no ground");
        private CompanionSession<ModOwner, SessionCompanion<MannequinBody>> session;
        private Arena staged;
        private BlockPos middle;
        private int placedAt = -1;

        NoGround(HeldBodies held) {
            super(held);
        }

        @Override
        public String id() {
            return "session_join_with_no_ground_within_16_blocks_waits_then_appears";
        }

        @Override
        public String claim() {
            return "A join with no ground within 16 blocks, and a stone 17 blocks off, tells the waiting line once and"
                    + " makes no body; ground put 10 blocks off, the companion's body stands on it within 25 ticks";
        }

        @Override
        public int timeoutTicks() {
            return 1 + WAIT + BODY_WITHIN + 5;
        }

        @Override
        Outcome step(Arena arena, int tick) {
            ServerLevel level = arena.level;
            if (tick == 1) {
                return join(arena);
            }
            session.tick();
            if (tick < 1 + WAIT) {
                return null;
            }
            if (tick == 1 + WAIT) {
                long told = lines.stream().filter(WAIT_TOLD::equals).count();
                answers.record(fmt("the waiting line told over %d ticks: %d times (1)", WAIT, told), told == 1);
                answers.record(fmt("bodies made while waiting: %d (0)", made.size()), made.isEmpty());
                arena.blockWithoutUpdates(new BlockPos(middle.getX() + SET_AT[2], HIGH - 1, middle.getZ()), STONE);
                placedAt = tick;
                return null;
            }
            if (made.isEmpty() && tick - placedAt < BODY_WITHIN) {
                return null;
            }
            Optional<MannequinBody> body = bodyOf(session, ID);
            boolean inTheWorld = body.isPresent() && body.get().isInTheWorld();
            boolean onIt = body.isPresent()
                    && isAt(body.get(), middle.getX() + SET_AT[2] + 0.5, HIGH, middle.getZ() + 0.5);
            answers.record(fmt("the companion's body %d ticks after the stone was put: there %s, in the world %s,"
                    + " on the stone %s (yes, yes, yes, within %d)", tick - placedAt, yesNo(body.isPresent()),
                    yesNo(inTheWorld), yesNo(onIt), BODY_WITHIN), inTheWorld && onIt && tick - placedAt <= BODY_WITHIN);
            session.stopping();
            return finish(level);
        }

        private Outcome join(Arena arena) {
            ServerLevel level = arena.level;
            middle = arena.pos(0, 0, 0);
            staged = arena;
            putAirBack();
            for (int dx = -CLEAR; dx <= CLEAR; dx++) {
                for (int dz = -CLEAR; dz <= CLEAR; dz++) {
                    int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING, middle.getX() + dx, middle.getZ() + dz);
                    if (top > HIGH - 4) {
                        answers.cannotStage(fmt("a column %d %d off reaches %d", dx, dz, top));
                        return finish(level);
                    }
                }
            }
            arena.blockWithoutUpdates(new BlockPos(middle.getX() + SET_AT[0], HIGH - 1, middle.getZ()), MAGMA);
            arena.blockWithoutUpdates(new BlockPos(middle.getX() + SET_AT[1], HIGH - 1, middle.getZ()), MAGMA);
            arena.blockWithoutUpdates(new BlockPos(middle.getX() + SET_AT[3], HIGH - 1, middle.getZ()), STONE);
            session = session(level.getServer());
            session.joined(ID, new CheckOwner(new Position(OVERWORLD, middle.getX() + 0.5, HIGH,
                    middle.getZ() + 0.5), lines));
            List<String> expected = List.of(JOINING, WAIT_LOGGED, WAIT_TOLD, WELCOME);
            answers.record(fmt("lines at the join: %s (%s)", lines, expected), lines.equals(expected));
            return null;
        }

        /** Air at the four places this check sets a block: under the owner, under the place beside them, the stones. */
        private void putAirBack() {
            for (int dx : SET_AT) {
                staged.blockWithoutUpdates(new BlockPos(middle.getX() + dx, HIGH - 1, middle.getZ()), AIR);
            }
        }

        @Override
        void letGo(ServerLevel level) {
            try {
                super.letGo(level);
            } finally {
                if (staged != null) {
                    putAirBack();
                }
            }
        }
    }

    /**
     * A body that went with its area hurt does not carry its health over a leave. The owner joins on a floor of the
     * check's own 80 blocks from the arena, its chunk held by the check's own forced chunk: a body beside them. Once the
     * level's lookup finds it, its health is set to 10 and the floor let go; the session is ticked each tick until the
     * body is gone with its chunk and the chunk is not full. The owner moves to the arena's middle, leaves and joins:
     * the new body's health is 20. Each wait is bounded, and a bound passed is "cannot stage".
     */
    static final class HurtBodyRejoin extends SessionCheck {
        private static final int OFF = 80;
        private static final int WAIT = 100;
        private CompanionSession<ModOwner, SessionCompanion<MannequinBody>> session;
        private CheckOwner owner;
        private MannequinBody hurt;
        private ChunkPos floor;
        /** The floor's blocks with what was there first, put back on every way out. */
        private final KeptPlaceChecks.SetBlocks blocks = new KeptPlaceChecks.SetBlocks();
        private int phase;
        private int mark;
        private final UUID id = idOf("hurt body");

        HurtBodyRejoin(HeldBodies held) {
            super(held);
        }

        @Override
        public String id() {
            return "session_join_after_a_hurt_body_went_has_full_health";
        }

        @Override
        public String claim() {
            return "After a body went with its area at health 10, the owner leaves and joins: the new body has"
                    + " health 20 (nothing carries health over a leave in this code)";
        }

        @Override
        public int timeoutTicks() {
            return 3 * WAIT + 5;
        }

        @Override
        Outcome step(Arena arena, int tick) {
            ServerLevel level = arena.level;
            BlockPos middle = arena.pos(0, 0, 0);
            int waited = tick - mark;
            switch (phase) {
                case 0 -> {
                    floor = new ChunkPos(middle.getX() >> 4, (middle.getZ() + OFF) >> 4);
                    level.setChunkForced(floor.x(), floor.z(), true);
                    return next(tick, 1);
                }
                case 1 -> {
                    if (!level.areEntitiesActuallyLoadedAndTicking(floor)) {
                        return waitOr(level, waited, "the floor's chunk loaded and ticking: no");
                    }
                    for (int dx = -2; dx <= 2; dx++) {
                        for (int dz = -2; dz <= 2; dz++) {
                            BlockPos at = middle.offset(dx, 0, OFF + dz);
                            blocks.set(arena, at, STONE);
                            for (int dy = 1; dy <= 3; dy++) {
                                blocks.set(arena, at.above(dy), AIR);
                            }
                        }
                    }
                    session = session(level.getServer());
                    owner = new CheckOwner(new Position(OVERWORLD, middle.getX() + 0.5, FEET, middle.getZ() + OFF + 0.5),
                            lines);
                    session.joined(id, owner);
                    hurt = bodyOf(session, id).orElse(null);
                    if (hurt == null) {
                        answers.cannotStage("no body was made on the floor");
                        return finish(level);
                    }
                    return next(tick, 2);
                }
                case 2 -> {
                    session.tick();
                    if (level.getEntity(hurt.mannequin().getUUID()) != hurt.mannequin()) {
                        return waitOr(level, waited, "the body found by its level: no");
                    }
                    hurt.setHealth(10.0);
                    level.setChunkForced(floor.x(), floor.z(), false);
                    return next(tick, 3);
                }
                case 3 -> {
                    session.tick();
                    boolean gone = bodyOf(session, id).isEmpty();
                    boolean full = FullChunks.isFull(level, floor.x(), floor.z());
                    if (!gone || full) {
                        return waitOr(level, waited, fmt("the body gone with its chunk %s, the chunk full %s",
                                yesNo(gone), yesNo(full)));
                    }
                    if (hurt.health() != 10.0) {
                        answers.cannotStage(fmt("the body went at health %.1f, where 10.0 was to be staged",
                                hurt.health()));
                        return finish(level);
                    }
                    owner.moveTo(new Position(OVERWORLD, arena.x(0), FEET, arena.z(0)));
                    session.left(id);
                    session.joined(id, owner);
                    MannequinBody fresh = bodyOf(session, id).orElse(null);
                    double health = fresh == null ? -1.0 : fresh.health();
                    answers.record(fmt("the health of the body made by the join after the leave: %.1f (20.0)", health),
                            health == 20.0);
                    session.stopping();
                    return finish(level);
                }
                default -> throw new IllegalStateException("phase " + phase);
            }
        }

        private Outcome waitOr(ServerLevel level, int waited, String conditions) {
            if (waited < WAIT) {
                return null;
            }
            answers.cannotStage(fmt("phase %d after %d ticks: %s", phase, waited, conditions));
            return finish(level);
        }

        private Outcome next(int tick, int nextPhase) {
            mark = tick;
            phase = nextPhase;
            return null;
        }

        /**
         * Put back on every way out. Phase 2 let the floor's chunk go on purpose, and a block cannot be put back in a
         * chunk that is not loaded: it is held again while the blocks go back, then let go. Safe to run twice.
         */
        @Override
        void letGo(ServerLevel level) {
            try {
                super.letGo(level);
            } finally {
                putBlocksBack(level);
            }
        }

        private void putBlocksBack(ServerLevel level) {
            if (floor == null) {
                return;
            }
            level.setChunkForced(floor.x(), floor.z(), true);
            try {
                blocks.restore();
            } finally {
                level.setChunkForced(floor.x(), floor.z(), false);
            }
        }
    }

    /**
     * A leave takes the body out: after it, the body is not in the world and its id is not held, and the owner has no
     * companion. A leave for an id with no companion changes nothing: it does not throw, logs nothing, and the other
     * owner's companion and body are still there.
     */
    static final class Leave extends SessionCheck {
        Leave(HeldBodies held) {
            super(held);
        }

        @Override
        public String id() {
            return "session_leave_takes_the_body_out";
        }

        @Override
        public String claim() {
            return "A leave takes the body out of the world and drops its id; a leave for an id with no companion changes"
                    + " nothing";
        }

        @Override
        public int timeoutTicks() {
            return 5;
        }

        @Override
        Outcome step(Arena arena, int tick) {
            CompanionSession<ModOwner, SessionCompanion<MannequinBody>> session = session(arena.level.getServer());
            UUID leaving = idOf("leaving");
            UUID staying = idOf("staying");
            session.joined(leaving, ownerAt(arena, -4, 0));
            session.joined(staying, ownerAt(arena, 4, 0));
            MannequinBody body = bodyOf(session, leaving).orElse(null);
            MannequinBody other = bodyOf(session, staying).orElse(null);
            if (body == null || other == null || !body.isInTheWorld() || !isHeld(body)) {
                answers.cannotStage("the two bodies are not both made, the leaving one in the world and held");
                return finish(arena.level);
            }
            session.left(leaving);
            answers.record(fmt("after the leave, the body in the world: %s (no)", yesNo(body.isInTheWorld())),
                    !body.isInTheWorld());
            answers.record(fmt("after the leave, its id held: %s (no)", yesNo(isHeld(body))), !isHeld(body));
            answers.record(fmt("after the leave, the owner has a companion: %s (no)",
                    yesNo(session.hasCompanion(leaving))), !session.hasCompanion(leaving));
            int linesBefore = lines.size();
            int companionsBefore = session.companions();
            noThrow("a leave for an id with no companion", () -> session.left(idOf("never joined")));
            List<String> logged = lines.subList(linesBefore, lines.size());
            boolean otherThere = bodyOf(session, staying).orElse(null) == other && other.isInTheWorld();
            answers.record(fmt("that leave: lines logged %s, companions %d to %d, the other's body there %s"
                            + " (none, 1 to 1, yes)", logged, companionsBefore, session.companions(),
                    yesNo(otherThere)),
                    logged.isEmpty() && companionsBefore == 1 && session.companions() == 1 && otherThere);
            session.stopping();
            return finish(arena.level);
        }
    }

    /**
     * The companion sneaks with its owner: the owner sneaks, and after the session's next tick the body crouches; the
     * owner stands, and after the next it stands. Its health set to 0, the owner sneaks, and after the next tick the
     * body still stands: a dead body is not posed. Each pose is read right after the session's tick, in the same tick.
     */
    static final class Sneaks extends SessionCheck {
        private CompanionSession<ModOwner, SessionCompanion<MannequinBody>> session;
        private CheckOwner owner;
        private MannequinBody body;

        Sneaks(HeldBodies held) {
            super(held);
        }

        @Override
        public String id() {
            return "session_sneaks_with_its_owner_and_a_dead_body_is_not_posed";
        }

        @Override
        public String claim() {
            return "The body crouches when its owner sneaks and stands when they stand; a dead body is not posed";
        }

        @Override
        public int timeoutTicks() {
            return 6;
        }

        @Override
        Outcome step(Arena arena, int tick) {
            switch (tick) {
                case 1 -> {
                    session = session(arena.level.getServer());
                    owner = ownerAt(arena, 0, 0);
                    session.joined(idOf("sneaks"), owner);
                    body = bodyOf(session, idOf("sneaks")).orElse(null);
                    if (body == null) {
                        answers.cannotStage("no body was made");
                        return finish(arena.level);
                    }
                    owner.sneak(true);
                    return null;
                }
                case 2 -> {
                    session.tick();
                    Pose pose = body.pose();
                    answers.record(fmt("the owner sneaks; after the next tick the pose: %s (sneaking)", pose.word()),
                            pose == Pose.SNEAKING);
                    owner.sneak(false);
                    return null;
                }
                case 3 -> {
                    session.tick();
                    Pose pose = body.pose();
                    answers.record(fmt("the owner stands; after the next tick the pose: %s (standing)", pose.word()),
                            pose == Pose.STANDING);
                    body.setHealth(0.0);
                    owner.sneak(true);
                    return null;
                }
                default -> {
                    session.tick();
                    if (!body.isDead()) {
                        answers.cannotStage("the body is not dead at health 0");
                    }
                    Pose pose = body.pose();
                    answers.record(fmt("dead, the owner sneaks; after the next tick the pose: %s (standing)",
                            pose.word()), pose == Pose.STANDING);
                    session.stopping();
                    return finish(arena.level);
                }
            }
        }
    }

    /**
     * A second join for an owner whose companion is still there, by a login of its own: the same body, in the world and
     * held, and no other made; its pose then follows the new login's sneaking, not the old one's.
     */
    static final class SecondJoin extends SessionCheck {
        SecondJoin(HeldBodies held) {
            super(held);
        }

        @Override
        public String id() {
            return "session_second_join_leaves_one_body";
        }

        @Override
        public String claim() {
            return "A second join for the same owner, with no leave before it, keeps the companion and their one body, and"
                    + " they then answer the new login";
        }

        @Override
        public int timeoutTicks() {
            return 5;
        }

        @Override
        Outcome step(Arena arena, int tick) {
            CompanionSession<ModOwner, SessionCompanion<MannequinBody>> session = session(arena.level.getServer());
            UUID id = idOf("second join");
            CheckOwner oldLogin = ownerAt(arena, 0, 0);
            session.joined(id, oldLogin);
            MannequinBody first = bodyOf(session, id).orElse(null);
            if (first == null) {
                answers.cannotStage("the first join made no body");
                return finish(arena.level);
            }
            CheckOwner newLogin = ownerAt(arena, 6, 0);
            session.joined(id, newLogin);
            MannequinBody now = bodyOf(session, id).orElse(null);
            answers.record(fmt("bodies made by the two joins: %d (1)", made.size()), made.size() == 1);
            answers.record(fmt("the companion's body is the first join's, in the world and held: %s (yes)",
                    yesNo(now == first && isSameAndThere(first, first, held))),
                    now == first && isSameAndThere(first, first, held));
            answers.record(fmt("told: the new login %s ([%s])", newLogin.told(), WELCOME),
                    newLogin.told().equals(List.of(WELCOME)));
            oldLogin.sneak(true);
            session.tick();
            String withTheOld = first.pose().word();
            oldLogin.sneak(false);
            newLogin.sneak(true);
            session.tick();
            String withTheNew = first.pose().word();
            answers.record(fmt("the pose as the old login sneaks: %s (standing); as the new one does: %s (sneaking)",
                    withTheOld, withTheNew), withTheOld.equals("standing") && withTheNew.equals("sneaking"));
            session.stopping();
            return finish(arena.level);
        }
    }

    /**
     * A leave for a second login keeps the companion until the limit (#270), through the session over the mod's own
     * body adapter and the check's clock, with the session's default wait: the body stays in the world, held and
     * counted once, and is not made again; a join in time finds the same companion and body; the next such leave, the
     * clock at the limit and one tick later, takes both out. The mod's reader of the logins is asked once: with no
     * client it finds none, but it names the login's states, which only the access transformer makes readable, so a
     * server that runs without the transformer applied fails here. A login found is not shown: no client, no login.
     */
    static final class SecondLoginKeeps extends SessionCheck {
        SecondLoginKeeps(HeldBodies held) {
            super(held);
        }

        @Override
        public String id() {
            return "session_second_login_keeps_the_companion_until_the_limit";
        }

        @Override
        public String claim() {
            return "The session, told that a leave is for a second login, keeps the companion and their one body until"
                    + " the limit; a join in time finds the same ones; at the limit they are taken out. That a"
                    + " logout tells it so is not shown";
        }

        @Override
        public int timeoutTicks() {
            return 5;
        }

        @Override
        Outcome step(Arena arena, int tick) {
            CompanionSession<ModOwner, SessionCompanion<MannequinBody>> session = session(arena.level.getServer());
            UUID id = idOf("second login");
            session.joined(id, ownerAt(arena, 0, 0));
            MannequinBody body = bodyOf(session, id).orElse(null);
            if (body == null || !body.isInTheWorld() || !isHeld(body)) {
                answers.cannotStage("the join made no body, in the world and held");
                return finish(arena.level);
            }
            SessionCompanion<MannequinBody> companion = session.companionOf(id).orElseThrow();
            boolean loginInHand = SecondLoginReader.isSecondLogin(arena.level.getServer(), id);
            answers.record(fmt("the mod's reader of the logins, with no client: a second login in hand %s (no)",
                    yesNo(loginInHand)), !loginInHand);
            session.leftForSecondLogin(id);
            answers.record(fmt("after the leave for a second login: body in the world %s (yes), held %s (yes),"
                            + " companions %d (1), bodies made %d (1)", yesNo(body.isInTheWorld()), yesNo(isHeld(body)),
                    session.companions(), made.size()),
                    body.isInTheWorld() && isHeld(body) && session.companions() == 1 && made.size() == 1);
            CheckOwner back = ownerAt(arena, 6, 0);
            session.joined(id, back);
            boolean same = session.companionOf(id).orElse(null) == companion
                    && bodyOf(session, id).orElse(null) == body;
            answers.record(fmt("a join in time: the same companion and body %s (yes), in the world and held %s (yes),"
                            + " bodies made %d (1)", yesNo(same), yesNo(isSameAndThere(body, body, held)), made.size()),
                    same && isSameAndThere(body, body, held) && made.size() == 1);
            session.leftForSecondLogin(id);
            Duration limit = CompanionSettings.DEFAULTS.secondLoginWait();
            now = now.plus(limit).minusMillis(1);
            session.tick();
            answers.record(fmt("one tick 1 ms before the limit (%s): body in the world %s (yes), companion %s (yes)",
                    limit, yesNo(body.isInTheWorld()), yesNo(session.hasCompanion(id))),
                    body.isInTheWorld() && session.hasCompanion(id));
            now = now.plusMillis(1);
            session.tick();
            answers.record(fmt("one tick at the limit: companion %s (no), body in the world %s (no), held %s (no)",
                    yesNo(session.hasCompanion(id)), yesNo(body.isInTheWorld()), yesNo(isHeld(body))),
                    !session.hasCompanion(id) && !body.isInTheWorld() && !isHeld(body));
            session.stopping();
            return finish(arena.level);
        }
    }

    /** What both throwing checks read of the owner who does not throw: the same body, in the world and held. */
    private static boolean isSameAndThere(MannequinBody now, MannequinBody before, HeldBodies held) {
        return now == before && now.isInTheWorld() && held.holds(now.mannequin().getUUID());
    }

    /**
     * An owner whose position throws from its second ask, so the join throws after their companion is in the session,
     * joining beside an owner who has a companion. The join does not throw; the thrower has no companion and no body
     * was made for them; the join's lines are the joining line, then "joining threw", then the line of a join that
     * threw, told to the thrower and to no other owner. Over the next 20 ticks no tick
     * of the session throws, and the other's companion keeps the same body, in the world and held. A later join for the
     * thrower's id with an owner who does not throw makes one body.
     */
    static final class ThrowingOnJoin extends SessionCheck {
        private static final int TICKS = 20;
        private final UUID thrower = idOf("thrower");
        private final UUID other = idOf("other");
        private final List<String> threwAt = new ArrayList<>();
        private final List<String> notThere = new ArrayList<>();
        private CompanionSession<ModOwner, SessionCompanion<MannequinBody>> session;
        private MannequinBody othersBody;

        ThrowingOnJoin(HeldBodies held) {
            super(held);
        }

        @Override
        public String id() {
            return "session_throwing_owner_on_join";
        }

        @Override
        public String claim() {
            return "A join whose owner throws does not throw, leaves no companion or body for them, logs it and tells"
                    + " them so; the other owner's companion carries on, and a later sound join makes one body";
        }

        @Override
        public int timeoutTicks() {
            return TICKS + 5;
        }

        @Override
        Outcome step(Arena arena, int tick) {
            if (tick == 1) {
                session = session(arena.level.getServer());
                CheckOwner sound = ownerAt(arena, 6, 0);
                session.joined(other, sound);
                othersBody = bodyOf(session, other).orElse(null);
                if (othersBody == null) {
                    answers.cannotStage("no body was made for the other owner");
                    return finish(arena.level);
                }
                CheckOwner throwing = ownerAt(arena, -6, 0);
                throwing.throwFromPositionAsk(2);
                int madeBefore = made.size();
                int linesBefore = lines.size();
                noThrow("the thrower's join", () -> session.joined(thrower, throwing));
                answers.record(fmt("the thrower: a companion %s, bodies made for them %d (no, 0)",
                        yesNo(session.hasCompanion(thrower)), made.size() - madeBefore),
                        !session.hasCompanion(thrower) && made.size() == madeBefore);
                List<String> logged = List.copyOf(lines.subList(linesBefore, lines.size()));
                answers.record(fmt("lines of that join: %s (the joining line, then \"%s\" and the trouble, then"
                        + " \"%s\" and its cause, then \"%s\")", logged, JOIN_THREW, UNKNOWN_ERROR, COULD_NOT_JOIN),
                        logged.size() == 4
                        && logged.get(0).equals(JOINING) && logged.get(1).startsWith(JOIN_THREW)
                        && logged.get(2).startsWith(UNKNOWN_ERROR) && logged.get(3).equals(COULD_NOT_JOIN));
                answers.record(fmt("told: the thrower %s, the other owner %s ([%s], [%s])", throwing.told(),
                        sound.told(), COULD_NOT_JOIN, WELCOME), throwing.told().equals(List.of(COULD_NOT_JOIN))
                        && sound.told().equals(List.of(WELCOME)));
                return null;
            }
            tickThrew(threwAt, tick - 1, thrown(session::tick));
            if (!isSameAndThere(bodyOf(session, other).orElse(null), othersBody, held)) {
                notThere.add("t" + (tick - 1));
            }
            if (tick <= TICKS) {
                return null;
            }
            answers.record(fmt("the session's ticks that threw: %s (none)", threwAt.isEmpty() ? "none" : threwAt),
                    threwAt.isEmpty());
            answers.record(fmt("the other's companion over %d ticks, the same body in the world and held: %s (yes)",
                    TICKS, notThere.isEmpty() ? "yes" : "no, " + notThere), notThere.isEmpty());
            int madeBefore = made.size();
            session.joined(thrower, ownerAt(arena, -6, 0));
            answers.record(fmt("bodies made by a later join for the thrower's id, its owner sound: %d (1)",
                    made.size() - madeBefore), made.size() - madeBefore == 1);
            session.stopping();
            return finish(arena.level);
        }
    }

    /**
     * An owner every ask of whom but being told throws from just after the join, beside an owner who does not throw,
     * over 20 ticks of the session. No tick of the session throws; "its tick threw" is logged once and the thrower told
     * the trouble line once, the other owner nothing of it; the thrower keeps their companion, the same body, in the
     * world and held; the other's companion keeps the same body, in the world and held, on every tick. Then, the
     * throwing over and the owner sneaking, one tick poses the body sneaking, and a new trouble is logged and told once
     * more.
     */
    static final class ThrowingOnTick extends SessionCheck {
        private static final int TICKS = 20;
        private final UUID thrower = idOf("thrower");
        private final UUID other = idOf("other");
        private final List<String> threwAt = new ArrayList<>();
        private final List<String> notThere = new ArrayList<>();
        private CompanionSession<ModOwner, SessionCompanion<MannequinBody>> session;
        private CheckOwner throwing;
        private CheckOwner sound;
        private MannequinBody throwersBody;
        private MannequinBody othersBody;

        ThrowingOnTick(HeldBodies held) {
            super(held);
        }

        @Override
        public String id() {
            return "session_throwing_owner_on_tick";
        }

        @Override
        public String claim() {
            return "A companion whose owner throws on their tick is kept, logged once and their owner told once; the"
                    + " session's tick does not throw, the other owner's companion carries on; after a clean tick they"
                    + " tick again, and a new trouble is logged and told again";
        }

        @Override
        public int timeoutTicks() {
            return TICKS + 5;
        }

        @Override
        Outcome step(Arena arena, int tick) {
            if (tick == 1) {
                session = session(arena.level.getServer());
                throwing = ownerAt(arena, -6, 0);
                sound = ownerAt(arena, 6, 0);
                session.joined(thrower, throwing);
                session.joined(other, sound);
                throwersBody = bodyOf(session, thrower).orElse(null);
                othersBody = bodyOf(session, other).orElse(null);
                if (throwersBody == null || othersBody == null) {
                    answers.cannotStage("the two bodies were not both made");
                    return finish(arena.level);
                }
                throwing.throwOnEveryAskButBeingTold();
                return null;
            }
            tickThrew(threwAt, tick - 1, thrown(session::tick));
            if (!isSameAndThere(bodyOf(session, other).orElse(null), othersBody, held)) {
                notThere.add("t" + (tick - 1));
            }
            if (tick <= TICKS) {
                return null;
            }
            answers.record(fmt("the session's ticks that threw: %s (none)", threwAt.isEmpty() ? "none" : threwAt),
                    threwAt.isEmpty());
            long logged = count(lines, TICK_THREW);
            answers.record(fmt("\"its tick threw\" logged: %d times (1)", logged), logged == 1);
            answers.record(fmt("the thrower's companion: the same body, in the world and held: %s (yes)",
                    yesNo(isSameAndThere(bodyOf(session, thrower).orElse(null), throwersBody, held))),
                    isSameAndThere(bodyOf(session, thrower).orElse(null), throwersBody, held));
            answers.record(fmt("told: the thrower %s, the other owner %s ([%s, %s], [%s])", throwing.told(),
                    sound.told(), WELCOME, IN_TROUBLE, WELCOME), throwing.told().equals(List.of(WELCOME, IN_TROUBLE))
                    && sound.told().equals(List.of(WELCOME)));
            answers.record(fmt("the other's companion, the same body in the world and held, on every tick: %s (yes)",
                    notThere.isEmpty() ? "yes" : "no, " + notThere), notThere.isEmpty());
            throwing.stopThrowing();
            throwing.sneak(true);
            session.tick();
            Pose afterTheTrouble = throwersBody.pose();
            throwing.throwOnEveryAskButBeingTold();
            session.tick();
            answers.record(fmt("the throwing over and the owner sneaking, the pose after one tick: %s (SNEAKING)",
                    afterTheTrouble), afterTheTrouble == Pose.SNEAKING);
            answers.record(fmt("a new trouble after it: \"its tick threw\" logged %d times in all, the thrower told %s"
                    + " (2, [%s, %s, %s])", count(lines, TICK_THREW), throwing.told(), WELCOME, IN_TROUBLE, IN_TROUBLE),
                    count(lines, TICK_THREW) == 2 && throwing.told().equals(List.of(WELCOME, IN_TROUBLE, IN_TROUBLE)));
            session.stopping();
            return finish(arena.level);
        }
    }

    /**
     * Trouble taking a companion out: a session of the check's own whose bodies throw when taken out, each a {@link
     * MannequinBody} that the check takes out itself at the end. An owner who throws as they are told joins beside one
     * who does not, so their join throws at the welcome, after their body is made; then 20 ticks. The join does not
     * throw, nor any tick of the session; "joining threw", "taking the body out threw" and "telling their owner threw"
     * are logged once each; the thrower has no companion; the other's companion keeps the same body, in the world, on
     * every tick. A later join for the thrower's id, its owner sound, makes one body; that owner's leave then takes the
     * companion out of the session, their body's throw logged as the take-out's trouble and nothing else logged.
     */
    static final class TroubleTakingOut extends SessionCheck {
        private static final int TICKS = 20;
        private final UUID thrower = idOf("thrower");
        private final UUID other = idOf("other");
        private final List<String> threwAt = new ArrayList<>();
        private final List<String> notThere = new ArrayList<>();
        private CompanionSession<ModOwner, SessionCompanion<ThrowingBody>> session;
        private ThrowingBody othersBody;

        TroubleTakingOut(HeldBodies held) {
            super(held);
        }

        @Override
        public String id() {
            return "session_trouble_taking_a_companion_out";
        }

        @Override
        public String claim() {
            return "A companion whose join throws and whose body throws as it is taken out is dropped, each trouble"
                    + " logged; the session's tick does not throw, the other owner carries on, and a later join makes one"
                    + " body, which a leave takes out of the session with the take-out's own line";
        }

        @Override
        public int timeoutTicks() {
            return TICKS + 5;
        }

        @Override
        Outcome step(Arena arena, int tick) {
            if (tick == 1) {
                session = sessionOn(arena.level.getServer(), name -> standing -> {
                    MannequinBody body = new MannequinMaker(arena.level.getServer(), name, Skins.DEFAULT_BUILT_IN, held)
                            .make(standing).orElseThrow();
                    made.add(body);
                    return Optional.of(new ThrowingBody(body));
                }, new LevelGround(arena.level.getServer()), body -> {
                });
                session.joined(other, ownerAt(arena, 6, 0));
                othersBody = bodyOf(session, other).orElse(null);
                CheckOwner throwing = ownerAt(arena, -6, 0);
                throwing.throwWhenTold();
                int madeBefore = made.size();
                noThrow("the thrower's join", () -> session.joined(thrower, throwing));
                if (made.size() - madeBefore != 1 || othersBody == null) {
                    answers.cannotStage("the two bodies were not both made");
                    return finish(arena.level);
                }
                return null;
            }
            tickThrew(threwAt, tick - 1, thrown(session::tick));
            ThrowingBody now = bodyOf(session, other).orElse(null);
            if (now != othersBody || !now.isInTheWorld()) {
                notThere.add("t" + (tick - 1));
            }
            if (tick <= TICKS) {
                return null;
            }
            answers.record(fmt("the session's ticks that threw: %s (none)", threwAt.isEmpty() ? "none" : threwAt),
                    threwAt.isEmpty());
            long joinLines = count(lines, JOIN_THREW);
            long takeOutLines = count(lines, TAKE_OUT_THREW);
            long tellLines = count(lines, TELL_THREW);
            answers.record(fmt("logged: \"joining threw\" %d times, \"taking the body out threw\" %d times, \"telling"
                    + " their owner threw\" %d times (1, 1, 1)", joinLines, takeOutLines, tellLines), joinLines == 1
                    && takeOutLines == 1 && tellLines == 1);
            answers.record(fmt("the thrower has a companion: %s (no)", yesNo(session.hasCompanion(thrower))),
                    !session.hasCompanion(thrower));
            answers.record(fmt("the other's companion, the same body in the world, on every tick: %s (yes)",
                    notThere.isEmpty() ? "yes" : "no, " + notThere), notThere.isEmpty());
            int madeBefore = made.size();
            session.joined(thrower, ownerAt(arena, -6, 0));
            answers.record(fmt("bodies made by a later join for the thrower's id while its first body cannot be taken"
                    + " out (issue 447): %d (0)", made.size() - madeBefore), made.size() - madeBefore == 0);
            long earlierBodyLines = count(lines, KnownError.EARLIER_BODY.line());
            answers.record(fmt("the log's lines of that join with the code earlier-body: %d (1)", earlierBodyLines),
                    earlierBodyLines == 1);
            int linesBefore = lines.size();
            session.left(thrower);
            List<String> logged = List.copyOf(lines.subList(linesBefore, lines.size()));
            answers.record(fmt("a leave for the thrower's id, who has no companion: a companion %s, lines logged %s"
                    + " (no, none)", yesNo(session.hasCompanion(thrower)), logged),
                    !session.hasCompanion(thrower) && logged.isEmpty());
            return finish(arena.level);
        }
    }

    /** A body that throws when it is taken out of the world, and is not taken out: the check does that at the end. */
    private record ThrowingBody(MannequinBody body) implements BodyLife, BodyPose, SteeredBody {
        @Override
        public void takeOutOfTheWorld() {
            throw new IllegalStateException("the check's body throws when taken out");
        }

        @Override
        public boolean isInTheWorld() {
            return body.isInTheWorld();
        }

        @Override
        public boolean isDead() {
            return body.isDead();
        }

        @Override
        public double health() {
            return body.health();
        }

        @Override
        public double greatestHealth() {
            return body.greatestHealth();
        }

        @Override
        public void setHealth(double health) {
            body.setHealth(health);
        }

        @Override
        public Standing standing() {
            return body.standing();
        }

        @Override
        public Pose pose() {
            return body.pose();
        }

        @Override
        public void setPose(Pose pose) {
            body.setPose(pose);
        }

        @Override
        public boolean isOnTheGround() {
            return body.isOnTheGround();
        }

        @Override
        public boolean isInWater() {
            return body.isInWater();
        }

        @Override
        public int ageInTicks() {
            return body.ageInTicks();
        }

        @Override
        public long gameTime() {
            return body.gameTime();
        }

        @Override
        public int simulationDistanceInChunks() {
            return body.simulationDistanceInChunks();
        }

        @Override
        public void face(Facing facing) {
            body.face(facing);
        }

        @Override
        public void jump(boolean jumps) {
            body.jump(jumps);
        }

        @Override
        public void walk(float yaw, Gait gait) {
            body.walk(yaw, gait);
        }

        @Override
        public void stopWalking() {
            body.stopWalking();
        }
    }

    /**
     * A player named as the companion is on the server's list: the companion and that player have different ids, and
     * the player keeps their own. All of it happens within one call of this check, so that no other check ever sees a
     * player online: nothing on the list; the player put on; their id read; the session makes the companion Ranger for
     * the check's own owner; read; the body taken out through the session's leave; read again; the player taken off in
     * a {@code finally}. Judged: the list's size before and after, 0; the body's id is not the player's; the player's
     * id is the written one before the body, with it and after it is taken out, the list finding that same player by
     * their id and by the name Ranger each time; the body's id is held while the body is in the world. The body's name
     * plate with the player on is written as read, not judged. Cannot stage: a player is already online, or no body is
     * made.
     *
     * <p>The player is a stand-in with no client, allowed for this one check only. It is made here, privately
     * ({@link NoClientPlayer}), as the game's own {@code GameTestHelper#makeMockServerPlayerInLevel} makes one, and
     * nothing else may use it. It stands at 0, 0, 0 of the overworld in creative mode, 100 blocks under the first
     * arena's floor, and is on the list only within this call. Nothing else reacts to it: the mod's login and logout
     * handlers are not registered in a checks run; no mob ticks while it is on, as this check and the session's tick
     * both come after the levels' ticks; and of the running checks' {@code entityJoined}, which is handed the player as
     * an entity that joined, only the hunt checks read an entity, and act on a projectile alone.
     *
     * @platform.neoforge name-cache: The game's login path (PlayerList#placeNewPlayer) writes usercache.json, and
     *     NeoForge's own login handler writes usernamecache.json, for the stand-in player. The checks run puts both
     *     files in the run folder back as they were (the build script's keepNameFiles and restoreNameFiles). Read
     *     (26.3 source and NeoForge's), not run.
     */
    static final class CompanionIdIsNotAPlayers extends SessionCheck {
        /**
         * The stand-in player's id, written here: the one the game gives a player named Ranger on a server that checks
         * no accounts (the version 3 id of "OfflinePlayer:Ranger"), so an id made from the companion's name fails.
         */
        private static final UUID PLAYER_ID = UUID.fromString("9d925811-1c3a-348c-9939-c8e0b6f48244");

        CompanionIdIsNotAPlayers(HeldBodies held) {
            super(held);
        }

        @Override
        public String id() {
            return "session_companions_id_is_not_a_players";
        }

        @Override
        public String claim() {
            return "With a player named as the companion on the server, the companion and that player have different"
                    + " ids, and the player keeps their own.";
        }

        @Override
        public int timeoutTicks() {
            return 5;
        }

        @Override
        Outcome step(Arena arena, int tick) {
            ServerLevel level = arena.level;
            PlayerList list = level.getServer().getPlayerList();
            answers.record(fmt("players on the list before: %d (0)", list.getPlayerCount()),
                    list.getPlayerCount() == 0);
            if (list.getPlayerCount() != 0) {
                answers.cannotStage("a player is already online");
                return finish(level);
            }
            NoClientPlayer player = new NoClientPlayer(level);
            try {
                putOn(list, player);
                judgeWithPlayerOn(arena, list, player);
            } finally {
                player.takeOff(list);
            }
            answers.record(fmt("players on the list after: %d (0)", list.getPlayerCount()),
                    list.getPlayerCount() == 0);
            return finish(level);
        }

        /** On the list through a connection that goes nowhere, as the game's own mock player is. */
        private static void putOn(PlayerList list, NoClientPlayer player) {
            Connection connection = new Connection(PacketFlow.SERVERBOUND);
            new EmbeddedChannel(connection);
            list.placeNewPlayer(connection, player, player.cookie);
        }

        private void judgeWithPlayerOn(Arena arena, PlayerList list, NoClientPlayer player) {
            judgePlayer("before the body", list, player);
            CompanionSession<ModOwner, SessionCompanion<MannequinBody>> session = session(arena.level.getServer());
            UUID owner = idOf("owner of the companion beside a player");
            session.joined(owner, ownerAt(arena, 0, 0));
            MannequinBody body = bodyOf(session, owner).orElse(null);
            if (body == null || !body.isInTheWorld()) {
                answers.cannotStage("the join made no body in the world");
                return;
            }
            UUID bodyId = body.mannequin().getUUID();
            answers.record(fmt("the body's id %s, the player's %s: different (yes)", bodyId, player.getUUID()),
                    !bodyId.equals(player.getUUID()));
            answers.record(fmt("the body's id held while it is in the world: %s (yes)", yesNo(isHeld(body))),
                    isHeld(body));
            judgePlayer("with the body", list, player);
            Component plate = body.mannequin().getCustomName();
            answers.note(fmt("the body's name plate with the player on: \"%s\"", plate == null ? "none"
                    : plate.getString()));
            session.left(owner);
            judgePlayer("after the body is taken out", list, player);
        }

        /** The player's id is the written one, and the list finds that same player by it and by the name Ranger. */
        private void judgePlayer(String when, PlayerList list, NoClientPlayer player) {
            boolean written = player.getUUID().equals(PLAYER_ID);
            boolean byId = list.getPlayer(PLAYER_ID) == player;
            boolean byName = list.getPlayer(NAME) == player;
            answers.record(fmt("the player %s: id %s (%s), found by it %s (yes), found by the name %s %s (yes)", when,
                    player.getUUID(), PLAYER_ID, yesNo(byId), NAME, yesNo(byName)), written && byId && byName);
        }

        /**
         * A player with no client: a real server player on a connection that goes nowhere, named as the companion.
         * Only this check makes one.
         */
        private static final class NoClientPlayer extends ServerPlayer {
            private final CommonListenerCookie cookie;

            NoClientPlayer(ServerLevel level) {
                this(level, CommonListenerCookie.createInitial(new GameProfile(PLAYER_ID, NAME), false));
            }

            private NoClientPlayer(ServerLevel level, CommonListenerCookie cookie) {
                super(level.getServer(), level, cookie.gameProfile(), cookie.clientInformation());
                this.cookie = cookie;
            }

            @Override
            public GameType gameMode() {
                return GameType.CREATIVE;
            }

            /** Off the list and out of the level, if the player got on. */
            void takeOff(PlayerList list) {
                if (list.getPlayers().contains(this)) {
                    list.remove(this);
                }
            }
        }
    }

    /**
     * The server's stop: two owners with companions, then the session's stop. Neither body is in the world, neither id
     * is held, and the session has no companion; a leave afterwards for each throws nothing and logs nothing.
     */
    static final class Stopping extends SessionCheck {
        Stopping(HeldBodies held) {
            super(held);
        }

        @Override
        public String id() {
            return "session_stopping_takes_its_bodies_out";
        }

        @Override
        public String claim() {
            return "The stop takes every body out of the world, drops every id and every companion; a leave afterwards"
                    + " does nothing";
        }

        @Override
        public int timeoutTicks() {
            return 5;
        }

        @Override
        Outcome step(Arena arena, int tick) {
            CompanionSession<ModOwner, SessionCompanion<MannequinBody>> session = session(arena.level.getServer());
            UUID first = idOf("first");
            UUID second = idOf("second");
            session.joined(first, ownerAt(arena, -6, 0));
            session.joined(second, ownerAt(arena, 6, 0));
            List<MannequinBody> bodies = new ArrayList<>();
            bodyOf(session, first).ifPresent(bodies::add);
            bodyOf(session, second).ifPresent(bodies::add);
            if (bodies.size() != 2) {
                answers.cannotStage("the two bodies were not both made");
                return finish(arena.level);
            }
            session.stopping();
            long inTheWorld = bodies.stream().filter(MannequinBody::isInTheWorld).count();
            long stillHeld = bodies.stream().filter(this::isHeld).count();
            answers.record(fmt("bodies in the world after the stop: %d (0)", inTheWorld), inTheWorld == 0);
            answers.record(fmt("ids held after the stop: %d (0)", stillHeld), stillHeld == 0);
            answers.record(fmt("companions in the session after the stop: %d (0)", session.companions()),
                    session.companions() == 0);
            int linesBefore = lines.size();
            noThrow("a leave afterwards for each", () -> {
                session.left(first);
                session.left(second);
            });
            List<String> logged = lines.subList(linesBefore, lines.size());
            answers.record(fmt("those leaves: lines logged %s (none)", logged), logged.isEmpty());
            return finish(arena.level);
        }
    }
}
