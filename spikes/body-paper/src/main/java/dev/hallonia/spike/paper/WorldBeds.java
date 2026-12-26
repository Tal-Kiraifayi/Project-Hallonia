package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.BedMark;
import dev.hallonia.spike.core.Cell;
import dev.hallonia.spike.core.MarkedBeds;
import java.util.ArrayList;
import java.util.List;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.type.Bed;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

/**
 * The core's {@link MarkedBeds} over the server's loaded worlds: the bed's own "occupied" in its head block, and the
 * record of a mark in the persistent data of that block's chunk.
 *
 * @platform.paper bed-mark-record: Chunk#getPersistentDataContainer, an int array under hallonia_spike:bed_marks. The
 *     chunk's save holds it with the blocks (NewChunkHolder#saveChunk copies the whole chunk on the server thread), so
 *     a mark and its record are saved together or not at all. Read in Paper's 26.3 source; staged by
 *     bed_mark_left_by_a_stop_is_undone_as_its_area_loads (Hypothesis: not run yet).
 * @platform.neoforge bed-mark-record: A data attachment on the LevelChunk, saved with it. Not built.
 */
final class WorldBeds implements MarkedBeds {
    private static final NamespacedKey RECORD = new NamespacedKey("hallonia_spike", "bed_marks");

    /** The mark that lying down in this bed makes, the head block of a bed in a loaded chunk. */
    static BedMark markOf(Block head) {
        Bed bed = (Bed) head.getBlockData();
        return new BedMark(head.getWorld().getName(), new Cell(head.getX(), head.getY(), head.getZ()),
                bed.getFacing().getModX(), bed.getFacing().getModZ());
    }

    @Override
    public boolean isLoaded(BedMark mark) {
        World world = Bukkit.getWorld(mark.world());
        return world != null && world.isChunkLoaded(mark.chunkX(), mark.chunkZ());
    }

    @Override
    public boolean isTaken(BedMark mark) {
        return head(mark).getBlockData() instanceof Bed bed && bed.getPart() == Bed.Part.HEAD && bed.isOccupied()
                && bed.getFacing().getModX() == mark.facingX() && bed.getFacing().getModZ() == mark.facingZ();
    }

    @Override
    public void setTaken(BedMark mark, boolean taken) {
        Block head = head(mark);
        if (head.getBlockData() instanceof Bed bed) {
            bed.setOccupied(taken);
            head.setBlockData(bed, false);
        }
    }

    @Override
    public void record(BedMark mark) {
        Chunk chunk = head(mark).getChunk();
        List<BedMark> marks = new ArrayList<>(recordedIn(chunk));
        marks.add(mark);
        write(chunk, marks);
    }

    @Override
    public void forget(BedMark mark) {
        Chunk chunk = head(mark).getChunk();
        List<BedMark> marks = new ArrayList<>(recordedIn(chunk));
        if (marks.remove(mark)) {
            write(chunk, marks);
        }
    }

    /** The marks in the record of this chunk, which is loaded; none if it has no record. */
    List<BedMark> recordedIn(Chunk chunk) {
        int[] numbers = chunk.getPersistentDataContainer().get(RECORD, PersistentDataType.INTEGER_ARRAY);
        return numbers == null ? List.of() : BedMark.fromNumbers(chunk.getWorld().getName(), numbers);
    }

    private static void write(Chunk chunk, List<BedMark> marks) {
        PersistentDataContainer kept = chunk.getPersistentDataContainer();
        if (marks.isEmpty()) {
            kept.remove(RECORD);
        } else {
            kept.set(RECORD, PersistentDataType.INTEGER_ARRAY, BedMark.toNumbers(marks));
        }
    }

    private static Block head(BedMark mark) {
        Cell head = mark.head();
        return Bukkit.getWorld(mark.world()).getBlockAt(head.x(), head.y(), head.z());
    }
}
