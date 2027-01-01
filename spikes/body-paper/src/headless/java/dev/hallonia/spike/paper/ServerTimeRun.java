package dev.hallonia.spike.paper;

import com.destroystokyo.paper.event.server.ServerTickEndEvent;
import com.destroystokyo.paper.event.server.ServerTickStartEvent;
import dev.hallonia.spike.core.BedMarks;
import dev.hallonia.spike.core.CompanionEvents;
import dev.hallonia.spike.core.HeldBodies;
import dev.hallonia.spike.paper.world.FollowSteering;
import java.io.IOException;
import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.bukkit.Bukkit;
import org.bukkit.Difficulty;
import org.bukkit.GameRules;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Mannequin;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;

/**
 * Step 1 of the server-time measurement (design of pull request #429, section 5): companions at rest, on Paper. One job
 * is one start of the server; {@code -PserverTime=<job>} asks for it. It measures and writes {@code server-time.tsv};
 * the judging is {@code spikes/server_time.py}'s. A slow time never fails the run. The AI loop is not started.
 *
 * <p>The run goes in this order: the world; the warm-up (6,000 ticks spread evenly over the eight pairs of count and
 * side); the clock test (200 ticks, every other one with our task waiting 5 ms); then, for each count in the job's
 * rotation, four blocks of 600 ticks, each after 100 ticks to settle. Nothing is written to a file inside the timed
 * work: what a block measured is held in memory and written while the next block settles.
 *
 * <p>No bed is looked for: the world stands at noon with its time stopped, and a companion looks for a bed only while
 * its owner sleeps, which a {@link StandInOwner} never does ({@code Sleep#tick} is reached only then).
 */
final class ServerTimeRun implements Listener {
    static final String JOB_PROPERTY = "hallonia.spike.serverTime";
    /** Asks for step 2: the scenes of {@link ServerTimeScene}, not the counts of step 1. */
    static final String SCENES_PROPERTY = "hallonia.spike.serverTimeScenes";
    /** With the scenes: one block of each side for each scene, to see that they are what they claim; no verdict. */
    static final String REHEARSAL_PROPERTY = "hallonia.spike.serverTimeRehearsal";
    /**
     * Step 3 (issue #177, S0.5.4): 200 zombies near one companion for 5 minutes, with the hunting rule and without it.
     * It is a scene run like step 2's, with its own scene, plan and file; {@code REHEARSAL_PROPERTY} makes it short.
     */
    static final String MOBS_PROPERTY = "hallonia.spike.serverTimeMobs";
    private static final Path RESULTS_MOBS = Path.of("server-time-mobs.tsv");
    private static final Path RESULTS_STEP_1 = Path.of("server-time.tsv");
    private static final Path RESULTS_STEP_2 = Path.of("server-time-scenes.tsv");
    private static final int REHEARSAL_WARM_UP_TICKS = 800;
    /** Step 3: one warm-up block for each side, in ticks, and the 5 minutes of a block (design: section 5c). */
    private static final int MOBS_WARM_UP_TICKS = 1200;
    private static final int MOBS_BLOCK_TICKS = 6000;
    private static final int MOBS_REHEARSAL_TICKS = 600;
    private static final int[] COUNTS = {1, 25, 50, 100};
    private static final int GROUP = 25;
    private static final int ARENAS = 4;
    private static final int NOON = 6000;
    private static final int SETTLE_TICKS = 100;
    private static final int BLOCK_TICKS = 600;
    private static final int WARM_UP_TICKS = 6000;
    private static final int CLOCK_TICKS = 200;
    private static final long CLOCK_WAIT_NANOS = 5_000_000L;
    /** The wait really made, less the idle ticks' own time: 4.9 to 5.5 ms (a hair under 5.0 is sound). */
    private static final double WAIT_LOW_MS = 4.9;
    private static final double WAIT_HIGH_MS = 5.5;
    private static final int GIVE_UP_TICKS = 1200;
    /** The tick of a segment at which the one before it is written: all its end events have come by then. */
    private static final int FLUSH_AT = 50;
    private static final int DRAIN_TICKS = 3;
    private static final String[] ODD_JOB = {"with", "without", "without", "with"};
    private static final String[] EVEN_JOB = {"without", "with", "with", "without"};

