package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.LiveRecordOption;
import dev.hallonia.spike.core.StartMode;
import dev.hallonia.spike.paper.errand.RecipeBook;
import dev.hallonia.spike.paper.fight.ShieldRule;
import org.bukkit.Bukkit;

/**
 * The plugin as the checks' JAR starts it: the plugin a server owner installs ({@link CompanionPlugin}), and one mode
 * more. Started with {@code -Dhallonia.spike.mode=checks} it runs the headless checks and stops the server. The checks
 * build their arenas in the first world and shut the server down, which must never happen to a world by a slip of the
 * keyboard: so that mode has to be asked for by its exact name, and this class is in no JAR for a server owner.
 *
 * <p>Wherever companions start, in the demo and in the normal start alike, the start option
 * {@code -Dhallonia.spike.records=live} lets the start check's driver answer the console ({@link StartCheckDriver}).
 * Two things decide it, the option and the world, and not the mode: the server's main world has to be the start check's
 * own ({@link #START_CHECK_WORLD}). In any other world the option is ignored, with one line.
 *
 * @platform.paper records-option: System.getProperty for the start option and World#getName of the first world, the
 *     main one, for where it counts. Tested in the stop and kill start check, a local run on 2026-12-27.
 * @platform.neoforge records-option: Not built; the mod has no live record yet.
 */
public final class SpikePlugin extends CompanionPlugin {
    private static final String CHECKS = "checks";
    private static final String RECORDS_PROPERTY = "hallonia.spike.records";
    /** The world name demo_start_check.py starts its servers with (WORLD there): the one the option counts in. */
    static final String START_CHECK_WORLD = "demo-start-check";

    /** In every mode, because this JAR is installed under the file name, plugin name and version of the owner's. */
    @Override
    void sayWhichBuild() {
        super.sayWhichBuild();
        getLogger().info("HALLONIA|checks build|this is the checks' build, not for a server people play on");
    }

    @Override
    void startInAnotherMode(String asked) {
        if (CHECKS.equals(asked)) {
            startChecks();
        } else {
            super.startInAnotherMode(asked);
        }
    }

    @Override
    String otherModes() {
        return super.otherModes() + ", and \"" + CHECKS + "\" runs the checks and stops the server";
    }

    @Override
    void companionsStarted(DemoMode started) {
        LiveRecordOption option = LiveRecordOption.of(System.getProperty(RECORDS_PROPERTY, ""),
                Bukkit.getWorlds().getFirst().getName(), START_CHECK_WORLD);
        option.line().ifPresent(line -> getLogger().info("HALLONIA|demo|records|" + line));
        if (option.counts()) {
            Bukkit.getPluginManager().registerEvents(new StartCheckDriver(this, started), this);
        }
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
        startAiLoop(StartMode.DEMO);
        refuseUnheldBodies();
        giveBedsBack();
        Bukkit.getPluginManager().registerEvents(new RecipeBook.Reloads(), this);
        Bukkit.getPluginManager().registerEvents(new ShieldRule((body, damage) -> { }), this);
        SpikeRun run = new SpikeRun(getLogger(), Bukkit.getWorlds().getFirst(), Checks.all(), heldBodies(), bedMarks());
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
        ServerTimeRun run = new ServerTimeRun(getLogger(), Bukkit.getWorlds().getFirst(), heldBodies(), bedMarks(),
                getPluginMeta().getVersion(), job,
                Boolean.getBoolean(ServerTimeRun.SCENES_PROPERTY), Boolean.getBoolean(ServerTimeRun.REHEARSAL_PROPERTY),
                Boolean.getBoolean(ServerTimeRun.MOBS_PROPERTY));
        Bukkit.getPluginManager().registerEvents(run, this);
        Bukkit.getScheduler().runTaskTimer(this, run::tick, 1L, 1L);
    }

    /** The search-cost measurement (-PsearchCost=job): no body, no AI loop, one search at a time on the main thread. */
    private void startSearchCost(int job) {
        SearchCostRun run = new SearchCostRun(getLogger(), Bukkit.getWorlds().getFirst(), getPluginMeta().getVersion(),
                job, Boolean.getBoolean(SearchCostRun.COUNT_PROPERTY));
        Bukkit.getScheduler().runTaskTimer(this, run::tick, 1L, 1L);
    }
}
