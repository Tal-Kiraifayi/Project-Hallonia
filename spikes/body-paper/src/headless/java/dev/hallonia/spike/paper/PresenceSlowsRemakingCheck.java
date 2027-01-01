package dev.hallonia.spike.paper;

import static dev.hallonia.spike.paper.Checks.fmt;

import dev.hallonia.spike.core.BodyLife;
import dev.hallonia.spike.core.BodyPresence;
import dev.hallonia.spike.core.BodyState;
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
 * Decision 10: the core's presence slows down, and never stops, remaking a body the platform keeps reading as gone.
 * The same id, scene and expected values as the mod's check of that name, with Paper's own chunk calls.
 *
 * <p>The fault is staged in this check only, never in the product's adapter: a far chunk of its own, not loaded, is
 * loaded to full and held by the check's own plugin ticket; a {@link BodyPresence} on Paper's {@link MannequinMaker}
 * and {@link WorldGround}, with do-nothing body changes and death return and a check-only owner standing in that
 * chunk, arrives on scene tick 0. Its maker is wrapped by this check so that each body it makes answers "not in the
 * world" while the fault is on ({@link ReadAsGone}), and passes every other call through, taking out included. The
 * fault is on for scene ticks 0 to 1,199 and off for 1,200 to 1,800; the presence's {@code tick()} runs once on each
 * scene tick from 1 to 1,800.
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
 * @platform.paper chunk-full-by-scene: the scene's far chunk is loaded to full by World#getChunkAt and held by
 *     World#addPluginChunkTicket, as in BodyMadeAsItsChunkBecomesFullCheck.
 */
final class PresenceSlowsRemakingCheck implements Check {
    private static final String NAME = "Ranger";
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
    private final List<String> answers = new ArrayList<>();
    private final List<String> notes = new ArrayList<>();
    /** Every body the check's maker made, to take out on every way out. */
    private final List<MannequinBody> made = new ArrayList<>();
    /** The scene tick on which each body was made, in order. */
    private final List<Integer> madeOn = new ArrayList<>();
    private final List<String> said = new ArrayList<>();
    private final List<Integer> slowedOn = new ArrayList<>();
    private final List<Integer> staysAgainOn = new ArrayList<>();
    private final List<Integer> toldOn = new ArrayList<>();
    private final List<String> otherLines = new ArrayList<>();
    private int spawned;
    private int losses;
    private StandInOwner owner;
    private BodyPresence<ReadAsGone> presence;
    private int sceneTick;
    private boolean faultOn = true;
    private long heapAtStart;
    private boolean asExpected = true;
    private String notStaged;
    private boolean held;

