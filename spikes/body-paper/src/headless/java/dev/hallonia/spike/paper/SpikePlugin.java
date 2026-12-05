package dev.hallonia.spike.paper;

import org.bukkit.Bukkit;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * Throwaway spike, through the public Paper API only. By default it runs the headless body checks and stops
 * the server. Started with {@code -Dhallonia.spike.mode=demo} it stays up and gives each player a companion to look at.
 *
 * @platform.paper per-tick: A scheduler task that runs every tick drives the companions.
 */
public final class SpikePlugin extends JavaPlugin {
    private static final String MODE_PROPERTY = "hallonia.spike.mode";
    private DemoMode demo;

    @Override
    public void onEnable() {
        // Which build this is: the plugin's version ends in the commit it was built from.
        getLogger().info("SPIKE|build|" + getPluginMeta().getVersion());
        if ("demo".equals(System.getProperty(MODE_PROPERTY))) {
            startDemo();
        } else {
            Bukkit.getPluginManager().registerEvents(new ShieldRule((body, damage) -> { }), this);
            SpikeRun run = new SpikeRun(getLogger(), Bukkit.getWorlds().getFirst(), Checks.all());
            Bukkit.getScheduler().runTaskTimer(this, run::tick, 1L, 1L);
        }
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
        getLogger().info("SPIKE|demo|ready: join and a companion appears beside you");
        Bukkit.getWorlds().forEach(world ->
                getLogger().info("SPIKE|demo|difficulty|" + world.getName() + "|" + world.getDifficulty()));
    }
}
