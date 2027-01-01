package dev.hallonia.spike;

import static dev.hallonia.spike.CheckAnswers.fmt;

import dev.hallonia.spike.core.BodyLife;
import dev.hallonia.spike.core.BodyPresence;
import dev.hallonia.spike.core.BodyState;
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
 * Decision 10: the core's presence slows down, and never stops, remaking a body the platform keeps reading as gone.
 * The same id, scene and expected values as the Paper check of that name, with the mod's own chunk calls.
 *
 * <p>The fault is staged in this check only, never in the product's adapter: a far chunk of its own, not loaded, is
 * forced; a {@link BodyPresence} on the mod's {@link MannequinMaker} and {@link LevelGround}, with do-nothing body
 * changes and death return and a check-only owner standing in that chunk, arrives on scene tick 0. Its maker is
 * wrapped by this check so that each body it makes answers "not in the world" while the fault is on
 * ({@link ReadAsGone}), and passes every other call through, taking out included. The fault is on for scene ticks 0
 * to 1,199 and off for 1,200 to 1,800; the presence's {@code tick()} runs once on each scene tick from 1 to 1,800.
 *
 * <p>Judged, each expected value written here: 23 bodies made in the fault (the first body and 22 remade: 16 at once,
 * then after waits of 20, 40, 80, 160, 320 and 400 ticks), 23 losses, the slowing notice once, the recovery notice once
 * after the fault ends, 49 lines in all, "Ranger is too far away" told once and nothing else, one body made after the
 * fault ends and kept to the end, here, and one companion mannequin in the chunk at the end. Noted, not judged: the
 * ticks of the notices and of the line told, the most bodies made in one tick, and the heap used at the start and the
 * end (a heap reading in a shared server moves with the collector and with other checks).
 *
 * <p>A guard ends the scene early, as failed, once more than 100 bodies are made: today's core, which remakes a body
 * on each tick, reaches that by scene tick 100. On every way out, a guard, a timeout and a throw included, each body
 * made is taken out, then the chunk is let go; a throw is then passed on to the runner.
 *
 * @platform.neoforge chunk-full-by-scene: the scene's far chunk is held by ServerLevel#setChunkForced(x, z, true),
 *     which loads it to full before it returns, as in BodyMadeAsItsChunkBecomesFullCheck.
 */
final class PresenceSlowsRemakingCheck implements Check {
    private static final String OVERWORLD = "minecraft:overworld";
    private static final String NAME = "Ranger";
    private static final String TAG = "hallonia_spike_companion";
    private static final String SPAWNED = "body spawned";
    private static final String UNLOADED = BodyPresence.UNLOADED_PREFIX;
    private static final String SLOWED =
            "its body keeps reading as gone where it stands: the next body waits, longer each time, until one stays";
    private static final String STAYS_AGAIN = "its body stays again where it stands: the next loss is remade at once";
    private static final String TOO_FAR_AWAY = "Ranger is too far away";
    /** The fault is on for scene ticks 0 to 1,199. */
    private static final int FAULT_TICKS = 1200;
    /** The scene's last tick, where it is judged. */
    private static final int TICKS = 1800;
    /** More bodies than this end the scene early, as failed. */
    private static final int GUARD = 100;
    /** The middle of a far chunk no other check uses. */
    private static final int X = -200_000 + 8;
    private static final int Z = 56_000 + 8;
    private static final int CHUNK_X = X >> 4;
    private static final int CHUNK_Z = Z >> 4;
    private final HeldBodies held;
    private final CheckAnswers answers = new CheckAnswers();
    /** Every body the check's maker made, to take out on every way out. */
    private final List<MannequinBody> made = new ArrayList<>();
    /** The scene tick on which each body was made, in order. */
    private final List<Integer> madeOn = new ArrayList<>();
    private final List<String> said = new ArrayList<>();
    private final List<String> told = new ArrayList<>();
    private final List<Integer> slowedOn = new ArrayList<>();
    private final List<Integer> staysAgainOn = new ArrayList<>();
    private final List<Integer> toldOn = new ArrayList<>();
    private final List<String> otherLines = new ArrayList<>();
    private int spawned;
    private int losses;
    private BodyPresence<ReadAsGone> presence;
    private int sceneTick;
    private boolean faultOn = true;
    private long heapAtStart;
    private boolean forced;

    PresenceSlowsRemakingCheck(HeldBodies held) {
        this.held = held;
    }

    @Override
    public String id() {
        return "presence_slows_remaking_a_body_read_as_gone";
    }

    @Override
    public String claim() {
        return "A body read as gone with its chunk loaded is remade 16 times at once, then after waits doubling to"
                + " 400 ticks, never stopped; once it reads in the world again one body stays";
    }

