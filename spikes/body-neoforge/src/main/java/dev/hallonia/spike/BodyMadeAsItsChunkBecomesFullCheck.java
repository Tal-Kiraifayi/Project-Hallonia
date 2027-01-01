package dev.hallonia.spike;

import static dev.hallonia.spike.CheckAnswers.fmt;

import dev.hallonia.spike.core.BodyPresence;
import dev.hallonia.spike.core.Facing;
import dev.hallonia.spike.core.HeldBodies;
import dev.hallonia.spike.core.JoinRule;
import dev.hallonia.spike.core.Owner;
import dev.hallonia.spike.core.Position;
import dev.hallonia.spike.core.Presence;
import dev.hallonia.spike.core.Standing;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.decoration.Mannequin;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;

/**
 * The core's presence keeps a body the mod makes in the tick its chunk becomes full: one body, the same one at every
 * tick, in the world and here from the tick it is made, with only "body spawned" said and nothing told. In one tick a
 * far chunk of its own, not loaded, is forced; a {@link BodyPresence} on the mod's {@link MannequinMaker} and
 * {@link LevelGround}, with do-nothing body changes and death return and a check-only owner standing in that chunk,
 * arrives; then its {@code tick()} runs once on each of the next 20 ticks. The maker is wrapped by this check only to
 * count the bodies made. The scene stages its case only if the level's lookup does not find the body in the tick it is
 * made; the tick the lookup first finds it is noted, not judged. Every expected value is written here. On every way
 * out, a timeout and a throw included, each body made is taken out, then the chunk is let go; a throw is then passed
 * on to the runner, which records that the check threw.
 *
 * @platform.neoforge chunk-full-by-scene: ServerLevel#setChunkForced(x, z, true) holds the chunk at level 31 and
 *     loads it to full before it returns. A body added there in that tick is not yet found by Level#getEntity: the
 *     entity manager learns the chunk is full from a task ChunkHolder#scheduleFullChunkPromotion queues on the main
 *     thread, and tracks the body only then (PersistentEntitySectionManager#updateChunkStatus). The mechanism, the
 *     forced load and the promotion task, is Read (26.3 source); only that the lookup finds the body some ticks late
 *     is Tested headless (presence_keeps_a_body_made_as_its_chunk_becomes_full).
 */
final class BodyMadeAsItsChunkBecomesFullCheck implements Check {
    private static final String OVERWORLD = "minecraft:overworld";
    private static final String NAME = "Ranger";
    private static final String TAG = "hallonia_spike_companion";
    private static final String SPAWNED = "body spawned";
    private static final int TICKS = 20;
    /** The middle of a far chunk no other check uses. */
    private static final int X = -200_000 + 8;
    private static final int Z = 16_000 + 8;
    private static final int CHUNK_X = X >> 4;
    private static final int CHUNK_Z = Z >> 4;
    private final HeldBodies held;
    private final CheckAnswers answers = new CheckAnswers();
    private final List<MannequinBody> made = new ArrayList<>();
    private final List<String> said = new ArrayList<>();
    private final List<String> told = new ArrayList<>();
    private final List<String> notTheSameBody = new ArrayList<>();
    private final List<String> notInTheWorld = new ArrayList<>();
    private final List<String> notHere = new ArrayList<>();
    private BodyPresence<MannequinBody> presence;
    private MannequinBody first;
    private boolean forced;
    private int foundAt = -1;

    BodyMadeAsItsChunkBecomesFullCheck(HeldBodies held) {
        this.held = held;
    }

    @Override
    public String id() {
        return "presence_keeps_a_body_made_as_its_chunk_becomes_full";
    }

    @Override
    public String claim() {
        return "A body made in the tick its chunk becomes full is kept: one body, in the world and here from that tick,"
                + " with only \"body spawned\" said";
    }

    @Override
    public int timeoutTicks() {
        return TICKS + 10;
    }

    @Override
    public void start(Arena arena) {
    }

    /** Every way out lets the scene go: a throw takes the bodies out and lets the chunk go before it is passed on. */
    @Override
    public Outcome tick(Arena arena, int tick) {
        try {
            return step(arena.level, tick);
        } catch (RuntimeException | Error thrown) {
            letGoAfter(thrown, arena.level);
            throw thrown;
        }
    }

    private Outcome step(ServerLevel level, int tick) {
        int sceneTick = tick - 1;
        if (sceneTick == 0) {
            return arrive(level);
        }
        presence.tick();
        read(level, sceneTick);
        if (sceneTick < TICKS) {
            return null;
        }
        judge(level);
        return finish(level);
    }

