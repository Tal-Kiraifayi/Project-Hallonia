package dev.hallonia.spike.paper;

import java.util.ArrayList;
import java.util.List;
import org.bukkit.Chunk;
import org.bukkit.block.Block;
import org.bukkit.block.data.type.Bed;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.world.ChunkLoadEvent;
import org.bukkit.event.world.ChunkUnloadEvent;

/**
 * Reads whether a bed is marked at the two moments at which that loads nothing: after the plugin has heard that the
 * bed's chunk unloads, and before it hears that the chunk loads. So a bed that the plugin gives back only at the load
 * is seen marked here, and every load of the chunk is counted.
 */
final class BedAsItsChunkGoesAndComes implements Listener {
    private final Block head;
    private final int chunkX;
    private final int chunkZ;
    private final List<Boolean> markedAsItWent = new ArrayList<>();
    private final List<Boolean> markedAsItCame = new ArrayList<>();

    private BedAsItsChunkGoesAndComes(Block head) {
        this.head = head;
        this.chunkX = head.getX() >> 4;
        this.chunkZ = head.getZ() >> 4;
    }

    /** Watches the bed with this head block from now on, until {@link #stop}. */
    static BedAsItsChunkGoesAndComes watch(Block head) {
        BedAsItsChunkGoesAndComes watching = new BedAsItsChunkGoesAndComes(head);
        Checks.listen(watching);
        return watching;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onUnload(ChunkUnloadEvent event) {
        if (isItsChunk(event.getChunk())) {
            markedAsItWent.add(isMarked());
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onLoad(ChunkLoadEvent event) {
        if (isItsChunk(event.getChunk())) {
            markedAsItCame.add(isMarked());
        }
    }

    /** How often the chunk has loaded since the watch began. */
    int loads() {
        return markedAsItCame.size();
    }

    /** True if the chunk went once and came once, and the bed was there and free both times. */
    boolean wentAndCameFreeOnce() {
        return markedAsItWent.equals(List.of(false)) && markedAsItCame.equals(List.of(false));
    }

    void stop() {
        HandlerList.unregisterAll(this);
    }

    /** Throws if there is no bed, which would else count as a free one. */
    private boolean isMarked() {
        return ((Bed) head.getBlockData()).isOccupied();
    }

    private boolean isItsChunk(Chunk chunk) {
        return chunk.getWorld().equals(head.getWorld()) && chunk.getX() == chunkX && chunk.getZ() == chunkZ;
    }

    @Override
    public String toString() {
        return "the bed marked at each unload of its chunk: " + markedAsItWent + " ([false] asked), at each load, "
                + "before the plugin heard of it: " + markedAsItCame + " ([false] asked)";
    }
}