    private final Logger logger;
    private final World world;
    private final HeldBodies held;
    private final BedMarks beds;
    private final String commit;
    private final int job;
    private final boolean scenes;
    private final boolean rehearsal;
    private final boolean mobs;
    private final Path results;
    private ServerTimeScene scene;
    /** Time spent counting blows, by the server's tick number, until the block is written. */
    private final Map<Integer, Long> damageTimes = new HashMap<>();
    /** All of it, running: what a blow inside the companions' own tick cost is taken out of that tick's own time. */
    private long damageNanosTotal;
    private boolean wide;
    private final List<Arena> arenas = new ArrayList<>();
    /** Whole tick, in ms, by the server's own tick number, from the end event. */
    private final Map<Integer, Double> wholeTicks = new HashMap<>();
    private final List<GarbageCollectorMXBean> collectors = ManagementFactory.getGarbageCollectorMXBeans();
    private final List<Segment> plan = new ArrayList<>();
    private final List<Member> members = new ArrayList<>();
    private int segmentIndex;
    private int age;
    private Runnable pending;
    private boolean finished;
    /** Set by any write that failed: the file is then not whole, and it must not say "done true". */
    private boolean writeFailed;
    private boolean arenasReady;
    private int giveUp;
    private boolean draining;
    /** The number of the tick the server is in, from its own start event (the counter the end event carries). */
    private int serverTickNumber;
    private final List<String> blockFaults = new ArrayList<>();

    ServerTimeRun(Logger logger, World world, HeldBodies held, BedMarks beds, String commit, int job, boolean scenes,
                  boolean rehearsal, boolean mobs) {
        this.logger = logger;
        this.world = world;
        this.held = held;
        this.beds = beds;
        this.commit = commit;
        this.job = job;
        this.mobs = mobs;
        this.scenes = scenes || mobs;
        this.rehearsal = this.scenes && rehearsal;
        this.results = mobs ? RESULTS_MOBS : scenes ? RESULTS_STEP_2 : RESULTS_STEP_1;
        makePlan();
    }

    // ---- the plan ----

    private enum Kind { CLOCK, WARM_UP, BLOCK }

    /** One stretch of ticks with one count and one side. {@code settle} ticks come first and are not measured. */
    private record Segment(Kind kind, int count, boolean with, int block, int settle, int measured,
                           ServerTimeScene scene) {
    }

    /** Job 1 starts at 1 companion, job 2 at 25, and so on: each job one count further on. */
    private int[] countsInOrder() {
        int[] rotated = new int[COUNTS.length];
        for (int i = 0; i < COUNTS.length; i++) {
            rotated[i] = COUNTS[(job - 1 + i) % COUNTS.length];
        }
        return rotated;
    }

    private String[] sides() {
        return withFirst() ? ODD_JOB : EVEN_JOB;
    }

    /**
     * With, without, without, with: odd jobs, and even jobs the reverse, but jobs 5 to 8 the other way round. Jobs 1 to
     * 4 give the count 25 the positions 2, 1, 4, 3 and jobs 5 to 12 repeat them, so with the plain parity a position
     * and an order would always go together; now each position has both orders and each order six jobs
     * ({@code abba} in spikes/server_time.py is the same rule).
     */
    private boolean withFirst() {
        return (job % 2 == 1) != (job >= 5 && job <= 8);
    }

    private void makePlan() {
        if (mobs) {
            makeMobsPlan();
            return;
        }
        if (scenes) {
            makeScenePlan();
            return;
        }
        int perPair = WARM_UP_TICKS / (COUNTS.length * 2);
        for (int count : countsInOrder()) {
            plan.add(new Segment(Kind.WARM_UP, count, true, 0, 0, perPair, null));
            plan.add(new Segment(Kind.WARM_UP, count, false, 0, 0, perPair, null));
        }
        // After the warm-up, so the server is not still warming up; ticks that wait and ticks that do not alternate.
        plan.add(new Segment(Kind.CLOCK, GROUP, true, 0, 0, CLOCK_TICKS, null));
        for (int count : countsInOrder()) {
            String[] sides = sides();
            for (int block = 1; block <= sides.length; block++) {
                plan.add(new Segment(Kind.BLOCK, count, sides[block - 1].equals("with"), block, SETTLE_TICKS,
                        BLOCK_TICKS, null));
            }
        }
    }

    /**
     * Step 3: the same warm-up in every job (one block of each side, rule first), the clock test, then four blocks of
     * 6,000 ticks (5 minutes), each after its settling ticks: with the rule, without, without, with in the jobs that
     * run "with" first, and the reverse in the others (the order of step 1, {@link #sides()}, where "with" is "rule").
     * A rehearsal has one block of each side of 600 ticks and a short warm-up, and no verdict.
     */
    private void makeMobsPlan() {
        int warmUp = rehearsal ? REHEARSAL_WARM_UP_TICKS / 2 : MOBS_WARM_UP_TICKS;
        int measured = rehearsal ? MOBS_REHEARSAL_TICKS : MOBS_BLOCK_TICKS;
        plan.add(new Segment(Kind.WARM_UP, 1, true, 0, 0, warmUp, ServerTimeScene.mobs(true, measured)));
        plan.add(new Segment(Kind.WARM_UP, 1, false, 0, 0, warmUp, ServerTimeScene.mobs(false, measured)));
        plan.add(new Segment(Kind.CLOCK, GROUP, true, 0, 0, CLOCK_TICKS, ServerTimeScene.named("rest")));
        String[] sides = rehearsal ? new String[] {"with", "without"} : sides();
        for (int block = 1; block <= sides.length; block++) {
            boolean rule = sides[block - 1].equals("with");
            ServerTimeScene made = ServerTimeScene.mobs(rule, measured);
            plan.add(new Segment(Kind.BLOCK, 1, rule, block, made.settleTicks(), made.measuredTicks(), made));
        }
    }

