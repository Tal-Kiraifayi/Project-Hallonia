package dev.hallonia.spike;

import com.mojang.logging.LogUtils;
import dev.hallonia.spike.core.HeldBodies;
import dev.hallonia.spike.core.ServerTimeRules;
import java.io.IOException;
import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.Difficulty;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.slf4j.Logger;

/**
 * Step 3 of the server-time measurement (issue #177, S0.5.4) on NeoForge: 200 zombies near one companion, with the
 * hunting rule and without it. One job is one start of the server; {@code -Dhallonia.spike.serverTime=<1 to 6>} with
 * the mode {@code servertimemobs} asks for it. It writes {@code server-time-mobs.tsv} in the run folder in the format
 * of the Paper run's file, and {@code spikes/server_time_mobs.py} judges both: the plan, the rows and the proofs of
 * each tick are the same as Paper's {@code ServerTimeRun} and {@code ServerTimeScene.Mobs} (design, section 5c). A
 * slow time never fails the run. The AI loop is not started, and the mod's other listeners (the checks, the play
 * start) are not registered.
 *
 * <p>The run goes in this order: the arena; the warm-up (one block of each side, rule first); the clock test (200
 * ticks, every other one with the run waiting 5 ms); then four blocks of 6,000 ticks, each after 100 ticks to settle:
 * with the rule, without, without, with in the jobs that run the rule first, and the reverse in the others
 * ({@link ServerTimeRules#withFirst}). A rehearsal ({@code -Dhallonia.spike.serverTimeRehearsal=true}) has one block
 * of 600 ticks of each side and a short warm-up, and no verdict. Nothing is written to a file inside a measured tick:
 * what a block measured is held in memory and written while the next block settles.
 *
 * @platform.neoforge whole-tick-clock: The run's own clock, System.nanoTime, read at the start of ServerTickEvent.Pre
 *     (first listener, priority HIGHEST) and again at the end of the run's listener of ServerTickEvent.Post (last
 *     listener, priority LOWEST). It holds the game's work between the two events (the levels, the connections, the
 *     commands and the scheduled work of tickChildren) and the companion's tick and what the scene observes, which run
 *     in that listener. It does not hold what MinecraftServer#tickServer does before Pre and after Post, and it is not
 *     the server's own tick time, which the server writes before Post (read) and which would leave the companion out.
 *     Paper's figure is ServerTickEndEvent#getTickDuration, the server's own time for the whole of its tick, the
 *     scheduler's tasks included. The two are not the same measurement: compare each platform's rule with its own no
 *     rule, never one platform's figure with the other's. Hypothesis until the clock test has run on this platform.
 */
final class ServerTimeMobsRun {
    static final String MODE = "servertimemobs";
    static final String JOB_PROPERTY = "hallonia.spike.serverTime";
    static final String REHEARSAL_PROPERTY = "hallonia.spike.serverTimeRehearsal";
    static final String COMMIT_PROPERTY = "hallonia.spike.commit";
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Path RESULTS = Path.of("server-time-mobs.tsv");
    private static final int JOBS = 6;
    /** The ticks the arena's chunks are given to start ticking, as the checks' runner gives them. */
    private static final int PREPARE_TICKS = 60;
    private static final int WARM_UP_TICKS = 1200;
    private static final int REHEARSAL_WARM_UP_TICKS = 400;
    private static final int BLOCK_TICKS = 6000;
    private static final int REHEARSAL_TICKS = 600;
    private static final int SETTLE_TICKS = 100;
    private static final int CLOCK_TICKS = 200;
    private static final long CLOCK_WAIT_NANOS = 5_000_000L;
    /** The tick of a segment at which the one before it is written. */
    private static final int FLUSH_AT = 50;
    private static final int DRAIN_TICKS = 3;
    private static final String[] RULE_FIRST = {"rule", "norule", "norule", "rule"};
    private static final String[] RULE_LAST = {"norule", "rule", "rule", "norule"};

