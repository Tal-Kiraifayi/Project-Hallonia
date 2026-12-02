package dev.hallonia.spike.paper;

import org.bukkit.Bukkit;
import org.bukkit.plugin.java.JavaPlugin;

/** Throwaway spike: the same body checks as the NeoForge spike, through the public Paper API only. */
public final class SpikePlugin extends JavaPlugin {
    @Override
    public void onEnable() {
        SpikeRun run = new SpikeRun(getLogger(), Bukkit.getWorlds().getFirst(), Checks.all());
        Bukkit.getScheduler().runTaskTimer(this, run::tick, 1L, 1L);
    }
}