    /** The scenes in this job's order: each job starts one scene further on (the same rotation as the counts). */
    private String[] scenesInOrder() {
        String[] rotated = new String[ServerTimeScene.NAMES.length];
        for (int i = 0; i < rotated.length; i++) {
            rotated[i] = ServerTimeScene.NAMES[(job - 1 + i) % rotated.length];
        }
        return rotated;
    }

    /**
     * Step 2: the warm-up through every scene and both sides (750 ticks each, 6,000 in all), the clock test, then four
     * blocks of 1,200 ticks for each scene, each after its settling ticks. A rehearsal has one block of each side for
     * each scene (with, then without) and a short warm-up, and no verdict.
     */
    private void makeScenePlan() {
        String[] names = scenesInOrder();
        int perPair = rehearsal ? REHEARSAL_WARM_UP_TICKS / (names.length * 2) : WARM_UP_TICKS / (names.length * 2);
        for (String name : names) {
            plan.add(new Segment(Kind.WARM_UP, GROUP, true, 0, 0, perPair, ServerTimeScene.named(name)));
            plan.add(new Segment(Kind.WARM_UP, GROUP, false, 0, 0, perPair, ServerTimeScene.named(name)));
        }
        plan.add(new Segment(Kind.CLOCK, GROUP, true, 0, 0, CLOCK_TICKS, ServerTimeScene.named("rest")));
        String[] sides = rehearsal ? new String[] {"with", "without"} : sides();
        for (String name : names) {
            for (int block = 1; block <= sides.length; block++) {
                ServerTimeScene made = ServerTimeScene.named(name);
                plan.add(new Segment(Kind.BLOCK, GROUP, sides[block - 1].equals("with"), block, made.settleTicks(),
                        ServerTimeScene.MEASURED, made));
            }
        }
    }

    // ---- the server's tick ----

    /**
     * Fired at the start of {@code MinecraftServer#tickServer}, before the scheduler's tasks, with the number the end
     * event of the same tick carries (Paper's MinecraftServer patch: both read {@code tickCount}). Our task reads
     * it here and not from {@code Bukkit#getCurrentTick}, which is another counter
     * ({@code MinecraftServer.currentTick}, raised once in the main loop before each
     * tick): equal in practice, not by construction.
     *
     * @platform.paper tick-number: ServerTickStartEvent#getTickNumber, which carries the number that the same tick's
     *     ServerTickEndEvent carries (first tick = 1); the scheduler's tasks run after it, so a task reads it here.
     * @platform.neoforge tick-number: MinecraftServer#getTickCount() is the server's own counter; the listener for
     *     ServerTickEvent.Pre reads it. Not built.
     */
    @EventHandler
    public void onTickStart(ServerTickStartEvent event) {
        serverTickNumber = event.getTickNumber();
    }

    /**
     * The whole server tick, which holds our companions' ticks in sum and does not say whose they are.
     *
     * @platform.paper whole-tick-clock: ServerTickEndEvent#getTickDuration, in ms, matched to our task's tick by the
     *     tick's number. That the scheduler's tasks lie inside it is a Hypothesis the clock test shows before any block
     *     is measured (Tested, run 52054883069: a wait of 5 ms made the whole tick longer by 4.99 to 5.03 ms).
     * @platform.neoforge whole-tick-clock: Not built. The server writes its own tick time before
     *     ServerTickEvent.Post (MinecraftServer#tickServer, read), and the mod's companions tick in that event, so its
     *     figure would leave them out: the clock has to run from ServerTickEvent.Pre to the last listener of Post.
     */
    @EventHandler
    public void onTickEnd(ServerTickEndEvent event) {
        wholeTicks.put(event.getTickNumber(), event.getTickDuration());
    }

