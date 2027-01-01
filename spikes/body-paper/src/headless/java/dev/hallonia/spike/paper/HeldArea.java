package dev.hallonia.spike.paper;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.type.Bed;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * A stone floor to the side of an arena, held loaded by the check's own plugin ticket until it lets go, so that a check
 * unloads a companion's area by the scene, never by chance. Conjured by command. {@link #putBack} puts every block it set
 * back to what was there before and lets the chunk go.
 *
 * @platform.paper chunk-unload-by-scene: World#addPluginChunkTicket loads and holds a chunk at the forced ticket's
 *     level, 31; removePluginChunkTicket lets it go. 80 blocks off, an arena's forced chunks 4 chunks away keep it
 *     loaded below full, so its entities stop being tracked (Entity#isValid false) but stay in it; 400 blocks off,
 *     nothing keeps it and it is unloaded outright. Tested headless.
 */
final class HeldArea {
    /** 80 blocks off: 4 chunks from the arena's forced chunks, so the chunk let go stays loaded below full. */
    static final double NEAR = 80.0;
    /** 400 blocks off: 24 chunks from the arenas' forced chunks and 20 from any area at {@link #NEAR}. */
    static final double FAR = 400.0;
    /**
     * The checks' own bound for a body to go once its area is let go: a cap, not a wait. A check goes on as soon as the
     * body is gone, and fails only if it is not gone by then, saying whether the area was still full.
     */
    static final int UNLOAD_WITHIN = 200;
    private static final int FLOOR_HALF = 4;
    private final PutBack putBack = new PutBack();
    private final World world;
    private final Location place;
    private final int chunkX;
    private final int chunkZ;

    private HeldArea(Arena arena, double placeDz) {
        world = arena.world;
        place = arena.at(0, placeDz, Arena.FACING_PLUS_X);
        chunkX = place.getBlockX() >> 4;
        chunkZ = place.getBlockZ() >> 4;
    }

    /** A held floor {@link #NEAR} the arena. */
    static HeldArea besideArena(Arena arena) {
        return at(arena, NEAR);
    }

    /**
     * A held floor {@code placeDz} blocks along +Z from the arena's middle. If building it throws, what it set is put
     * back and the chunk let go before the throw is passed on.
     */
    static HeldArea at(Arena arena, double placeDz) {
        HeldArea area = new HeldArea(arena, placeDz);
        area.hold();
        try {
            area.build();
        } catch (RuntimeException | Error thrown) {
            area.putBack();
            throw thrown;
        }
        return area;
    }

    private void build() {
        for (int dx = -FLOOR_HALF; dx <= FLOOR_HALF; dx++) {
            for (int dz = -FLOOR_HALF; dz <= FLOOR_HALF; dz++) {
                Block floor = place.getBlock().getRelative(dx, -1, dz);
                putBack.record(floor).setType(Material.STONE);
                for (int dy = 0; dy <= 2; dy++) {
                    putBack.record(floor.getRelative(0, dy + 1, 0)).setType(Material.AIR);
                }
            }
        }
    }

    /**
     * A bed on the floor, its foot this far from the middle and its head one block on along +X. {@link #putBack} takes
     * it away with the rest. Returns the head block.
     */
    Block bed(int dx, int dz, boolean occupied) {
        Block head = null;
        for (Bed.Part part : Bed.Part.values()) {
            Bed data = (Bed) Material.RED_BED.createBlockData();
            data.setFacing(BlockFace.EAST);
            data.setPart(part);
            data.setOccupied(occupied);
            Block block = place.getBlock().getRelative(part == Bed.Part.HEAD ? dx + 1 : dx, 0, dz);
            block.setBlockData(data, false);
            head = part == Bed.Part.HEAD ? block : head;
        }
        return head;
    }

    /** Where an owner stands on the floor, facing +X. */
    Location place() {
        return place.clone();
    }

    void hold() {
        world.addPluginChunkTicket(chunkX, chunkZ, JavaPlugin.getPlugin(SpikePlugin.class));
    }

    /**
     * True while the floor's chunk is full: its entities are then in the game's lookup.
     *
     * @platform.paper chunk-full: World#isChunkLoaded is ServerChunkCache#isChunkLoaded, which asks
     *     ChunkHolder#getFullChunkNow, null below full (NewChunkHolder#isFullChunkReady). The chunk's entities are made
     *     accessible in the same NewChunkHolder#handleFullStatusChange step that makes it full, so once this is true they
     *     are found. Read in Paper's source; Tested headless.
     * @platform.neoforge chunk-full: ServerLevel#isPositionEntityTicking or ChunkHolder#getFullChunkNow; not built.
     */
    boolean isFull() {
        return world.isChunkLoaded(chunkX, chunkZ);
    }

    void letGo() {
        world.removePluginChunkTicket(chunkX, chunkZ, JavaPlugin.getPlugin(SpikePlugin.class));
    }

    /**
     * Puts every block it set back to what was there before ({@link PutBack}) and lets the chunk go, whatever putting
     * a block back throws.
     */
    void putBack() {
        hold();
        try {
            putBack.putBack();
        } finally {
            letGo();
        }
    }
}
