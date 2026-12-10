package dev.hallonia.spike.paper;

import java.nio.file.Path;
import java.time.InstantSource;
import java.util.Optional;
import org.bukkit.Bukkit;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * Throwaway spike, through the public Paper API only. Started with {@code -Dhallonia.spike.mode=demo} it
 * stays up and gives each player a companion to look at. Started with {@code -Dhallonia.spike.mode=checks}
 * it runs the headless checks and stops the server. Started with {@code -Dhallonia.spike.mode=measure} it
 * takes one reading of the server's tick time and stops the server ({@link TickTimeRun}). With anything else,
 * or nothing, it does nothing: the checks build their arenas in the first world and shut the server down,
 * which must never happen to a world by a slip of the keyboard.
 *
 * <p>In the demo and the checks the AI loop's endpoint opens here, with the settings read once from the plugin's
 * settings file, and closes when the plugin stops ({@link AiLoop}).
 *
 * @platform.paper per-tick: A scheduler task that runs every tick drives the companions.
 */
public final class SpikePlugin extends JavaPlugin {
    private static final String MODE_PROPERTY = "hallonia.spike.mode";
    private static final String DEMO = "demo";
    private static final String CHECKS = "checks";
    private static final String MEASURE = "measure";
    private DemoMode demo;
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
            case MEASURE -> TickTimeRun.start(this);
            default -> {
                getLogger().severe("SPIKE|not started: -D" + MODE_PROPERTY + " must be \"" + DEMO + "\", \"" + CHECKS
                        + "\" or \"" + MEASURE + "\" and was \"" + mode + "\". Nothing in any world was touched.");
                Bukkit.getPluginManager().disablePlugin(this);
            }
        }
    }

    /** The AI loop as the plugin started it, or null. The checks read its settings and its core here. */
    AiLoop aiLoop() {
        return aiLoop.running().orElse(null);
    }

    /** The one start of the loop: the plugin hands in its configuration; {@link AiLoop#start} does the rest. */
    private void startAiLoop() {
        aiLoop = AiLoop.start(this, getConfig());
    }

    private void startChecks() {
        startAiLoop();
        Bukkit.getPluginManager().registerEvents(new ShieldRule((body, damage) -> { }), this);
        SpikeRun run = new SpikeRun(getLogger(), Bukkit.getWorlds().getFirst(), Checks.all());
        Bukkit.getScheduler().runTaskTimer(this, run::tick, 1L, 1L);
    }

    @Override
    public void onDisable() {
        if (demo != null) {
            demo.removeAll();
        }
        aiLoop.running().ifPresent(AiLoop::stop);
    }

    private void startDemo() {
        Path recordFolder = getDataFolder().toPath();
        // First, before anything that can fail: a settings file that refers to itself makes getConfig() throw.
        DemoMode.takeBackRightsLeftFromAStop(this, recordFolder);
        startAiLoop();
        demo = DemoMode.withSettingsFile(this, aiLoop.companions(), getConfig(), getLogger()::warning,
                InstantSource.system(), recordFolder);
        demo.start();
        getCommand("companion").setExecutor(demo.command());
        Bukkit.getPluginManager().registerEvents(new ShieldRule(demo::noteBlocked), this);
        Bukkit.getScheduler().runTaskTimer(this, demo::tick, 1L, 1L);
        getLogger().info(DemoMode.readyLine(demo.settings()));
        Bukkit.getWorlds().forEach(world ->
                getLogger().info("SPIKE|demo|difficulty|" + world.getName() + "|" + world.getDifficulty()));
    }
}
