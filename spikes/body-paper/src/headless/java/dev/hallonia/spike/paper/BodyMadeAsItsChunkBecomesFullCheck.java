package dev.hallonia.spike.paper;

import static dev.hallonia.spike.paper.Checks.fmt;

import dev.hallonia.spike.core.BodyPresence;
import dev.hallonia.spike.core.JoinRule;
import dev.hallonia.spike.core.Presence;
import dev.hallonia.spike.core.Standing;
import dev.hallonia.spike.paper.body.Appearance;
import dev.hallonia.spike.paper.body.Companions;
import dev.hallonia.spike.paper.body.MannequinBody;
import dev.hallonia.spike.paper.body.MannequinMaker;
import dev.hallonia.spike.paper.home.Sleep;
import dev.hallonia.spike.paper.pack.CompanionPack;
import dev.hallonia.spike.paper.world.WorldGround;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * The core's presence keeps a body Paper makes in the tick its chunk becomes full: one body, the same one at every
 * tick, in the world and here from the tick it is made, with only "body spawned" said and nothing told. The same id,
 * scene and expected values as the mod's check of that name, with Paper's own chunk calls. In one tick a far chunk of
 * its own, not loaded, is loaded to full and held by the check's own plugin ticket; a {@link BodyPresence} on Paper's
 * {@link MannequinMaker} and {@link WorldGround}, with do-nothing body changes and death return and a check-only owner
 * standing in that chunk, arrives; then its {@code tick()} runs once on each of the next 20 ticks. The maker is
 * wrapped by this check only to count the bodies made. Whether the body is valid in the tick it is made is noted, not
 * judged. Every expected value is written here. On every way out, a timeout and a throw included, each body made is
 * taken out, then the chunk is let go; a throw is then passed on to the runner, which records that the check threw.
 *
 * @platform.paper chunk-full-by-scene: World#getChunkAt(x, z) loads the chunk to full before it returns, and
 *     World#addPluginChunkTicket holds it. A body added there is tracked, and Entity#isValid true, from that tick:
 *     Entity.valid is set in ServerLevel.EntityCallbacks#onTrackingStart, which Moonrise's EntityLookup#addEntity calls
 *     at once when the chunk's entities are already accessible, and NewChunkHolder#handleFullStatusChange makes them
 *     accessible before it completes the full load the synchronous load waits for. Read in Paper's source; Tested
 *     headless (presence_keeps_a_body_made_as_its_chunk_becomes_full).
 */
final class BodyMadeAsItsChunkBecomesFullCheck implements Check {
    private static final String NAME = "Ranger";
    private static final String SPAWNED = "body spawned";
    private static final int TICKS = 20;
    /** The middle of a far chunk no other check uses. */
    private static final int X = -200_000 + 8;
    private static final int Z = 16_000 + 8;
    private static final int CHUNK_X = X >> 4;
    private static final int CHUNK_Z = Z >> 4;
    private final List<String> answers = new ArrayList<>();
    private final List<String> notes = new ArrayList<>();
    private final List<MannequinBody> made = new ArrayList<>();
    private final List<String> said = new ArrayList<>();
    private final List<String> notTheSameBody = new ArrayList<>();
    private final List<String> notInTheWorld = new ArrayList<>();
    private final List<String> notHere = new ArrayList<>();
    private StandInOwner owner;
    private BodyPresence<MannequinBody> presence;
    private MannequinBody first;
    private boolean asExpected = true;
    private String notStaged;
    private boolean held;

