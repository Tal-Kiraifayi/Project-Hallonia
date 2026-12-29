package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.BedMarks;
import dev.hallonia.spike.core.HeldBodies;
import dev.hallonia.spike.core.LiveRecordOption;
import dev.hallonia.spike.core.TickParts;
import dev.hallonia.spike.paper.home.BedMarkUpkeep;
import dev.hallonia.spike.paper.home.WorldBeds;
import java.nio.file.Path;
import java.time.InstantSource;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.bukkit.Bukkit;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * Throwaway spike, through the public Paper API only. Started with {@code -Dhallonia.spike.mode=demo} it
 * stays up and gives each player a companion to look at. Started with {@code -Dhallonia.spike.mode=checks}
 * it runs the headless checks and stops the server. With anything else, or nothing, it does nothing: the
 * checks build their arenas in the first world and shut the server down, which must never happen to a
 * world by a slip of the keyboard.
 *
 * <p>In demo mode the owners' records are live ({@link RecordUse#LIVE}), in every world and with no option. The start
 * option {@code -Dhallonia.spike.records=live} only lets the start check's driver answer the console
 * ({@link StartCheckDriver}), and only if the server's main world is the start check's own
 * ({@link #START_CHECK_WORLD}). In any other world it is ignored, with one line. The jar people test holds the checks
 * too, which is why.
 *
 * <p>In both modes the AI loop's endpoint opens here, with the settings read once from the plugin's settings file, and
 * closes when the plugin stops ({@link AiLoop}).
 *
 * @platform.paper per-tick: A scheduler task that runs every tick drives the companions.
 * @platform.paper scan-turn: Bukkit#getCurrentTick, the server's own tick for all worlds, gives the turns at the scan
 *     for a bed (core SearchTurns); a world's time can stand still. Unit tested in core, with a tick the test sets.
 * @platform.neoforge scan-turn: MinecraftServer.getTickCount(). Not built.
 * @platform.paper way-turn: Bukkit#getCurrentTick again, one number for all worlds, gives the turns at the search for a
 *     way (core WayTurns, from the same BedMarks): five start on a tick. Unit tested in core, with a tick the test
 *     sets; the server check follow_six_asking_together_five_start_the_sixth_next_tick passed five of five (Tested,
 *     run 104).
 * @platform.neoforge way-turn: MinecraftServer.getTickCount(). Not built.
 * @platform.paper records-option: System.getProperty for the start option and World#getName of the first world, the
 *     main one, for where it counts. Tested in the stop and kill start check, a local run on 2026-12-27.
 * @platform.neoforge records-option: Not built; the mod has no live record yet.
 */
public final class SpikePlugin extends JavaPlugin {
    private static final String MODE_PROPERTY = "hallonia.spike.mode";
    private static final String DEMO = "demo";
    private static final String CHECKS = "checks";
    private static final String RECORDS_PROPERTY = "hallonia.spike.records";
    /** The world name demo_start_check.py starts its servers with (WORLD there): the one the option counts in. */
    static final String START_CHECK_WORLD = "demo-start-check";
    private DemoMode demo;
    /** The ids of the companion bodies made on this server: one set, handed to the maker and to the entry rule. */
    private final HeldBodies heldBodies = new HeldBodies();
    private final WorldBeds worldBeds = new WorldBeds();
    /** The beds companions have marked and not given back: one set, handed to the maker and told of each chunk. */
    private final BedMarks bedMarks = new BedMarks(worldBeds, Bukkit::getCurrentTick);
    private final BedMarkUpkeep bedMarkUpkeep = new BedMarkUpkeep(bedMarks, worldBeds);
    /** What the rule for saved bodies has said since the plugin started, for the checks to read. */
    private final List<String> savedBodyLines = new ArrayList<>();
    private final SavedBodies savedBodies = new SavedBodies(heldBodies, line -> {
        savedBodyLines.add(line);
        getLogger().warning("SPIKE|saved body|" + line);
    });
    /** What starting the AI loop left: the running loop, or none. */
    private AiLoop.Started aiLoop = new AiLoop.Started(Optional.empty());

    @Override
    public void onEnable() {
        // Which build this is: the plugin's version ends in the commit it was built from.
        getLogger().info("SPIKE|build|" + getPluginMeta().getVersion());
        String mode = System.getProperty(MODE_PROPERTY, "");
        switch (mode) {
            case DEMO -> startDemo();
            case CHECKS -> startChecks();
            default -> {
                getLogger().severe("SPIKE|not started: -D" + MODE_PROPERTY + " must be \"" + DEMO + "\" or \"" + CHECKS
                        + "\" and was \"" + mode + "\". Nothing in any world was touched.");
                Bukkit.getPluginManager().disablePlugin(this);
            }
        }
    }

    /** The AI loop as the plugin started it, or null. The checks read its settings and its core here. */
    AiLoop aiLoop() {
        return aiLoop.running().orElse(null);
    }

    /** The plugin's one set of held body ids. The checks hand it to what they make. */
    HeldBodies heldBodies() {
        return heldBodies;
    }

    /** The plugin's one set of marked beds. The checks hand it to what they make. */
    BedMarks bedMarks() {
        return bedMarks;
    }

    /** The blocks and records under {@link #bedMarks}; a check stages with it what a hard stop leaves. */
    WorldBeds worldBeds() {
        return worldBeds;
    }

    BedMarkUpkeep bedMarkUpkeep() {
        return bedMarkUpkeep;
    }

    SavedBodies savedBodies() {
        return savedBodies;
    }

    List<String> savedBodyLines() {
        return savedBodyLines;
    }

    /**
     * In both modes: a mannequin with the companion's tag enters only if its id is held ({@link BodyEntry}), and one that
     * came back from a save is removed and logged ({@link SavedBodies}). A command that would summon one is refused
     * before it runs, with a line ({@link SummonRefusal}).
     */
    private void refuseUnheldBodies() {
        Bukkit.getPluginManager().registerEvents(new BodyEntry(heldBodies), this);
        Bukkit.getPluginManager().registerEvents(savedBodies, this);
        Bukkit.getPluginManager().registerEvents(new SummonRefusal(), this);
        savedBodies.atStart(Bukkit.getWorlds());
    }

    /**
     * In both modes: a bed a companion marked is given back as its chunk unloads, and one that a hard stop left marked
     * as its chunk loads, or now if it is loaded already ({@link BedMarkUpkeep}).
     */
    private void giveBedsBack() {
        Bukkit.getPluginManager().registerEvents(bedMarkUpkeep, this);
        bedMarkUpkeep.atStart(Bukkit.getWorlds());
    }

    /** The one start of the loop: the plugin hands in its configuration; {@link AiLoop#start} does the rest. */
    private void startAiLoop() {
        aiLoop = AiLoop.start(this, getConfig());
    }

    private void startChecks() {
        String serverTimeJob = System.getProperty(ServerTimeRun.JOB_PROPERTY, "");
        if (!serverTimeJob.isEmpty()) {
            startServerTime(Integer.parseInt(serverTimeJob));
            return;
        }
        String searchCostJob = System.getProperty(SearchCostRun.JOB_PROPERTY, "");
        if (!searchCostJob.isEmpty()) {
            startSearchCost(Integer.parseInt(searchCostJob));
            return;
        }
        startAiLoop();
        refuseUnheldBodies();
        giveBedsBack();
        Bukkit.getPluginManager().registerEvents(new RecipeBook.Reloads(), this);
        Bukkit.getPluginManager().registerEvents(new ShieldRule((body, damage) -> { }), this);
        SpikeRun run = new SpikeRun(getLogger(), Bukkit.getWorlds().getFirst(), Checks.all(), heldBodies, bedMarks);
        Bukkit.getScheduler().runTaskTimer(this, run::tick, 1L, 1L);
    }

    /**
     * The server-time measurement, step 1 (-PserverTime=job): its own run instead of the checks, with no AI loop.
     * Bodies are still held and marked beds still given back, as in the checks.
     */
    private void startServerTime(int job) {
        refuseUnheldBodies();
        giveBedsBack();
        Bukkit.getPluginManager().registerEvents(new ShieldRule((body, damage) -> { }), this);
        ServerTimeRun run = new ServerTimeRun(getLogger(), Bukkit.getWorlds().getFirst(), heldBodies, bedMarks,
                getPluginMeta().getVersion(), job,
                Boolean.getBoolean(ServerTimeRun.SCENES_PROPERTY), Boolean.getBoolean(ServerTimeRun.REHEARSAL_PROPERTY));
        Bukkit.getPluginManager().registerEvents(run, this);
        Bukkit.getScheduler().runTaskTimer(this, run::tick, 1L, 1L);
    }

    /** The search-cost measurement (-PsearchCost=job): no body, no AI loop, one search at a time on the main thread. */
    private void startSearchCost(int job) {
        SearchCostRun run = new SearchCostRun(getLogger(), Bukkit.getWorlds().getFirst(), getPluginMeta().getVersion(),
                job, Boolean.getBoolean(SearchCostRun.COUNT_PROPERTY));
        Bukkit.getScheduler().runTaskTimer(this, run::tick, 1L, 1L);
    }

    /** Each on its own: a companion that cannot be ended leaves no bed marked. */
    @Override
    public void onDisable() {
        TickParts parts = new TickParts();
        parts.run(() -> {
            if (demo != null) {
                demo.removeAll();
            }
        });
        // The worlds are saved after the plugins are stopped, so what is given back here is saved.
        parts.run(bedMarks::giveAllBack);
        parts.run(() -> aiLoop.running().ifPresent(AiLoop::stop));
        parts.finish();
    }

    private void startDemo() {
        Path recordFolder = getDataFolder().toPath();
        // First, before anything that can fail: a settings file that refers to itself makes getConfig() throw.
        DemoMode.takeBackRightsLeftFromAStop(this, recordFolder);
        startAiLoop();
        refuseUnheldBodies();
        giveBedsBack();
        Bukkit.getPluginManager().registerEvents(new RecipeBook.Reloads(), this);
        LiveRecordOption option = LiveRecordOption.of(System.getProperty(RECORDS_PROPERTY, ""),
                Bukkit.getWorlds().getFirst().getName(), START_CHECK_WORLD);
        option.line().ifPresent(line -> getLogger().info("SPIKE|demo|records|" + line));
        RecordUse use = RecordUse.LIVE;
        demo = DemoMode.withSettingsFile(this, heldBodies, bedMarks, aiLoop.companions(), getConfig(),
                getLogger()::warning, InstantSource.system(), recordFolder, use);
        demo.start();
        getLogger().info("SPIKE|demo|records|in use: " + use);
        if (option.counts()) {
            Bukkit.getPluginManager().registerEvents(new StartCheckDriver(this, demo), this);
        }
        getCommand("companion").setExecutor(demo.command());
        Bukkit.getPluginManager().registerEvents(new ShieldRule(demo::noteBlocked), this);
        Bukkit.getScheduler().runTaskTimer(this, demo::tick, 1L, 1L);
        getLogger().info(DemoMode.readyLine(demo.settings()));
        getLogger().info(DemoMode.secondLoginLine(demo.settings()));
        Bukkit.getWorlds().forEach(world ->
                getLogger().info("SPIKE|demo|difficulty|" + world.getName() + "|" + world.getDifficulty()));
    }
}