    static List<Check> all() {
        return List.of(new PresenceSlowsRemakingCheck());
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
            return step(arena.world, tick);
        } catch (RuntimeException | Error thrown) {
            letGoAfter(thrown, arena.world);
            throw thrown;
        }
    }

    private Outcome step(World world, int tick) {
        sceneTick = tick - 1;
        faultOn = sceneTick < FAULT_TICKS;
        if (sceneTick == 0) {
            return arrive(world);
        }
        int saidBefore = said.size();
        int toldBefore = owner.told().size();
        presence.tick();
        read(saidBefore, toldBefore);
        if (made.size() > GUARD) {
            record(fmt("guard: more than %d bodies made, %d by t%d (never)", GUARD, made.size(), sceneTick), false);
            return finish(world);
        }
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
        heapAtStart = usedHeapMegabytes();
        owner = new StandInOwner(new Location(world, X + 0.5, world.getHighestBlockYAt(X, Z) + 1, Z + 0.5, 0.0F, 0.0F));
        Sleep sleep = SleepScene.whereEveryBedIsAllowed(JavaPlugin.getPlugin(SpikePlugin.class).bedMarks(), line -> { });
        CompanionPack pack = new CompanionPack(NAME);
        Appearance appearance = new Appearance(owner, sleep, () -> pack, line -> { });
        MannequinMaker maker = new MannequinMaker(JavaPlugin.getPlugin(SpikePlugin.class).heldBodies(), NAME, appearance);
        presence = new BodyPresence<>(NAME, owner, new WorldGround(), standing -> {
            MannequinBody body = maker.make(standing).orElseThrow();
            made.add(body);
            madeOn.add(sceneTick);
            return Optional.of(new ReadAsGone(body));
        }, said::add, new DoNothingChanges(), self -> new DoNothingDeathReturn());
        presence.arrive(arrival -> arrival.aimOnJoining(JoinRule.Aim.NO_KEPT_PLACE.tries(), Optional.empty()));
        if (presence.body().isEmpty()) {
            notStaged = "no body was made on arrival";
            return finish(world);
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
        for (int i = toldBefore; i < owner.told().size(); i++) {
            toldOn.add(sceneTick);
        }
    }

    private void judge(World world) {
        long inTheFault = madeOn.stream().filter(on -> on < FAULT_TICKS).count();
        List<Integer> afterTheFault = madeOn.stream().filter(on -> on >= FAULT_TICKS).toList();
        record(fmt("bodies made in the fault, t0 to t1199: %d (23)", inTheFault), inTheFault == 23);
        notes.add(fmt("ticks they were made on: %s", madeOn.subList(0, (int) inTheFault)));
        record(fmt("losses, \"%s\": %d (23)", UNLOADED, losses), losses == 23);
        record(fmt("\"%s\": %d (24)", SPAWNED, spawned), spawned == 24);
        record(fmt("slowing notice said: %d (1)", slowedOn.size()), slowedOn.size() == 1);
        boolean staysAfterTheFault = staysAgainOn.size() == 1 && staysAgainOn.getFirst() >= FAULT_TICKS;
        record(fmt("recovery notice said: %d, after the fault ends: %s (1, yes)", staysAgainOn.size(),
                staysAfterTheFault ? "yes" : "no"), staysAfterTheFault);
        record(fmt("other lines said: %s (none)", otherLines), otherLines.isEmpty());
        record(fmt("lines said in all: %d (49)", said.size()), said.size() == 49);
        record(fmt("told: %s (\"%s\", once)", owner.told(), TOO_FAR_AWAY), owner.told().equals(List.of(TOO_FAR_AWAY)));
        record(fmt("bodies made after the fault ends: %d (1)", afterTheFault.size()), afterTheFault.size() == 1);
        ReadAsGone kept = presence.body().orElse(null);
        boolean keptToTheEnd = kept != null && kept.body == made.getLast() && kept.isInTheWorld()
                && presence.presence() == Presence.HERE;
        record(fmt("that body kept to t%d, in the world and here: %s (yes)", TICKS, keptToTheEnd ? "yes" : "no"),
                keptToTheEnd);
        long tagged = Arrays.stream(world.getChunkAt(CHUNK_X, CHUNK_Z).getEntities())
                .filter(Companions::isCompanion).count();
        record(fmt("at t%d, mannequins with the companion's tag in the chunk: %d (1)", TICKS, tagged), tagged == 1);
        notes.add(fmt("slowing notice on %s, recovery notice on %s, told on %s, the body after the fault made on %s",
                ticks(slowedOn), ticks(staysAgainOn), ticks(toldOn), ticks(afterTheFault)));
        notes.add(fmt("most bodies made in one tick: %d", mostInOneTick()));
        notes.add(fmt("heap used: %d MB at t0, %d MB at t%d", heapAtStart, usedHeapMegabytes(), TICKS));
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

    private void record(String what, boolean expected) {
        answers.add(what + (expected ? "" : " (not as expected)"));
        asExpected &= expected;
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

    /** As {@link #letGo}, after a throw; a throw while letting go is added to the first, not put in its place. */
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

    /**
     * One body as Paper's maker made it, for this check only: "not in the world" while the fault is on, as a platform
     * that misreads a live body would answer; every other call passes through to the body, taking out included.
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