    /** The blows of the scene "Fighting", counted for each pair; MONITOR; the scene decides what a cancelled one counts as. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onDamage(EntityDamageByEntityEvent event) {
        if (scene != null) {
            // The events come in the entity phase of the server's tick, after our task: the time is booked to the tick
            // it happened in (the number the start event gave), written as a column of its own, "damage_ns".
            long from = System.nanoTime();
            scene.onDamage(event, serverTickNumber);
            long spent = System.nanoTime() - from;
            damageNanosTotal += spent;
            damageTimes.merge(serverTickNumber, spent, Long::sum);
        }
    }

    /** Called by the scheduler task, once a tick. */
    void tick() {
        if (finished) {
            return;
        }
        try {
            step();
        } catch (RuntimeException thrown) {
            logger.log(Level.SEVERE, "server time run failed", thrown);
            note("# fault\tsetup\t" + thrown);
            finish(false);
        }
    }

    private void step() {
        if (!arenasReady) {
            prepareArenas();
            return;
        }
        if (draining) {
            drain();
            return;
        }
        Segment segment = plan.get(segmentIndex);
        if (age == 0) {
            removeMembers();
            begin(segment);
        }
        age++;
        if (age == FLUSH_AT && pending != null) {
            Runnable flush = pending;
            pending = null;
            flush.run();
            if (finished) {
                return;
            }
        }
        if (age <= segment.settle()) {
            if (scene != null) {
                scene.before(age);
            }
            tickAll(segment);
            if (scene != null) {
                scene.after(age);
            }
            if (age == segment.settle()) {
                startMeasuring();
            }
            return;
        }
        measure(segment);
        if (age == segment.settle() + segment.measured()) {
            end(segment);
        }
    }

    // ---- world and arenas ----

    private void prepareArenas() {
        if (arenas.isEmpty()) {
            world.setDifficulty(Difficulty.NORMAL);
            world.setGameRule(GameRules.ADVANCE_WEATHER, false);
            world.setGameRule(GameRules.ADVANCE_TIME, false);
            world.setGameRule(GameRules.SPAWN_MOBS, false);
            world.setStorm(false);
            world.setThundering(false);
            world.setTime(NOON);
            for (int i = 0; i < (scenes ? 1 : ARENAS); i++) {
                Arena arena = new Arena(world, i, held, beds);
                arena.forceChunks(true);
                arena.build();
                arenas.add(arena);
            }
            startFile();
        }
        giveUp++;
        if (arenas.stream().allMatch(Arena::isTicking)) {
            arenasReady = true;
        } else if (giveUp > GIVE_UP_TICKS) {
            note("# fault\tworld\tthe arenas were not ticking after " + GIVE_UP_TICKS + " ticks");
            finish(false);
        }
    }

    // ---- bodies ----

    /** A companion with its stand-in owner, its body, and what was counted of it since the block began. */
    private static final class Member {
        final DemoCompanion companion;
        final Arena arena;
        final int cell;
        int said;
        UUID bodyId;
        int ticksLived;
        int searchesAtStart;
        int searchesBefore;

        Member(DemoCompanion companion, Arena arena, int cell) {
            this.companion = companion;
            this.arena = arena;
            this.cell = cell;
        }
    }

    /** The 5 by 5 cells round the owner's, nearest 2.83 blocks away; one companion alone takes the owner's own. */
    private static int[] cellOffsets(int cell, int count) {
        int at = count == 1 ? 12 : cell;
        return new int[] {at % 5 - 2, at / 5 - 2};
    }

    private void begin(Segment segment) {
        blockFaults.clear();
        members.clear();
        if (scenes) {
            beginScene(segment);
            return;
        }
        int groups = Math.max(1, segment.count() / GROUP);
        int inGroup = Math.min(GROUP, segment.count());
        for (int g = 0; g < groups; g++) {
            Arena arena = arenas.get(g);
            StandInOwner owner = new StandInOwner(arena.at(0, 0, Arena.FACING_PLUS_X));
            for (int c = 0; c < inGroup; c++) {
                members.add(makeMember(arena, owner, c, segment));
            }
        }
        verifyCells(segment);
    }

    /** One group of 25 in arena 0, in the scene's own place; the scene builds its blocks and its mobs anew. */
    private void beginScene(Segment segment) {
        scene = segment.scene();
        Arena arena = arenas.get(0);
        scene.build(arena, wide);
        wide = scene.wide();
        StandInOwner owner = scene.makeOwner(arena);
        for (int c = 0; c < scene.groupSize(); c++) {
            members.add(makeMember(arena, owner, c, segment));
        }
        verifyCells(segment);
        List<DemoCompanion> made = new ArrayList<>();
        for (Member member : members) {
            made.add(member.companion);
        }
        scene.populate(made);
        for (String fault : scene.faults()) {
            blockFaults.add(kind(segment) + "\t" + fault);
        }
    }

