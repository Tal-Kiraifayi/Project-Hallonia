package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.BedMarks;
import dev.hallonia.spike.core.HeldBodies;
import dev.hallonia.spike.paper.body.BodyEntry;
import dev.hallonia.spike.paper.body.Companions;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Item;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Mob;

/**
 * A roofed stone platform, far enough from the next one that mobs cannot see across.
 * Offsets (dx, dz) are in blocks from the arena centre; +X is "forward" for the walking checks.
 */
final class Arena {
    static final int FLOOR_Y = 100;
    static final float FACING_PLUS_X = -90.0F;
    private static final int SPACING = 96;
    private static final int HALF_LENGTH = 15;
    private static final int HALF_WIDTH = 6;
    private static final int CENTER_Z = 8;
    private static final int ROOF_DY = 5;
    /**
     * The world is kept from run to run, and an arena moves along whenever a check is added before it, so what an
     * earlier run left above another arena's roof is cleared when this one is built, up to this height from the floor.
     * The tallest thing that can stand in an arena is a fancy oak from a replanted sapling: sapling at dy 1, plus a
     * trunk of up to 11, plus a crown of 4 (26.1.2 source: {@code TreeFeatures} gives the fancy oak
     * {@code FancyTrunkPlacer(3, 11, 0)} and {@code FancyFoliagePlacer(2, 4, 4)}; {@code FancyTrunkPlacer} puts its
     * highest cluster at {@code treeHeight + 2 - 5}, at most 11). It covers the game-grown oak's own bound of 14
     * ({@code gather_game_grown_tree}).
     */
    private static final int CLEAR_TO_DY = 16;
    /**
     * How far up an arena open to the sky is cleared. A phantom with a target circles round a point 20 to 39 blocks
     * above it (26.3 source: {@code Phantom.PhantomAttackStrategyGoal#setAnchorAboveTarget},
     * {@code above(20 + random.nextInt(20))}), and its circle goes up to 1 block higher still
     * ({@code PhantomCircleAroundAnchorGoal}: {@code -4 + height}, height up to 5). 48 clears all of that.
     */
    private static final int OPEN_SKY_DY = 48;
    /**
     * How far from the middle a loose item of an earlier start is looked for: further than a check standing at the
     * arena's edge counts ({@link ItemCount}, 20 from there), and short of the next arena's floor, 81 away.
     */
    private static final double LEFT_ITEMS_WITHIN = 40.0;

    final World world;
    /** The plugin's one set of held body ids, which the entry rule asks ({@link BodyEntry}). */
    final HeldBodies held;
    /** The plugin's one set of marked beds, which it tells of each chunk ({@link BedMarkUpkeep}). */
    final BedMarks beds;
    private final int centerX;
    private final List<Entity> spawned = new ArrayList<>();

    Arena(World world, int index, HeldBodies held, BedMarks beds) {
        this.world = world;
        this.held = held;
        this.beds = beds;
        this.centerX = index * SPACING + 8;
    }

