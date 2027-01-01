package dev.hallonia.spike.paper;

import java.util.concurrent.atomic.AtomicInteger;
import org.bukkit.Chunk;
import org.bukkit.World;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.world.ChunkLoadEvent;
import org.bukkit.event.world.ChunkUnloadEvent;

/** Counts the loads and the unloads of one chunk from the moment it is watched until {@link #stop}. */
final class ChunkTraffic implements Listener {
    private final World world;
    private final int chunkX;
    private final int chunkZ;
    private final AtomicInteger loads = new AtomicInteger();
    private final AtomicInteger unloads = new AtomicInteger();

    private ChunkTraffic(World world, int chunkX, int chunkZ) {
        this.world = world;
        this.chunkX = chunkX;
        this.chunkZ = chunkZ;
    }

    /** Watches the chunk that holds the block column at {@code x}, {@code z}. */
    static ChunkTraffic watch(World world, int x, int z) {
        ChunkTraffic traffic = new ChunkTraffic(world, x >> 4, z >> 4);
        Checks.listen(traffic);
        return traffic;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onLoad(ChunkLoadEvent event) {
        if (isItsChunk(event.getChunk())) {
            loads.incrementAndGet();
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onUnload(ChunkUnloadEvent event) {
        if (isItsChunk(event.getChunk())) {
            unloads.incrementAndGet();
        }
    }

    int loads() {
        return loads.get();
    }

    int unloads() {
        return unloads.get();
    }

    void stop() {
        HandlerList.unregisterAll(this);
    }

    private boolean isItsChunk(Chunk chunk) {
        return chunk.getWorld().equals(world) && chunk.getX() == chunkX && chunk.getZ() == chunkZ;
    }
}
