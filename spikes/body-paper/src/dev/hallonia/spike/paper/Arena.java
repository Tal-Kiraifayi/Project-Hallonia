package dev.hallonia.spike.paper;

import java.util.ArrayList;
import java.util.List;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Mob;

/**
 * A roofed stone platform, far enough from the next one that mobs cannot see across.
 * Offsets (dx, dz) are in blocks from the arena centre; +X is "forward" for the walking checks.
 */
final class Arena {
    static final int FLOOR_Y = 100;
    static final float FACING_PLUS_X = -90.0F;
    static final String COMPANION_TAG = "hallonia_spike_companion";
    private static final int SPACING = 96;
    private static final int HALF_LENGTH = 15;
    private static final int HALF_WIDTH = 6;
    private static final int CENTER_Z = 8;

    final World world;
    private final int centerX;
    private final List<Entity> spawned = new ArrayList<>();

    Arena(World world, int index) {
        this.world = world;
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

    void build() {
        for (int dx = -HALF_LENGTH; dx <= HALF_LENGTH; dx++) {
            for (int dz = -HALF_WIDTH; dz <= HALF_WIDTH; dz++) {
                block(dx, 0, dz, Material.STONE);
                for (int dy = 1; dy <= 4; dy++) {
                    block(dx, dy, dz, Material.AIR);
                }
                block(dx, 5, dz, Material.STONE);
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

    /** dy 0 is the floor, dy 1 is the block an entity stands in. */
    void block(int dx, int dy, int dz, Material material) {
        world.getBlockAt(centerX + dx, FLOOR_Y + dy, CENTER_Z + dz).setType(material);
    }

    double x(double dx) {
        return centerX + 0.5 + dx;
    }

    double z(double dz) {
        return CENTER_Z + 0.5 + dz;
    }

    Mannequin mannequin(double dx, double dz) {
        Mannequin mannequin = world.spawn(at(dx, dz, FACING_PLUS_X), Mannequin.class, false,
                fresh -> fresh.addScoreboardTag(COMPANION_TAG));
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

    void cleanup() {
        spawned.forEach(Entity::remove);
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