    static List<Check> all() {
        return List.of(new BodyMadeAsItsChunkBecomesFullCheck());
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
            return step(arena.world, tick);
        } catch (RuntimeException | Error thrown) {
            letGoAfter(thrown, arena.world);
            throw thrown;
        }
    }

    private Outcome step(World world, int tick) {
        int sceneTick = tick - 1;
        if (sceneTick == 0) {
            return arrive(world);
        }
        presence.tick();
        read(sceneTick);
        if (sceneTick < TICKS) {
            return null;
        }
        judge(world);
        return finish(world);
    }

    private Outcome arrive(World world) {
        if (world.isChunkLoaded(CHUNK_X, CHUNK_Z)) {
            notStaged = "the far chunk is full before the scene loads it";
            return finish(world);
        }
        world.getChunkAt(CHUNK_X, CHUNK_Z);
        world.addPluginChunkTicket(CHUNK_X, CHUNK_Z, JavaPlugin.getPlugin(SpikePlugin.class));
        held = true;
        if (!world.isChunkLoaded(CHUNK_X, CHUNK_Z)) {
            notStaged = "the far chunk is not full after it was loaded";
            return finish(world);
        }
        owner = new StandInOwner(new Location(world, X + 0.5, world.getHighestBlockYAt(X, Z) + 1, Z + 0.5, 0.0F, 0.0F));
        Sleep sleep = SleepScene.whereEveryBedIsAllowed(JavaPlugin.getPlugin(SpikePlugin.class).bedMarks(), line -> { });
        CompanionPack pack = new CompanionPack(NAME);
        Appearance appearance = new Appearance(owner, sleep, () -> pack, line -> { });
        MannequinMaker maker = new MannequinMaker(JavaPlugin.getPlugin(SpikePlugin.class).heldBodies(), NAME, appearance);
        presence = new BodyPresence<>(NAME, owner, new WorldGround(), standing -> {
            MannequinBody body = maker.make(standing).orElseThrow();
            made.add(body);
            return Optional.of(body);
        }, said::add, new DoNothingChanges(), self -> new DoNothingDeathReturn());
        presence.arrive(arrival -> arrival.aimOnJoining(JoinRule.Aim.NO_KEPT_PLACE.tries(), Optional.empty()));
        first = presence.body().orElse(null);
        if (first == null) {
            notStaged = "no body was made on arrival";
            return finish(world);
        }
        notes.add(fmt("valid in the tick it was made: %s", first.mannequin().isValid() ? "yes" : "no"));
        read(0);
        return null;
    }

    /** What is true after the scene's tick: the same body, in the world, here. */
    private void read(int sceneTick) {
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
    }

    private void judge(World world) {
        record(fmt("bodies made over the whole scene: %d (1)", made.size()), made.size() == 1);
        record(fmt("the presence holds the same body at every tick: %s (yes)", everyTick(notTheSameBody)),
                notTheSameBody.isEmpty());
        record(fmt("in the world at every tick from t0: %s (yes)", everyTick(notInTheWorld)), notInTheWorld.isEmpty());
        record(fmt("HERE at every tick from t0: %s (yes)", everyTick(notHere)), notHere.isEmpty());
        record(fmt("said over the whole scene: %s (only \"body spawned\", once)", said), said.equals(List.of(SPAWNED)));
        record(fmt("told: %s (nothing)", owner.told()), owner.told().isEmpty());
        long tagged = Arrays.stream(world.getChunkAt(CHUNK_X, CHUNK_Z).getEntities())
                .filter(Companions::isCompanion).count();
        record(fmt("at t20, mannequins with the companion's tag in the chunk: %d (1)", tagged), tagged == 1);
    }

    private void record(String what, boolean expected) {
        answers.add(what + (expected ? "" : " (not as expected)"));
        asExpected &= expected;
    }

    private static String everyTick(List<String> exceptions) {
        return exceptions.isEmpty() ? "yes" : "no, " + String.join(", ", exceptions);
    }

    private Outcome finish(World world) {
        letGo(world);
        List<String> parts = new ArrayList<>(answers);
        if (!notes.isEmpty()) {
            parts.add("noted, not judged: " + String.join("; ", notes));
        }
        if (notStaged != null) {
            parts.add("cannot stage: " + notStaged);
        }
        String detail = String.join("; ", parts);
        return asExpected && notStaged == null ? Outcome.pass(detail) : Outcome.fail(detail);
    }

    /** Each body made taken out, then the chunk let go. Safe to run twice: a body taken out again changes nothing. */
    private void letGo(World world) {
        made.forEach(MannequinBody::takeOutOfTheWorld);
        if (held) {
            held = false;
            world.removePluginChunkTicket(CHUNK_X, CHUNK_Z, JavaPlugin.getPlugin(SpikePlugin.class));
        }
    }

    /** As {@link #letGo}, after a throw; a second throw while letting go is added to the first, not put in its place. */
    private void letGoAfter(Throwable thrown, World world) {
        try {
            letGo(world);
        } catch (RuntimeException | Error whileLettingGo) {
            thrown.addSuppressed(whileLettingGo);
        }
    }

    @Override
    public Outcome onTimeout(Arena arena) {
        notStaged = "timed out";
        return finish(arena.world);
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