    private final HeldBodies held;
    private final int job;
    private final boolean rehearsal;
    private final String commit;
    private final List<GarbageCollectorMXBean> collectors = ManagementFactory.getGarbageCollectorMXBeans();
    private final List<Segment> plan = new ArrayList<>();
    private final List<String> blockFaults = new ArrayList<>();
    private final List<Sample> samples = new ArrayList<>();
    private Arena arena;
    private ServerTimeMobsScene scene;
    private Sample current;
    private long tickStartNanos;
    private int segmentIndex;
    private int age;
    private int prepared;
    private boolean arenaReady;
    private boolean draining;
    private boolean finished;
    /** Set by any write that failed: the file is then not whole, and it must not say "done true". */
    private boolean writeFailed;
    private Runnable pending;

    private ServerTimeMobsRun(HeldBodies held, int job, boolean rehearsal, String commit) {
        this.held = held;
        this.job = job;
        this.rehearsal = rehearsal;
        this.commit = commit;
        makePlan();
    }

    /**
     * Reads the properties once and puts the run's two listeners on the game's bus: the first of ServerTickEvent.Pre
     * and the last of ServerTickEvent.Post, so that the clock between them holds everything the run does.
     *
     * @throws IllegalStateException if the job is not 1 to 6: the server must not start a run that is not one
     */
    static void register(HeldBodies held) {
        String asked = System.getProperty(JOB_PROPERTY, "");
        int job;
        try {
            job = Integer.parseInt(asked);
        } catch (NumberFormatException notANumber) {
            throw new IllegalStateException(
                    "-D" + JOB_PROPERTY + " takes a job from 1 to " + JOBS + ", not \"" + asked + "\"", notANumber);
        }
        if (job < 1 || job > JOBS) {
            throw new IllegalStateException("-D" + JOB_PROPERTY + " takes a job from 1 to " + JOBS + ", not " + job);
        }
        ServerTimeMobsRun run = new ServerTimeMobsRun(held, job, Boolean.getBoolean(REHEARSAL_PROPERTY),
                System.getProperty(COMMIT_PROPERTY, "unknown"));
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, ServerTickEvent.Pre.class, run::onTickStart);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, ServerTickEvent.Post.class, run::onTickEnd);
    }

    // ---- the plan ----

    private enum Kind { CLOCK, WARM_UP, BLOCK }

    /** One stretch of ticks with one side. {@code settle} ticks come first and are not measured. */
    private record Segment(Kind kind, boolean rule, int block, int settle, int measured) {
    }

    private String[] sides() {
        if (rehearsal) {
            return new String[] {"rule", "norule"};
        }
        return ServerTimeRules.withFirst(job) ? RULE_FIRST : RULE_LAST;
    }

    private int measuredTicks() {
        return rehearsal ? REHEARSAL_TICKS : BLOCK_TICKS;
    }

    private void makePlan() {
        int warmUp = rehearsal ? REHEARSAL_WARM_UP_TICKS : WARM_UP_TICKS;
        plan.add(new Segment(Kind.WARM_UP, true, 0, 0, warmUp));
        plan.add(new Segment(Kind.WARM_UP, false, 0, 0, warmUp));
        plan.add(new Segment(Kind.CLOCK, true, 0, 0, CLOCK_TICKS));
        String[] sides = sides();
        for (int block = 1; block <= sides.length; block++) {
            plan.add(new Segment(Kind.BLOCK, sides[block - 1].equals("rule"), block, SETTLE_TICKS, measuredTicks()));
        }
    }

    // ---- the server's tick ----

    /** The clock starts: the first listener of the tick's Pre event. */
    void onTickStart(ServerTickEvent.Pre event) {
        tickStartNanos = System.nanoTime();
    }

    /** The run's work, then the clock stops: the last listener of the tick's Post event. */
    void onTickEnd(ServerTickEvent.Post event) {
        if (finished) {
            return;
        }
        try {
            step(event.getServer());
        } catch (RuntimeException | Error thrown) {
            LOGGER.error("server time run failed", thrown);
            note("# fault\tsetup\t" + thrown);
            finish(event.getServer(), false);
        }
        if (current != null) {
            current.wholeMs = (System.nanoTime() - tickStartNanos) / 1e6;
            samples.add(current);
            current = null;
        }
        endSegmentWhenDone();
    }

    /** A segment ends after its last tick is among its samples: ended earlier, that tick would count for the next. */
    private void endSegmentWhenDone() {
        if (finished || !arenaReady || draining) {
            return;
        }
        Segment segment = plan.get(segmentIndex);
        if (age == segment.settle() + segment.measured()) {
            end(segment);
        }
    }

    private void step(MinecraftServer server) {
        if (!arenaReady) {
            prepareArena(server);
            return;
        }
        if (draining) {
            drain(server);
            return;
        }
        Segment segment = plan.get(segmentIndex);
        if (age == 0) {
            removeScene();
            begin(server, segment);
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
                tickScene(segment);
                scene.observe();
            }
            if (age == segment.settle()) {
                startMeasuring();
            }
            return;
        }
        measure(segment);
    }

    // ---- the arena and the scene ----

    private void prepareArena(MinecraftServer server) {
        if (arena == null) {
            server.setDifficulty(Difficulty.NORMAL, true);
            arena = new Arena(server.overworld(), 0);
            arena.forceChunks(true);
            startFile();
        }
        prepared++;
        if (prepared >= PREPARE_TICKS) {
            arenaReady = true;
        }
    }

    /** The clock test has no scene; every other segment builds its own anew: the blocks, the companion, the zombies. */
    private void begin(MinecraftServer server, Segment segment) {
        blockFaults.clear();
        if (segment.kind() == Kind.CLOCK) {
            return;
        }
        scene = new ServerTimeMobsScene(held, segment.rule());
        scene.build(arena);
        for (String fault : scene.populate(server, true)) {
            blockFaults.add(kind(segment) + "\t" + fault);
        }
    }

    private void removeScene() {
        if (scene != null) {
            scene.remove();
            scene = null;
        }
    }

    private static String kind(Segment segment) {
        return "scene " + ServerTimeMobsScene.NAME + " " + segment.block();
    }

    private void startMeasuring() {
        if (scene != null) {
            scene.measuring();
        }
    }

    // ---- measuring ----

    /** One row of a block, held in memory; the whole tick is put in when the tick's last Post listener has run. */
    private static final class Sample {
        final int tick;
        final long ownNanos;
        final long gcMillis;
        final long observingNanos;
        final ServerTimeMobsScene.Row row;
        double wholeMs = Double.NaN;

        Sample(int tick, long ownNanos, long gcMillis, long observingNanos, ServerTimeMobsScene.Row row) {
            this.tick = tick;
            this.ownNanos = ownNanos;
            this.gcMillis = gcMillis;
            this.observingNanos = observingNanos;
            this.row = row;
        }
    }

    private void measure(Segment segment) {
        long start = System.nanoTime();
        if (segment.kind() == Kind.CLOCK) {
            if (waitsInTick(age)) {
                waitFiveMillis();
            }
        } else {
            tickScene(segment);
        }
        long own = System.nanoTime() - start;
        if (segment.kind() == Kind.WARM_UP) {
            // The warm-up ticks are observed as the blocks are, but not kept.
            scene.observe();
            return;
        }
        long observingFrom = System.nanoTime();
        ServerTimeMobsScene.Row row = null;
        if (scene != null) {
            scene.observe();
            row = scene.row();
        }
        long observing = System.nanoTime() - observingFrom;
        current = new Sample(age - segment.settle(), own, gcMillis(), observing, row);
    }

    /** One tick of the companion, on both sides; one that throws marks the block, as in a measured tick. */
    private void tickScene(Segment segment) {
        try {
            scene.tick(arena, age);
        } catch (RuntimeException thrown) {
            blockFaults.add(kind(segment) + "\ttick threw " + thrown);
        }
    }

    private long gcMillis() {
        long gc = 0;
        for (GarbageCollectorMXBean collector : collectors) {
            gc += Math.max(0, collector.getCollectionTime());
        }
        return gc;
    }

    private static void waitFiveMillis() {
        long until = System.nanoTime() + CLOCK_WAIT_NANOS;
        while (System.nanoTime() < until) {
            Thread.onSpinWait();
        }
    }

    /** Every other tick of the clock test waits, the odd ones, so that a drift in the server hits both kinds alike. */
    private static boolean waitsInTick(int tickOfTheTest) {
        return tickOfTheTest % 2 == 1;
    }

    // ---- the end of a segment ----

    private void end(Segment segment) {
        List<Sample> measured = new ArrayList<>(samples);
        samples.clear();
        List<String> faults = new ArrayList<>(blockFaults);
        // The scene stays until the next segment begins: taking it away is not in a measured tick.
        if (segment.kind() == Kind.CLOCK) {
            pending = () -> judgeClock(measured);
        } else if (segment.kind() == Kind.BLOCK) {
            String side = segment.rule() ? "rule" : "norule";
            int block = segment.block();
            String mobsNote = scene.note(block);
            pending = () -> writeBlock(block, side, measured, faults, mobsNote);
        }
        segmentIndex++;
        age = 0;
        if (segmentIndex == plan.size()) {
            draining = true;
        }
    }

    private void drain(MinecraftServer server) {
        if (age == 0) {
            removeScene();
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
            finish(server, true);
        }
    }

    // ---- the file ----

    private double median(List<Sample> run, boolean ownTime) {
        List<Double> values = new ArrayList<>();
        for (Sample sample : run) {
            values.add(ownTime ? sample.ownNanos / 1e6 : sample.wholeMs);
        }
        return ServerTimeRules.median(values);
    }

    /**
     * The clock test: the whole tick must be longer by what the run waited (the rule is {@link
     * ServerTimeRules#clockTestPasses}). Raw ticks are written whether it passes or not, with the difference of each
     * half of the 200 ticks.
     */
    private void judgeClock(List<Sample> run) {
        List<Sample> waits = new ArrayList<>();
        List<Sample> pauses = new ArrayList<>();
        StringBuilder raw = new StringBuilder();
        for (Sample sample : run) {
            (waitsInTick(sample.tick) ? waits : pauses).add(sample);
            raw.append(String.format(Locale.ROOT, "# clock tick\t%d\t%s\t%d\t%.6f\n", sample.tick,
                    waitsInTick(sample.tick) ? "wait" : "none", sample.ownNanos, sample.wholeMs));
        }
        double withoutWait = median(pauses, false);
        double withWait = median(waits, false);
        double waited = median(waits, true) - median(pauses, true);
        append(raw.toString());
        note(String.format(Locale.ROOT, "# clock halves\t%.6f\t%.6f", halfDifference(run, 1, CLOCK_TICKS / 2),
                halfDifference(run, CLOCK_TICKS / 2 + 1, CLOCK_TICKS)));
        note(String.format(Locale.ROOT, "# clock test\t%.6f\t%.6f\t%.6f", withoutWait, withWait, waited));
        double difference = withWait - withoutWait;
        if (!ServerTimeRules.clockTestPasses(difference, waited)) {
            note(String.format(Locale.ROOT, "# fault\tclock\tthe clock test gave %.3f ms for a wait of %.3f ms",
                    difference, waited));
            finish(null, false);
        }
    }

    /** Whole tick of the ticks that waited less that of those that did not, within ticks from to to of the test. */
    private double halfDifference(List<Sample> run, int from, int to) {
        List<Sample> waits = new ArrayList<>();
        List<Sample> pauses = new ArrayList<>();
        for (Sample sample : run) {
            if (sample.tick >= from && sample.tick <= to) {
                (waitsInTick(sample.tick) ? waits : pauses).add(sample);
            }
        }
        return median(waits, false) - median(pauses, false);
    }

    private void writeBlock(int block, String side, List<Sample> run, List<String> faults, String mobsNote) {
        StringBuilder text = new StringBuilder();
        for (String fault : faults) {
            String[] parts = fault.split("\t", 2);
            text.append("# fault\t").append(parts[0]).append('\t').append(parts.length > 1 ? parts[1] : "")
                    .append('\n');
        }
        for (Sample sample : run) {
            ServerTimeMobsScene.Row row = sample.row;
            text.append(job).append('\t').append(ServerTimeMobsScene.NAME).append('\t').append(block).append('\t')
                    .append(side).append('\t').append(sample.tick).append('\t').append(sample.ownNanos).append('\t')
                    .append(String.format(Locale.ROOT, "%.6f", sample.wholeMs)).append('\t').append(row.aged())
                    .append('\t').append(row.opponent()).append('\t').append(row.walking()).append('\t')
                    .append(row.searched()).append('\t').append(row.searching()).append('\t').append(row.said())
                    .append('\t').append(sample.gcMillis).append('\t').append(row.mobs()).append('\t')
                    .append(row.carrying()).append('\t').append(row.targeting()).append('\t')
                    .append(row.companion()).append('\t').append(sample.observingNanos).append('\t')
                    // No blow is counted on this side (no handler is registered), so no time is spent on one.
                    .append(0L).append('\n');
        }
        text.append(mobsNote).append('\n');
        append(text.toString());
    }

    private void startFile() {
        StringBuilder head = new StringBuilder();
        head.append("# job\t").append(job).append('\n');
        head.append("# commit\t").append(commit).append('\n');
        head.append("# platform\tneoforge\n");
        head.append("# processor\t").append(Runtime.getRuntime().availableProcessors()).append(" cores, ")
                .append(System.getProperty("os.arch")).append('\n');
        head.append("# java\t").append(System.getProperty("java.version")).append('\n');
        head.append("# heap\t").append(Runtime.getRuntime().maxMemory() / (1024 * 1024)).append(" MB max\n");
        head.append("# clock cost ns\t").append(clockCostNanos()).append('\n');
        head.append("# step\t3\n");
        head.append("# rehearsal\t").append(rehearsal).append('\n');
        head.append("# scenes\t").append(ServerTimeMobsScene.NAME).append('\n');
        head.append("# block order\t").append(String.join(",", sides())).append('\n');
        head.append("# block ticks\t").append(measuredTicks()).append('\n');
        head.append("job\tscene\tblock\tside\ttick\town_ns\twhole_ms\taged\topponent\twalking\tsearched\t")
                .append("searching\tsaid\tgc_ms\tmobs\tcarrying\ttargeting\tcompanion\tobserving_ns\tdamage_ns\n");
        try {
            Files.writeString(RESULTS, head.toString());
        } catch (IOException e) {
            writeFailed = true;
            LOGGER.error("could not write {}", RESULTS, e);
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
            Files.writeString(RESULTS, text, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException e) {
            writeFailed = true;
            LOGGER.error("could not write {}", RESULTS, e);
        }
    }

    /** Ends the run: the file says whether it is whole, the scene goes, the server stops. */
    private void finish(MinecraftServer server, boolean complete) {
        if (finished) {
            return;
        }
        finished = true;
        note("# done\t" + (complete && !writeFailed));
        removeScene();
        LOGGER.info("HALLONIA|server time|job {}{}", job, complete ? " done" : " stopped");
        MinecraftServer stopping = server != null ? server
                : net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer();
        if (stopping != null) {
            stopping.halt(false);
        }
    }
}
