package dev.hallonia.spike.paper;

import java.util.Collection;
import java.util.Map;
import java.util.TreeMap;
import org.bukkit.World;
import org.bukkit.plugin.Plugin;

/**
 * One small line on what keeps chunks loaded and how much heap is in use, written after each check of a run (issue
 * #411). The count to read it by: loaded chunks should fall back towards the arenas still running, not rise with the
 * checks. Heap is what is in use at that moment, garbage not yet collected included.
 *
 * @platform.paper chunk-count: World#getChunkCount (loaded chunks), World#getForceLoadedChunks (the game's forced
 *     chunks, set by World#setChunkForceLoaded) and World#getPluginChunkTickets (tickets by plugin, set by
 *     World#addPluginChunkTicket). Tested headless.
 * @platform.neoforge chunk-count: Not built; the mod's run has no such line.
 */
final class ChunkCount {
    private ChunkCount() {
    }

    /** The line, after the check's id: {@code loaded=.. forced=.. tickets=plugin:n heapMB=..}. */
    static String line(World world) {
        Map<String, Integer> tickets = new TreeMap<>();
        for (Map.Entry<Plugin, Collection<org.bukkit.Chunk>> held : world.getPluginChunkTickets().entrySet()) {
            tickets.put(held.getKey().getName(), held.getValue().size());
        }
        Runtime heap = Runtime.getRuntime();
        long usedMegabytes = (heap.totalMemory() - heap.freeMemory()) >> 20;
        return "loaded=" + world.getChunkCount() + " forced=" + world.getForceLoadedChunks().size()
                + " tickets=" + (tickets.isEmpty() ? "none" : tickets.toString().replaceAll("[{} ]", ""))
                + " heapMB=" + usedMegabytes;
    }
}