    /** The kind of a block's fault line: which block of which count (step 1) or scene (step 2), as the judge reads it. */
    private String kind(Segment segment) {
        return scenes ? "scene " + segment.scene().name() + " " + segment.block()
                : "body " + segment.count() + " " + segment.block();
    }

    /** Where a companion starts, as offsets from the arena's middle. */
    private double[] startOf(Segment segment, int cell) {
        if (segment.scene() != null) {
            return segment.scene().cell(cell);
        }
        int[] offset = cellOffsets(cell, segment.count());
        return new double[] {offset[0], offset[1]};
    }

    private Member makeMember(Arena arena, StandInOwner owner, int cell, Segment segment) {
        Member[] holder = new Member[1];
        DemoCompanion companion = ScriptedCompanionCheck.makeCompanion(owner, line -> {
            if (holder[0] != null) {
                holder[0].said++;
            }
        }, CompanionEvents.TABLE);
        Member member = new Member(companion, arena, cell);
        holder[0] = member;
        Mannequin body = companion.body();
        double[] offset = startOf(segment, cell);
        boolean put = body != null && companion.steering() != null
                && companion.steering().putAt(arena.at(offset[0], offset[1], Arena.FACING_PLUS_X));
        if (!put) {
            blockFaults.add(kind(segment) + "\tputAt did not succeed");
        } else {
            member.bodyId = body.getUniqueId();
            member.ticksLived = body.getTicksLived();
        }
        return member;
    }

    /** Each body stands in its own intended cell: all different in an arena, none more than 2 cells from the owner. */
    private void verifyCells(Segment segment) {
        Map<Arena, Set<String>> seen = new HashMap<>();
        for (Member member : members) {
            Mannequin body = member.companion.body();
            if (body == null) {
                continue;
            }
            double[] offset = startOf(segment, member.cell);
            Location expected = member.arena.at(offset[0], offset[1], 0.0F);
            Location actual = body.getLocation();
            boolean inCell = actual.getBlockX() == expected.getBlockX() && actual.getBlockZ() == expected.getBlockZ();
            String key = actual.getBlockX() + "," + actual.getBlockZ();
            if (!inCell || !seen.computeIfAbsent(member.arena, a -> new HashSet<>()).add(key)) {
                blockFaults.add(kind(segment) + "\tnot in its intended cell: "
                        + key + " for cell " + member.cell);
            }
        }
    }

    /** One tick of each while settling, on the side "with"; one that throws marks the block, as in a measured tick. */
    private void tickAll(Segment segment) {
        if (companionsTick(segment)) {
            for (Member member : members) {
                try {
                    member.companion.tick();
                } catch (RuntimeException thrown) {
                    blockFaults.add(kind(segment) + "\ttick threw while settling "
                            + thrown);
                }
            }
        }
    }

    /**
     * Steps 1 and 2 tick the companions on the side "with" only. In step 3 the companion ticks on both sides: what
     * differs is the hunting rule of the mobs, and "with" there means "with the rule".
     */
    private boolean companionsTick(Segment segment) {
        return mobs || segment.with();
    }

    /** How the file names a side: "with" and "without", or in step 3 "rule" and "norule". */
    private String sideName(boolean with) {
        if (mobs) {
            return with ? "rule" : "norule";
        }
        return with ? "with" : "without";
    }

    private void startMeasuring() {
        if (scene != null) {
            scene.measuring(age);
        }
        for (Member member : members) {
            member.said = 0;
            DemoCompanion companion = member.companion;
            member.searchesAtStart = companion.steering() == null ? 0 : companion.steering().searches();
            member.searchesBefore = member.searchesAtStart;
            Mannequin body = companion.body();
            member.ticksLived = body == null ? 0 : body.getTicksLived();
        }
    }

    // ---- measuring ----

    /** One row of a block, held in memory. */
    private record Tick(int serverTick, int tick, long ownNanos, int aged, int opponent, int walking, int searched,
                        int searching, int said, long gcMillis, int[] extras, long observingNanos) {
    }

    private final List<Tick> ticks = new ArrayList<>();