    private Outcome arrive(ServerLevel level) {
        if (FullChunks.isFull(level, CHUNK_X, CHUNK_Z)) {
            answers.cannotStage("the far chunk is full before the scene forces it");
            return finish(level);
        }
        level.setChunkForced(CHUNK_X, CHUNK_Z, true);
        forced = true;
        if (!FullChunks.isFull(level, CHUNK_X, CHUNK_Z)) {
            answers.cannotStage("the far chunk is not full after it was forced");
            return finish(level);
        }
        double feet = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, X, Z);
        StandInOwner owner = new StandInOwner(new Position(OVERWORLD, X + 0.5, feet, Z + 0.5), told);
        MannequinMaker maker = new MannequinMaker(level.getServer(), NAME, "sunny", held);
        presence = new BodyPresence<>(NAME, owner, new LevelGround(level.getServer()), standing -> {
            MannequinBody body = maker.make(standing).orElseThrow();
            made.add(body);
            return Optional.of(body);
        }, said::add, new DoNothingChanges(), self -> new DoNothingDeathReturn());
        presence.arrive(arrival -> arrival.aimOnJoining(JoinRule.Aim.NO_KEPT_PLACE.tries(), Optional.empty()));
        first = presence.body().orElse(null);
        if (first == null) {
            answers.cannotStage("no body was made on arrival");
            return finish(level);
        }
        if (level.getEntity(first.mannequin().getUUID()) != null) {
            answers.cannotStage("the level's lookup found the body in the tick it was made");
            return finish(level);
        }
        read(level, 0);
        return null;
    }

    /** What is true after the scene's tick: the same body, in the world, here; and the first tick the lookup finds it. */
    private void read(ServerLevel level, int sceneTick) {
        MannequinBody body = presence.body().orElse(null);
        if (body != first) {
            notTheSameBody.add("t" + sceneTick);
        }
        if (body == null || !body.isInTheWorld()) {
            notInTheWorld.add("t" + sceneTick);
        }
        Presence now = presence.presence();
        if (now != Presence.HERE) {
            notHere.add("t" + sceneTick + " " + now);
        }
        if (foundAt < 0 && level.getEntity(first.mannequin().getUUID()) == first.mannequin()) {
            foundAt = sceneTick;
        }
    }

    private void judge(ServerLevel level) {
        answers.record(fmt("bodies made over the whole scene: %d (1)", made.size()), made.size() == 1);
        answers.record(fmt("the presence holds the same body at every tick: %s (yes)", everyTick(notTheSameBody)),
                notTheSameBody.isEmpty());
        answers.record(fmt("in the world at every tick from t0: %s (yes)", everyTick(notInTheWorld)),
                notInTheWorld.isEmpty());
        answers.record(fmt("HERE at every tick from t0: %s (yes)", everyTick(notHere)), notHere.isEmpty());
        answers.record(fmt("said over the whole scene: %s (only \"body spawned\", once)", said),
                said.equals(List.of(SPAWNED)));
        answers.record(fmt("told: %s (nothing)", told), told.isEmpty());
        int tagged = taggedInTheChunk(level);
        answers.record(fmt("at t20, mannequins with the companion's tag in the chunk: %d (1)", tagged), tagged == 1);
        answers.note(foundAt < 0 ? "the level's lookup did not find the body by t20"
                : fmt("the level's lookup first found the body at t%d", foundAt));
    }

    private static String everyTick(List<String> exceptions) {
        return exceptions.isEmpty() ? "yes" : "no, " + String.join(", ", exceptions);
    }

    private static int taggedInTheChunk(ServerLevel level) {
        AABB chunk = new AABB(CHUNK_X * 16, level.getMinY(), CHUNK_Z * 16, CHUNK_X * 16 + 16, level.getMaxY() + 1,
                CHUNK_Z * 16 + 16);
        return level.getEntitiesOfClass(Mannequin.class, chunk, mannequin -> mannequin.entityTags().contains(TAG))
                .size();
    }

    private Outcome finish(ServerLevel level) {
        letGo(level);
        return answers.outcome();
    }

    /**
     * Each body made taken out, then the chunk let go. Safe to run twice: a body taken out again changes nothing
     * (mannequin_taken_out_is_gone_and_not_held), and the chunk is let go once.
     */
    private void letGo(ServerLevel level) {
        made.forEach(MannequinBody::takeOutOfTheWorld);
        if (forced) {
            forced = false;
            level.setChunkForced(CHUNK_X, CHUNK_Z, false);
        }
    }

    /** As {@link #letGo}, after a throw; a second throw while letting go is added to the first, not put in its place. */
    private void letGoAfter(Throwable thrown, ServerLevel level) {
        try {
            letGo(level);
        } catch (RuntimeException | Error whileLettingGo) {
            thrown.addSuppressed(whileLettingGo);
        }
    }

    @Override
    public Outcome onTimeout(Arena arena) {
        answers.cannotStage("timed out");
        return finish(arena.level);
    }

    /** The owner as the join reads them: where they stand, facing yaw 0, not sneaking; their chat lines collected. */
    private record StandInOwner(Position position, List<String> lines) implements Owner {
        @Override
        public Facing facing() {
            return new Facing(0.0F, 0.0F);
        }

        @Override
        public boolean isSneaking() {
            return false;
        }

        @Override
        public void tell(String line) {
            lines.add(line);
        }
    }

    private static final class DoNothingChanges implements BodyPresence.BodyChanges<MannequinBody> {
        @Override
        public void bodyMade(MannequinBody body) {
        }

        @Override
        public void remaking(MannequinBody body) {
        }

        @Override
        public void leavingWithItsArea(Standing stood, MannequinBody body) {
        }

        @Override
        public void lettingGo(MannequinBody body) {
        }
    }

    private static final class DoNothingDeathReturn implements BodyPresence.DeathReturn {
        @Override
        public void tick() {
        }

        @Override
        public boolean isUnderway() {
            return false;
        }

        @Override
        public String comeLine() {
            return "";
        }
    }
}
