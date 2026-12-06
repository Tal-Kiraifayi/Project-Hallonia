package dev.hallonia.spike.paper;

import org.bukkit.Bukkit;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * Throwaway spike, through the public Paper API only. Started with {@code -Dhallonia.spike.mode=demo} it
 * stays up and gives each player a companion to look at. Started with {@code -Dhallonia.spike.mode=checks}
 * it runs the headless checks and stops the server. With anything else, or nothing, it does nothing: the
 * checks build their arenas in the first world and shut the server down, which must never happen to a
 * world by a slip of the keyboard.
 *
 * @platform.paper per-tick: A scheduler task that runs every tick drives the companions.
 */
public final class SpikePlugin extends JavaPlugin {
    private static final String MODE_PROPERTY = "hallonia.spike.mode";
    private static final String DEMO = "demo";
    private static final String CHECKS = "checks";
    private DemoMode demo;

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

    private void startChecks() {
        Bukkit.getPluginManager().registerEvents(new ShieldRule((body, damage) -> { }), this);
        SpikeRun run = new SpikeRun(getLogger(), Bukkit.getWorlds().getFirst(), Checks.all());
        Bukkit.getScheduler().runTaskTimer(this, run::tick, 1L, 1L);
    }

    @Override
    public void onDisable() {
        if (demo != null) {
            demo.removeAll();
        }
    }

    private void startDemo() {
        demo = new DemoMode(this);
        demo.start();
        getCommand("companion").setExecutor(demo.command());
        Bukkit.getPluginManager().registerEvents(new ShieldRule(demo::noteBlocked), this);
        Bukkit.getScheduler().runTaskTimer(this, demo::tick, 1L, 1L);
        getLogger().info("SPIKE|demo|ready: join and a companion appears where it last stood, or at your bed or the world's spawn");
        Bukkit.getWorlds().forEach(world ->
                getLogger().info("SPIKE|demo|difficulty|" + world.getName() + "|" + world.getDifficulty()));
    }
}