    private void measure(Segment segment) {
        int serverTick = serverTickNumber;
        long observing = 0;
        if (scene != null) {
            // Blows are counted by the server's tick number: the range is that of the first and last measured tick.
            if (age == segment.settle() + 1) {
                scene.measuredFrom(serverTick);
            }
            if (age == segment.settle() + segment.measured()) {
                scene.measuredTo(serverTick);
            }
            long from = System.nanoTime();
            scene.before(age);
            observing += System.nanoTime() - from;
        }
        long damageBefore = damageNanosTotal;
        long start = System.nanoTime();
        if (segment.kind() == Kind.CLOCK) {
            if (waitsInTick(age)) {
                waitFiveMillis();
            }
        } else if (companionsTick(segment)) {
            for (Member member : members) {
                try {
                    member.companion.tick();
                } catch (RuntimeException thrown) {
                    blockFaults.add(kind(segment) + "\ttick threw " + thrown);
                }
            }
        }
        // A blow struck inside companion.tick() has its handler's time in damage_ns; it is not also in own_ns.
        long own = Math.max(0L, System.nanoTime() - start - (damageNanosTotal - damageBefore));
        // What the scene does besides the companions' ticks (the owner's moves, healing, counting blows, reading the
        // searches) runs inside the whole tick and is charged to it, on the side "with" more than on "without": it is
        // timed on its own, shown by the judge, and not taken off.
        int[] extras = new int[0];
        if (scene != null) {
            long from = System.nanoTime();
            scene.after(age);
            extras = scene.extras();
            observing += System.nanoTime() - from;
        }
        if (segment.kind() == Kind.WARM_UP) {
            return;
        }
        ticks.add(sample(serverTick, age - segment.settle(), own, extras, observing));
    }

    private static void waitFiveMillis() {
        long until = System.nanoTime() + CLOCK_WAIT_NANOS;
        while (System.nanoTime() < until) {
            Thread.onSpinWait();
        }
    }

    /** The same notes on both sides: bodies that grew one tick older (the ones the block began with), and the rest. */
    private Tick sample(int serverTick, int tick, long ownNanos, int[] extras, long observingNanos) {
        long sampleStart = System.nanoTime();
        int aged = 0;
        int opponent = 0;
        int walking = 0;
        int searched = 0;
        int searching = 0;
        int said = 0;
        for (Member member : members) {
            Mannequin body = member.companion.body();
            if (body != null && body.getUniqueId().equals(member.bodyId) && body.getTicksLived() > member.ticksLived) {
                aged++;
            }
            if (body != null) {
                member.ticksLived = body.getTicksLived();
            }
            if (member.companion.opponent() != null) {
                opponent++;
            }
            FollowSteering steering = member.companion.steering();
            if (steering != null) {
                if (steering.isWalking()) {
                    walking++;
                }
                int searches = steering.searches();
                if (searches > member.searchesAtStart) {
                    searched++;
                }
                if (searches > member.searchesBefore) {
                    searching++;
                }
                member.searchesBefore = searches;
            }
            said += member.said;
        }
        long gc = 0;
        for (GarbageCollectorMXBean collector : collectors) {
            gc += Math.max(0, collector.getCollectionTime());
        }
        return new Tick(serverTick, tick, ownNanos, aged, opponent, walking, searched, searching, said, gc, extras,
                observingNanos + (System.nanoTime() - sampleStart));
    }

    // ---- the end of a segment ----

    private void end(Segment segment) {
        List<Tick> measured = new ArrayList<>(ticks);
        ticks.clear();
        List<String> faults = new ArrayList<>(blockFaults);
        int count = segment.count();
        if (world.getTime() != NOON) {
            faults.add(kind(segment) + "\tthe time of day moved: " + world.getTime());
        }
        // The companions stay until the next segment begins: taking them away is not in a measured tick.
        if (segment.kind() == Kind.CLOCK) {
            pending = () -> judgeClock(measured);
        } else if (segment.kind() == Kind.BLOCK) {
            String side = sideName(segment.with());
            int block = segment.block();
            String label = scenes ? segment.scene().name() : String.valueOf(count);
            ServerTimeScene ended = scenes ? segment.scene() : null;
            // The notes are taken when the block is written, not now: the last measured tick's blows come after our task.
            pending = () -> writeBlock(label, block, side, measured, faults, ended == null ? List.of() : ended.notes(block));
        }
        segmentIndex++;
        age = 0;
        if (segmentIndex == plan.size()) {
            draining = true;
            age = 0;
        }
    }


    /** Takes the last segment's companions away, outside every measured tick (which is at the next segment's start). */
    private void removeMembers() {
        for (Member member : members) {
            member.companion.remove();
        }
        members.clear();
        if (scenes && !arenas.isEmpty()) {
            arenas.get(0).cleanup();
        }
    }

    private void drain() {
        if (age == 0) {
            removeMembers();
        }
        age++;
        if (age < DRAIN_TICKS) {
            return;
        }
        if (pending != null) {
            Runnable flush = pending;
            pending = null;
            flush.run();
        }
        if (!finished) {
            finish(true);
        }
    }

    // ---- the file ----

