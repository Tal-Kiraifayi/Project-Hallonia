package dev.hallonia.spike.paper.home;

import dev.hallonia.spike.core.BedMarks;
import org.bukkit.Chunk;
import org.bukkit.World;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.world.ChunkLoadEvent;
import org.bukkit.event.world.ChunkUnloadEvent;

/**
 * Tells the core's {@link BedMarks} of the chunks that come and go: a bed a companion marked is given back as its chunk
 * unloads, and one that a hard stop left marked is given back as its chunk loads (docs/lie-down-in-a-bed-design.md,
 * D8).
 *
 * @platform.paper bed-mark-unload: ChunkUnloadEvent, called each time a chunk drops below full, also when it stays in
 *     memory. Paper has taken it out of the chunks World#getLoadedChunks goes through, but it is still found as a full
 *     chunk: PaperHooks#onChunkPostNotBorder takes it out of that lookup, and NewChunkHolder#handleFullStatusChange
 *     sets it inaccessible, only after the event. So World#isChunkLoaded is true in it, a block of it is read and
 *     written with no load, and Paper's own comment says "chunk can still be modified by plugins". The chunk
 *     is saved after the event if it has changes (NewChunkHolder#unloadStage2), so the write is saved, unless a plugin
 *     asks for no save. Read in Paper's 26.3 source; staged by sleep_gives_the_bed_back_when_its_area_unloads and
 *     sleep_bed_given_back_is_saved_with_its_area: Tested on 26.3 build 273 on 2026-12-26 (run 51996715669, five
 *     passes). That no save is asked for: read only, Hypothesis.
 * @platform.neoforge bed-mark-unload: ChunkEvent.Unload. Not built; whether a block may be written in it is not looked
 *     up.
 * @platform.paper bed-mark-load: ChunkLoadEvent, called as a chunk becomes full, before any companion's tick sees it.
 *     The chunks full before the plugin started had their event already, so the loaded worlds are looked through once
 *     as it starts, as for saved bodies (SavedBodies). Read in Paper's 26.3 source; staged by
 *     bed_mark_left_by_a_stop_is_undone_as_its_area_loads and bed_mark_left_by_a_stop_is_undone_at_the_start:
 *     Tested on 2026-12-26 (run 51996715669, five passes). A real hard stop, and that the plugin asks for the look as
 *     it starts, no check shows: Hypothesis.
 * @platform.neoforge bed-mark-load: ChunkEvent.Load. Not built.
 */
public final class BedMarkUpkeep implements Listener {
    private final BedMarks marks;
    private final WorldBeds beds;

    public BedMarkUpkeep(BedMarks marks, WorldBeds beds) {
        this.marks = marks;
        this.beds = beds;
    }

    @EventHandler
    public void onChunkUnload(ChunkUnloadEvent event) {
        Chunk chunk = event.getChunk();
        marks.unloading(chunk.getWorld().getName(), chunk.getX(), chunk.getZ());
    }

    @EventHandler
    public void onChunkLoad(ChunkLoadEvent event) {
        undoWhatIsLeftIn(event.getChunk());
    }

    /** The chunks that were full before the plugin started, once. */
    public void atStart(Iterable<World> worlds) {
        for (World world : worlds) {
            for (Chunk chunk : world.getLoadedChunks()) {
                undoWhatIsLeftIn(chunk);
            }
        }
    }

    /** Gives back the beds that this loaded chunk's record names and nobody holds. Reads and writes no other chunk. */
    public void undoWhatIsLeftIn(Chunk chunk) {
        beds.dropWhatIsFromElsewhere(chunk);
        marks.loaded(beds.recordedIn(chunk));
    }
}