    void forceChunks(boolean forced) {
        int chunkX = centerX >> 4;
        int chunkZ = CENTER_Z >> 4;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                world.setChunkForceLoaded(chunkX + dx, chunkZ + dz, forced);
            }
        }
    }

    /**
     * True when the server ticks what stands in any of the nine forced chunks. A body made in a chunk before that is in
     * the world but on no tick list: it stands still until the chunk gets there.
     *
     * @platform.paper arena-ready: Chunk#getLoadLevel, which answers with the chunk holder's own status, the one that
     *     decides whether an entity in it is on the tick list (NewChunkHolder.handleFullStatusChange and
     *     ChunkEntitySlices, read in Paper 26.3's classes). It is ENTITY_TICKING only once the chunks up to 2 away are
     *     loaded in full too. Forcing one, and World#getBlockAt, wait for that chunk alone, not for those round it.
     * @platform.neoforge arena-ready: Not built; the mod's arenas are all forced at once and start after a fixed wait.
     */
    boolean isTicking() {
        int chunkX = centerX >> 4;
        int chunkZ = CENTER_Z >> 4;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (loadLevel(chunkX + dx, chunkZ + dz) != Chunk.LoadLevel.ENTITY_TICKING) {
                    return false;
                }
            }
        }
        return true;
    }

    /** How far a chunk is loaded; asking loads nothing. */
    Chunk.LoadLevel loadLevel(int chunkX, int chunkZ) {
        return world.isChunkLoaded(chunkX, chunkZ)
                ? world.getChunkAt(chunkX, chunkZ).getLoadLevel()
                : Chunk.LoadLevel.UNLOADED;
    }

    /**
     * The first entity the arena tracks, if there is one, it is in the world and in the nine forced chunks: one in an
     * area a check holds for itself ({@link HeldArea}) may stand still until that area ticks, which says nothing here.
     */
    Optional<Entity> firstBody() {
        return spawned.stream().limit(1).filter(Entity::isValid).filter(this::isInItsChunks).findFirst();
    }

    private boolean isInItsChunks(Entity entity) {
        Location at = entity.getLocation();
        return Math.abs((at.getBlockX() >> 4) - (centerX >> 4)) <= 1
                && Math.abs((at.getBlockZ() >> 4) - (CENTER_Z >> 4)) <= 1;
    }

    /** What may keep the server from ticking a body, for the run's trace: its chunk, and what it rides. */
    String whyStill(Entity body) {
        int chunkX = body.getLocation().getBlockX() >> 4;
        int chunkZ = body.getLocation().getBlockZ() >> 4;
        return body.getType() + " in chunk " + chunkX + " " + chunkZ + " at " + loadLevel(chunkX, chunkZ)
                + ", isTicking " + body.isTicking() + ", riding " + (body.getVehicle() != null)
                + ", all nine chunks ticking " + isTicking();
    }

    /** What an earlier start left is taken away first, so that no check finds an item that this clearing made. */
    void build() {
        takeEarlierBedsAway();
        for (int dx = -HALF_LENGTH; dx <= HALF_LENGTH; dx++) {
            for (int dz = -HALF_WIDTH; dz <= HALF_WIDTH; dz++) {
                block(dx, 0, dz, Material.STONE);
                for (int dy = 1; dy < ROOF_DY; dy++) {
                    block(dx, dy, dz, Material.AIR);
                }
                block(dx, ROOF_DY, dz, Material.STONE);
                for (int dy = ROOF_DY + 1; dy <= CLEAR_TO_DY; dy++) {
                    block(dx, dy, dz, Material.AIR);
                }
            }
        }
    }

    /**
     * The beds an earlier start of the kept world left here, and the loose bed items its own clearing made. A bed's
     * halves go without updates: cleared one by one with them, the foot first, the head finds its foot gone and drops a
     * bed, one more for each start.
     */
    private void takeEarlierBedsAway() {
        world.getNearbyEntitiesByType(Item.class, at(0, 0, 0.0F), LEFT_ITEMS_WITHIN,
                item -> Tag.ITEMS_BEDS.isTagged(item.getItemStack().getType())).forEach(Entity::remove);
        for (int dx = -HALF_LENGTH; dx <= HALF_LENGTH; dx++) {
            for (int dz = -HALF_WIDTH; dz <= HALF_WIDTH; dz++) {
                for (int dy = 1; dy <= CLEAR_TO_DY; dy++) {
                    Block block = world.getBlockAt(centerX + dx, FLOOR_Y + dy, CENTER_Z + dz);
                    if (Tag.BEDS.isTagged(block.getType())) {
                        blockWithoutUpdates(block, Material.AIR.createBlockData());
                    }
                }
            }
        }
    }

    /**
     * Takes the roof away and clears the air above the floor up to {@link #OPEN_SKY_DY}, so the arena is under open
     * sky. Only this arena's own columns change; nothing else in the world does.
     */
    void openToTheSky() {
        for (int dx = -HALF_LENGTH; dx <= HALF_LENGTH; dx++) {
            for (int dz = -HALF_WIDTH; dz <= HALF_WIDTH; dz++) {
                for (int dy = ROOF_DY; dy <= OPEN_SKY_DY; dy++) {
                    block(dx, dy, dz, Material.AIR);
                }
            }
        }
    }

    /** One block of water over the whole floor, walled in so it does not flow off the platform. */
    void flood() {
        for (int dx = -HALF_LENGTH; dx <= HALF_LENGTH; dx++) {
            for (int dz = -HALF_WIDTH; dz <= HALF_WIDTH; dz++) {
                boolean edge = Math.abs(dx) == HALF_LENGTH || Math.abs(dz) == HALF_WIDTH;
                block(dx, 1, dz, edge ? Material.STONE : Material.WATER);
            }
        }
    }

    void floor(Material material) {
        for (int dx = -HALF_LENGTH; dx <= HALF_LENGTH; dx++) {
            for (int dz = -HALF_WIDTH; dz <= HALF_WIDTH; dz++) {
                block(dx, 0, dz, material);
            }
        }
    }

    /**
     * Whether a place in the world is nearer to this arena than to any other, along the row they stand in. Checks run
     * side by side and a listener hears the whole server: this tells what happened at a check's own place, or to a
     * companion that walked off it, from what the others do.
     */
    boolean isNearestTo(Block block) {
        int dx = block.getX() - centerX;
        return block.getWorld().equals(world) && dx >= -SPACING / 2 && dx < SPACING / 2;
    }

    /** Whether a block is the arena's own: its floor, its roof, or in the room between them. */
    static boolean isItsOwn(int dx, int dy, int dz) {
        return Math.abs(dx) <= HALF_LENGTH && dy >= 0 && dy <= ROOF_DY && Math.abs(dz) <= HALF_WIDTH;
    }

    /** dy 0 is the floor, dy 1 is the block an entity stands in. */
    void block(int dx, int dy, int dz, Material material) {
        world.getBlockAt(centerX + dx, FLOOR_Y + dy, CENTER_Z + dz).setType(material);
    }

    /**
     * Sets one block, by command, without the block updates a placement sends: nothing round it reacts, and the block
     * itself is not asked whether it can stay (a bush or a door half with nothing under it, fire on stone, water that
     * would flow). Offsets as for {@link #block}. Returns the block set.
     *
     * @platform.paper arena-without-updates: Block#setBlockData(data, false), no physics for the block or round it.
     *     Tested headless (the way_terrain_ checks of WayTerrainRuleChecks). The mod's half is beside its own Arena.
     */
    Block blockWithoutUpdates(int dx, int dy, int dz, BlockData data) {
        return blockWithoutUpdates(world.getBlockAt(centerX + dx, FLOOR_Y + dy, CENTER_Z + dz), data);
    }

    /**
     * The same, for a block given by the world's own coordinates, such as one under the arena that its offsets do not
     * reach (the arena-without-updates note above).
     */
    Block blockWithoutUpdates(Block block, BlockData data) {
        block.setBlockData(data, false);
        return block;
    }

    double x(double dx) {
        return centerX + 0.5 + dx;
    }

    double z(double dz) {
        return CENTER_Z + 0.5 + dz;
    }

    /** A bare mannequin with the companion's tag, held as the plugin's maker holds its bodies, so it enters. */
    Mannequin mannequin(double dx, double dz) {
        Mannequin mannequin = world.spawn(at(dx, dz, FACING_PLUS_X), Mannequin.class, false, fresh -> {
            held.add(fresh.getUniqueId());
            Companions.mark(fresh);
        });
        spawned.add(mannequin);
        return mannequin;
    }

    /** Spawns without the game's random spawn extras (baby, jockey, random gear). */
    <T extends Mob> T mob(Class<T> type, double dx, double dz) {
        return mob(type, dx, dz, false);
    }

    <T extends Mob> T mob(Class<T> type, double dx, double dz, boolean withSpawnExtras) {
        T mob = world.spawn(at(dx, dz, 90.0F), type, withSpawnExtras, fresh -> fresh.setRemoveWhenFarAway(false));
        spawned.add(mob);
        return mob;
    }

    /** Removes what the arena tracked, and drops their ids from the held set. */
    void cleanup() {
        beds.posts().releaseWithin(world.getName(), centerX - HALF_LENGTH, centerX + HALF_LENGTH,
                CENTER_Z - HALF_WIDTH, CENTER_Z + HALF_WIDTH);
        spawned.forEach(Entity::remove);
        spawned.forEach(entity -> held.drop(entity.getUniqueId()));
        spawned.clear();
    }

    /** Tracks an entity a check spawned itself, so cleanup removes it. */
    <T extends Entity> T track(T entity) {
        spawned.add(entity);
        return entity;
    }

    Location at(double dx, double dz, float yaw) {
        return new Location(world, x(dx), FLOOR_Y + 1, z(dz), yaw, 0.0F);
    }
}