    private double median(List<Tick> run, boolean ownTime) {
        List<Double> values = new ArrayList<>();
        for (Tick tick : run) {
            Double whole = wholeTicks.get(tick.serverTick());
            if (ownTime) {
                values.add(tick.ownNanos() / 1e6);
            } else if (whole != null) {
                values.add(whole);
            }
        }
        if (values.isEmpty()) {
            return Double.NaN;
        }
        Collections.sort(values);
        int middle = values.size() / 2;
        return values.size() % 2 == 1 ? values.get(middle) : (values.get(middle - 1) + values.get(middle)) / 2;
    }

    /** Every other tick of the clock test waits, the odd ones, so that a drift in the server hits both kinds alike. */
    private static boolean waitsInTick(int tickOfTheTest) {
        return tickOfTheTest % 2 == 1;
    }

    /**
     * The clock test: the whole tick must be longer by what the task waited. The wait is timed with the same clock
     * (the own time of a waiting tick less that of one that does not), because a busy wait can overshoot 5 ms and the
     * test is about whether the whole tick holds what our task takes, not about the wait. So the difference of the
     * whole ticks is judged against the wait really made, within 0.5 ms; and the wait itself must be 4.9 to 5.5 ms (not
     * 5.0: the own time of an idle tick, about a microsecond, is subtracted from it, so a wait of 5 ms can come out a
     * hair under).
     * Raw ticks are written whether it passes or not, with the difference of each half of the 200 ticks.
     */
    private void judgeClock(List<Tick> run) {
        List<Tick> waits = new ArrayList<>();
        List<Tick> pauses = new ArrayList<>();
        StringBuilder raw = new StringBuilder();
        for (Tick tick : run) {
            (waitsInTick(tick.tick()) ? waits : pauses).add(tick);
            Double whole = wholeTicks.get(tick.serverTick());
            raw.append(String.format(Locale.ROOT, "# clock tick\t%d\t%s\t%d\t%s\n", tick.tick(),
                    waitsInTick(tick.tick()) ? "wait" : "none", tick.ownNanos(),
                    whole == null ? "" : String.format(Locale.ROOT, "%.6f", whole)));
        }
        double withoutWait = median(pauses, false);
        double withWait = median(waits, false);
        double waited = median(waits, true) - median(pauses, true);
        double firstHalf = halfDifference(run, 1, CLOCK_TICKS / 2);
        double secondHalf = halfDifference(run, CLOCK_TICKS / 2 + 1, CLOCK_TICKS);
        append(raw.toString());
        note(String.format(Locale.ROOT, "# clock halves\t%.6f\t%.6f", firstHalf, secondHalf));
        note(String.format(Locale.ROOT, "# clock test\t%.6f\t%.6f\t%.6f", withoutWait, withWait, waited));
        double difference = withWait - withoutWait;
        dropUpTo(run);
        boolean waitIsFive = waited >= WAIT_LOW_MS && waited <= WAIT_HIGH_MS;
        boolean tickHoldsIt = Math.abs(difference - waited) <= 0.5;
        if (Double.isNaN(difference) || Double.isNaN(waited) || !waitIsFive || !tickHoldsIt) {
            note(String.format(Locale.ROOT, "# fault\tclock\tthe clock test gave %.3f ms for a wait of %.3f ms",
                    difference, waited));
            finish(false);
        }
    }

    /** Whole tick of the ticks that waited less that of those that did not, within ticks from to to of the test. */
    private double halfDifference(List<Tick> run, int from, int to) {
        List<Tick> waits = new ArrayList<>();
        List<Tick> pauses = new ArrayList<>();
        for (Tick tick : run) {
            if (tick.tick() >= from && tick.tick() <= to) {
                (waitsInTick(tick.tick()) ? waits : pauses).add(tick);
            }
        }
        return median(waits, false) - median(pauses, false);
    }

    private void writeBlock(String label, int block, String side, List<Tick> run, List<String> faults,
                            List<String> notes) {
        StringBuilder text = new StringBuilder();
        for (String fault : faults) {
            String[] parts = fault.split("\t", 2);
            text.append("# fault\t").append(parts[0]).append('\t').append(parts.length > 1 ? parts[1] : "")
                    .append('\n');
        }
        for (Tick tick : run) {
            Double whole = wholeTicks.remove(tick.serverTick());
            text.append(job).append('\t').append(label).append('\t').append(block).append('\t').append(side)
                    .append('\t').append(tick.tick()).append('\t').append(tick.ownNanos()).append('\t')
                    .append(whole == null ? "" : String.format(Locale.ROOT, "%.6f", whole)).append('\t')
                    .append(tick.aged()).append('\t').append(tick.opponent()).append('\t').append(tick.walking())
                    .append('\t').append(tick.searched()).append('\t').append(tick.searching()).append('\t')
                    .append(tick.said()).append('\t').append(tick.gcMillis());
            for (int extra : tick.extras()) {
                text.append('\t').append(extra);
            }
            if (scenes) {
                Long damage = damageTimes.remove(tick.serverTick());
                text.append('\t').append(tick.observingNanos()).append('\t').append(damage == null ? 0L : damage);
            }
            text.append('\n');
        }
        for (String note : notes) {
            text.append(note).append('\n');
        }
        append(text.toString());
        dropUpTo(run);
    }

