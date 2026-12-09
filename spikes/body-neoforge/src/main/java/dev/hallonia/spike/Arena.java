package dev.hallonia.spike;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.decoration.Mannequin;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * A roofed stone platform, far enough from the next one that mobs cannot see across.
 * Offsets (dx, dz) are in blocks from the arena centre; +X is "forward" for the walking checks.
 */
final class Arena {
    static final int FLOOR_Y = 100;
    static final float FACING_PLUS_X = -90.0F;
    /** The arena runs this many blocks either way from its centre along X, and HALF_WIDTH along Z. */
    static final int HALF_LENGTH = 15;
    static final int HALF_WIDTH = 6;
    /** The roof's height over the floor; the blocks between are the room. */
    static final int ROOF_DY = 5;
    private static final int SPACING = 96;
    private static final int CENTER_Z = 8;

    final ServerLevel level;
    private final int centerX;
    private final List<Entity> spawned = new ArrayList<>();

    Arena(ServerLevel level, int index) {
        this.level = level;
        this.centerX = index * SPACING + 8;
    }

    void forceChunks(boolean forced) {
        int chunkX = centerX >> 4;
        int chunkZ = CENTER_Z >> 4;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                level.setChunkForced(chunkX + dx, chunkZ + dz, forced);
            }
        }
    }

    void build() {
        BlockState stone = Blocks.STONE.defaultBlockState();
        BlockState air = Blocks.AIR.defaultBlockState();
        for (int dx = -HALF_LENGTH; dx <= HALF_LENGTH; dx++) {
            for (int dz = -HALF_WIDTH; dz <= HALF_WIDTH; dz++) {
                block(dx, 0, dz, stone);
                for (int dy = 1; dy < ROOF_DY; dy++) {
                    block(dx, dy, dz, air);
                }
                block(dx, ROOF_DY, dz, stone);
            }
        }
    }

    /** Lays the whole floor in one block. */
    void floor(BlockState state) {
        for (int dx = -HALF_LENGTH; dx <= HALF_LENGTH; dx++) {
            for (int dz = -HALF_WIDTH; dz <= HALF_WIDTH; dz++) {
                block(dx, 0, dz, state);
            }
        }
    }

    /** Whether a block is in the room: over the floor, under the roof and within the arena's sides. */
    static boolean isInRoom(int dx, int dy, int dz) {
        return Math.abs(dx) <= HALF_LENGTH && dy >= 1 && dy < ROOF_DY && Math.abs(dz) <= HALF_WIDTH;
    }

    /** dy 0 is the floor, dy 1 is the block an entity stands in. */
    void block(int dx, int dy, int dz, BlockState state) {
        level.setBlockAndUpdate(new BlockPos(centerX + dx, FLOOR_Y + dy, CENTER_Z + dz), state);
    }

    double x(double dx) {
        return centerX + 0.5 + dx;
    }

    double z(double dz) {
        return CENTER_Z + 0.5 + dz;
    }

    Mannequin mannequin(double dx, double dz, float yaw) {
        return place(EntityTypes.MANNEQUIN, dx, dz, yaw);
    }

    <T extends Mob> T mob(EntityType<T> type, double dx, double dz) {
        T mob = place(type, dx, dz, 90.0F);
        mob.setPersistenceRequired();
        return mob;
    }

    void cleanup() {
        spawned.forEach(Entity::discard);
        spawned.clear();
    }

    private <T extends Entity> T place(EntityType<T> type, double dx, double dz, float yaw) {
        T entity = type.create(level, EntitySpawnReason.COMMAND);
        if (entity == null) {
            throw new IllegalStateException("could not create " + type);
        }
        entity.snapTo(x(dx), FLOOR_Y + 1, z(dz), yaw, 0.0F);
        level.addFreshEntity(entity);
        spawned.add(entity);
        return entity;
    }
}
