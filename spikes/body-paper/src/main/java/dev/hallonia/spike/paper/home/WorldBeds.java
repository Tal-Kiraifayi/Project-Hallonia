package dev.hallonia.spike.paper.home;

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
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.BoundingBox;

/**
 * The core's {@link MarkedBeds} over the server's loaded worlds: the bed's own "occupied" in its head block, and the
 * record of a mark in the persistent data of that block's chunk.
 *
 * @platform.paper bed-mark-record: Chunk#getPersistentDataContainer, an int array under hallonia:bed_marks. The
 *     chunk's save holds it with the blocks (NewChunkHolder#saveChunk copies the whole chunk on the server thread), so
 *     a mark and its record are saved together or not at all: read in Paper's 26.3 source, Hypothesis. That both come
 *     back from a save: Tested by bed_mark_left_by_a_stop_is_undone_as_its_area_loads on 2026-12-26 (run 51996715669,
 *     five passes).
 * @platform.neoforge bed-mark-record: A data attachment on the LevelChunk, saved with it. Not built.
 * @platform.paper bed-slept-in: HumanEntity#getBedLocation for each player of the world, and LivingEntity#isSleeping
 *     for the rest of what World#getNearbyEntities finds at the bed's head. isSleeping asks for the game's own sleeping
 *     position, which a mannequin set to the lying pose does not have, so no companion counts. Nothing is loaded: only
 *     full chunks are looked through. So a villager is not found while the bed's chunk unloads, as its entities are put
 *     away before ChunkUnloadEvent, nor as the chunk loads, if its entities come later. Read in Paper's 26.3 source;
 *     staged with a villager, not with a player, by sleep_bed_replaced_and_slept_in_is_left_to_the_sleeper and
 *     bed_mark_left_by_a_stop_is_undone_at_the_start (Tested in server run 188 (GitHub run 53145179547 at 45427a29), five of five passes).
 * @platform.neoforge bed-slept-in: LivingEntity#getSleepingPos of the players and entities there. Not built.
 */
public final class WorldBeds implements MarkedBeds {
    /** Package-private for the check that puts one chunk's record into another. */
    public static final NamespacedKey RECORD = new NamespacedKey("hallonia", "bed_marks");
    /** The key of the earlier test builds: a record under it is read as one under {@link #RECORD}. */
    private static final NamespacedKey EARLIER_RECORD = new NamespacedKey("hallonia_spike", "bed_marks");

    /** The mark that lying down in this bed makes, the head block of a bed in a loaded chunk. */
    public static BedMark markOf(Block head) {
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
    public boolean isSleptIn(BedMark mark) {
        Block head = head(mark);
        World world = head.getWorld();
        return world.getPlayers().stream()
                .anyMatch(player -> player.isSleeping() && player.getBedLocation().getBlock().equals(head))
                || !world.getNearbyEntities(BoundingBox.of(head), found -> isAsleepIn(found, head)).isEmpty();
    }

    /** The game lays what sleeps in a bed on the bed's head block. */
    private static boolean isAsleepIn(Entity found, Block head) {
        return !(found instanceof Player) && found instanceof LivingEntity living && living.isSleeping()
                && living.getLocation().getBlock().equals(head);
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

    /** The marks of this chunk's own beds in its record; none if it has no record. The chunk is loaded. */
    public List<BedMark> recordedIn(Chunk chunk) {
        int[] numbers = numbersOf(chunk.getPersistentDataContainer());
        World world = chunk.getWorld();
        return numbers == null ? List.of() : BedMark.fromNumbers(world.getName(), chunk.getX(), chunk.getZ(),
                world.getMinHeight(), world.getMaxHeight(), numbers);
    }

    /**
     * Takes out of this chunk's record what is not of its own beds, as a chunk copied or moved from elsewhere brings.
     * Only this chunk is touched, and only if it has a record.
     */
    void dropWhatIsFromElsewhere(Chunk chunk) {
        PersistentDataContainer kept = chunk.getPersistentDataContainer();
        if (kept.has(RECORD, PersistentDataType.INTEGER_ARRAY)
                || kept.has(EARLIER_RECORD, PersistentDataType.INTEGER_ARRAY)) {
            write(chunk, recordedIn(chunk));
        }
    }

    private static void write(Chunk chunk, List<BedMark> marks) {
        PersistentDataContainer kept = chunk.getPersistentDataContainer();
        kept.remove(EARLIER_RECORD);
        if (marks.isEmpty()) {
            kept.remove(RECORD);
        } else {
            kept.set(RECORD, PersistentDataType.INTEGER_ARRAY, BedMark.toNumbers(marks));
        }
    }

    /** The record under the key, else the one under the earlier test builds' key; null if there is none. */
    private static int[] numbersOf(PersistentDataContainer kept) {
        int[] numbers = kept.get(RECORD, PersistentDataType.INTEGER_ARRAY);
        return numbers != null ? numbers : kept.get(EARLIER_RECORD, PersistentDataType.INTEGER_ARRAY);
    }

    private static Block head(BedMark mark) {
        Cell head = mark.head();
        return Bukkit.getWorld(mark.world()).getBlockAt(head.x(), head.y(), head.z());
    }
}