    /** Nothing before the end of a flushed run is read again, so what the warm-up and the clock test left goes too. */
    private void dropUpTo(List<Tick> flushed) {
        if (!flushed.isEmpty()) {
            int last = flushed.get(flushed.size() - 1).serverTick();
            wholeTicks.keySet().removeIf(tickNumber -> tickNumber <= last);
            damageTimes.keySet().removeIf(tickNumber -> tickNumber <= last);
        }
    }

    private void startFile() {
        StringBuilder head = new StringBuilder();
        head.append("# job\t").append(job).append('\n');
        head.append("# commit\t").append(commit).append('\n');
        head.append("# processor\t").append(Runtime.getRuntime().availableProcessors()).append(" cores, ")
                .append(System.getProperty("os.arch")).append('\n');
        head.append("# java\t").append(System.getProperty("java.version")).append('\n');
        head.append("# heap\t").append(Runtime.getRuntime().maxMemory() / (1024 * 1024)).append(" MB max\n");
        head.append("# clock cost ns\t").append(clockCostNanos()).append('\n');
        if (scenes) {
            head.append(mobs ? "# step\t3\n" : "# step\t2\n");
            head.append("# rehearsal\t").append(rehearsal).append('\n');
            head.append("# scenes\t").append(mobs ? "mobs200" : String.join(",", scenesInOrder())).append('\n');
            String[] order = (rehearsal ? new String[] {"with", "without"} : sides()).clone();
            for (int i = 0; i < order.length; i++) {
                order[i] = sideName(order[i].equals("with"));
            }
            head.append("# block order\t").append(String.join(",", order)).append('\n');
            String extras = mobs ? "mobs\tcarrying\ttargeting\tcompanion" : "cows\tzombies\tstuck\tcells";
            if (mobs) {
                head.append("# block ticks\t").append(rehearsal ? MOBS_REHEARSAL_TICKS : MOBS_BLOCK_TICKS).append('\n');
            }
            head.append("job\tscene\tblock\tside\ttick\town_ns\twhole_ms\taged\topponent\twalking\tsearched\t")
                    .append("searching\tsaid\tgc_ms\t").append(extras).append("\tobserving_ns\tdamage_ns\n");
        } else {
            head.append("# counts\t").append(java.util.Arrays.toString(countsInOrder())).append('\n');
            for (int count : COUNTS) {
                head.append("# crowd\t").append(count).append('\t').append(Math.max(1, count / GROUP)).append('\t')
                        .append(Math.min(GROUP, count)).append('\n');
            }
            head.append(String.format(Locale.ROOT,
                    "# distance\tarenas %.0f blocks apart; every companion within %.2f blocks of its owner, in the owner's"
                            + " cell or the 5 by 5 cells round it\n",
                    arenas.get(1).x(0) - arenas.get(0).x(0), Math.hypot(2, 2)));
            head.append("# block order\t").append(String.join(",", sides())).append('\n');
            head.append("job\tcount\tblock\tside\ttick\town_ns\twhole_ms\taged\topponent\twalking\tsearched\tsearching\t")
                    .append("said\tgc_ms\n");
        }
        try {
            Files.writeString(results, head.toString());
        } catch (IOException e) {
            writeFailed = true;
            logger.log(Level.SEVERE, "could not write " + results, e);
        }
    }

    /** The median cost of one pair of clock reads, in ns. */
    private static long clockCostNanos() {
        long[] costs = new long[1001];
        for (int i = 0; i < costs.length; i++) {
            long a = System.nanoTime();
            long b = System.nanoTime();
            costs[i] = b - a;
        }
        java.util.Arrays.sort(costs);
        return costs[costs.length / 2];
    }

    private void note(String line) {
        append(line + "\n");
    }

    private void append(String text) {
        try {
            Files.writeString(results, text, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException e) {
            writeFailed = true;
            logger.log(Level.SEVERE, "could not write " + results, e);
        }
    }

    private void finish(boolean complete) {
        if (finished) {
            return;
        }
        finished = true;
        note("# done\t" + (complete && !writeFailed));
        for (Member member : members) {
            member.companion.remove();
        }
        logger.info("HALLONIA|server time|job " + job + (complete ? " done" : " stopped"));
        Bukkit.shutdown();
    }
}