    @Override
    public int timeoutTicks() {
        return TICKS + 40;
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
        sceneTick = tick - 1;
        faultOn = sceneTick < FAULT_TICKS;
        if (sceneTick == 0) {
            return arrive(level);
        }
        int saidBefore = said.size();
        int toldBefore = told.size();
        presence.tick();
        read(saidBefore, toldBefore);
        if (made.size() > GUARD) {
            answers.record(fmt("guard: more than %d bodies made, %d by t%d (never)", GUARD, made.size(), sceneTick),
                    false);
            return finish(level);
        }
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
        heapAtStart = usedHeapMegabytes();
        double feet = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, X, Z);
        StandInOwner owner = new StandInOwner(new Position(OVERWORLD, X + 0.5, feet, Z + 0.5), told);
        MannequinMaker maker = new MannequinMaker(level.getServer(), NAME, "sunny", held);
        presence = new BodyPresence<>(NAME, owner, new LevelGround(level.getServer()), standing -> {
            MannequinBody body = maker.make(standing).orElseThrow();
            made.add(body);
            madeOn.add(sceneTick);
            return Optional.of(new ReadAsGone(body));
        }, said::add, new DoNothingChanges(), self -> new DoNothingDeathReturn());
        presence.arrive(arrival -> arrival.aimOnJoining(JoinRule.Aim.NO_KEPT_PLACE.tries(), Optional.empty()));
        if (presence.body().isEmpty()) {
            answers.cannotStage("no body was made on arrival");
            return finish(level);
        }
        read(0, 0);
        return null;
    }

    /** The lines said and told on this scene tick, sorted by kind. */
    private void read(int saidBefore, int toldBefore) {
        for (String line : said.subList(saidBefore, said.size())) {
            if (line.equals(SPAWNED)) {
                spawned++;
            } else if (line.startsWith(UNLOADED)) {
                losses++;
            } else if (line.equals(SLOWED)) {
                slowedOn.add(sceneTick);
            } else if (line.equals(STAYS_AGAIN)) {
                staysAgainOn.add(sceneTick);
            } else {
                otherLines.add("t" + sceneTick + " " + line);
            }
        }
        for (int i = toldBefore; i < told.size(); i++) {
            toldOn.add(sceneTick);
        }
    }

    private void judge(ServerLevel level) {
        long inTheFault = madeOn.stream().filter(on -> on < FAULT_TICKS).count();
        List<Integer> afterTheFault = madeOn.stream().filter(on -> on >= FAULT_TICKS).toList();
        answers.record(fmt("bodies made in the fault, t0 to t1199: %d (23)", inTheFault), inTheFault == 23);
        answers.note(fmt("ticks they were made on: %s", madeOn.subList(0, (int) inTheFault)));
        answers.record(fmt("losses, \"%s\": %d (23)", UNLOADED, losses), losses == 23);
        answers.record(fmt("\"%s\": %d (24)", SPAWNED, spawned), spawned == 24);
        answers.record(fmt("slowing notice said: %d (1)", slowedOn.size()), slowedOn.size() == 1);
        boolean staysAfterTheFault = staysAgainOn.size() == 1 && staysAgainOn.getFirst() >= FAULT_TICKS;
        answers.record(fmt("recovery notice said: %d, after the fault ends: %s (1, yes)", staysAgainOn.size(),
                staysAfterTheFault ? "yes" : "no"), staysAfterTheFault);
        answers.record(fmt("other lines said: %s (none)", otherLines), otherLines.isEmpty());
        answers.record(fmt("lines said in all: %d (49)", said.size()), said.size() == 49);
        answers.record(fmt("told: %s (\"%s\", once)", told, TOO_FAR_AWAY), told.equals(List.of(TOO_FAR_AWAY)));
        answers.record(fmt("bodies made after the fault ends: %d (1)", afterTheFault.size()),
                afterTheFault.size() == 1);
        ReadAsGone kept = presence.body().orElse(null);
        boolean keptToTheEnd = kept != null && kept.body == made.getLast() && kept.isInTheWorld()
                && presence.presence() == Presence.HERE;
        answers.record(fmt("that body kept to t%d, in the world and here: %s (yes)", TICKS,
                keptToTheEnd ? "yes" : "no"), keptToTheEnd);
        int tagged = taggedInTheChunk(level);
        answers.record(fmt("at t%d, mannequins with the companion's tag in the chunk: %d (1)", TICKS, tagged),
                tagged == 1);
        answers.note(fmt("slowing notice on %s, recovery notice on %s, told on %s, the body after the fault made on %s",
                ticks(slowedOn), ticks(staysAgainOn), ticks(toldOn), ticks(afterTheFault)));
        answers.note(fmt("most bodies made in one tick: %d", mostInOneTick()));
        answers.note(fmt("heap used: %d MB at t0, %d MB at t%d", heapAtStart, usedHeapMegabytes(), TICKS));
    }

    private int mostInOneTick() {
        int most = 0;
        int run = 0;
        for (int i = 0; i < madeOn.size(); i++) {
            run = i > 0 && madeOn.get(i).equals(madeOn.get(i - 1)) ? run + 1 : 1;
            most = Math.max(most, run);
        }
        return most;
    }

    private static String ticks(List<Integer> ticks) {
        return ticks.isEmpty() ? "none" : String.join(", ", ticks.stream().map(on -> "t" + on).toList());
    }

    private static long usedHeapMegabytes() {
        Runtime runtime = Runtime.getRuntime();
        return (runtime.totalMemory() - runtime.freeMemory()) / (1024 * 1024);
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

    /** As {@link #letGo}, after a throw; a throw while letting go is added to the first, not put in its place. */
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

    /**
     * One body as the mod's maker made it, for this check only: "not in the world" while the fault is on, as a
     * platform that misreads a live body would answer; every other call passes through to the body, taking out
     * included.
     */
    private final class ReadAsGone implements BodyLife, BodyState {
        private final MannequinBody body;

        ReadAsGone(MannequinBody body) {
            this.body = body;
        }

        @Override
        public boolean isInTheWorld() {
            return !faultOn && body.isInTheWorld();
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
        public void takeOutOfTheWorld() {
            body.takeOutOfTheWorld();
        }

        @Override
        public Standing standing() {
            return body.standing();
        }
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

    private static final class DoNothingChanges implements BodyPresence.BodyChanges<ReadAsGone> {
        @Override
        public void bodyMade(ReadAsGone body) {
        }

        @Override
        public void remaking(ReadAsGone body) {
        }

        @Override
        public void leavingWithItsArea(Standing stood, ReadAsGone body) {
        }

        @Override
        public void lettingGo(ReadAsGone body) {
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
