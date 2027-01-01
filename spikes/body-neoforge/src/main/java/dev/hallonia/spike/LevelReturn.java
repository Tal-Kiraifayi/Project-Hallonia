package dev.hallonia.spike;

import dev.hallonia.spike.core.Facing;
import dev.hallonia.spike.core.Home;
import dev.hallonia.spike.core.MonsterClearance;
import dev.hallonia.spike.core.OwnerSeat;
import dev.hallonia.spike.core.Position;
import dev.hallonia.spike.core.ReturnWorld;
import dev.hallonia.spike.core.Standing;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.LevelData;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * What a dead companion's return asks of the server ({@link ReturnWorld}), for the owner in one seat: the login that
 * holds it now, asked afresh each time. The rules are the core's (its {@code Respawn}).
 *
 * @param server the server whose levels are asked
 * @param seat the owner of the companion that returns
 * @platform.neoforge death-return: Built: the companion comes back at their owner's respawn point or the world's spawn,
 *     or beside their owner when the owner is more than 128 blocks from it or in the Nether or the End, in a new body
 *     at full health, fed, and wearing what its owner's pack holds (Tested headless in GitHub run 53094152712:
 *     hunger_after_return, pack_kept_over_its_death).
 *     Tested headless
 *     (GitHub run 53079240361), with a kit in the place of the pack: back at a bed with full health, the kit on and
 *     nothing dropped, at the world's spawn, and beside an owner far off or in the End. An owner in the Nether and an
 *     anchor are not run: Hypothesis.
 * @platform.neoforge home-world-loaded: No home is in a level that is not loaded: such a respawn point is none
 *     (PlayerOwner, as the game has it), and the world's spawn falls back to the overworld, which is always loaded.
 *     Read (26.3 source).
 */
record LevelReturn(MinecraftServer server, OwnerSeat<ModOwner> seat) implements ReturnWorld {
    private static final String NETHER = Levels.nameOf(Level.NETHER);
    private static final String END = Levels.nameOf(Level.END);

    @Override
    public boolean isOwnerDead() {
        return seat.login().isDead();
    }

    /**
     * @platform.neoforge owner-dimension: The owner's level by its dimension id, Level.NETHER or Level.END; a custom
     *     dimension is not "away" by itself, as on Paper. Tested headless for the End
     *     (session_owner_goes_to_the_end_in_its_return, GitHub run 53079240361); the Nether and a custom dimension are
     *     not
     *     run: Hypothesis.
     */
    @Override
    public boolean isOwnerInNetherOrEnd() {
        String world = seat.position().world();
        return world.equals(NETHER) || world.equals(END);
    }

    /** Never empty: a player's place always has a level. */
    @Override
    public Optional<Position> ownerAt() {
        return Optional.of(seat.position());
    }

    @Override
    public Optional<Home> respawnPoint() {
        return seat.login().respawnPoint();
    }

    /**
     * The middle of the spawn's block, as the game puts an entity there. Reading it loads no chunk.
     *
     * @platform.neoforge world-spawn: MinecraftServer#getRespawnData and #findRespawnDimension (its level, or the
     *     overworld if that is not loaded): where a player without a respawn point comes back, before the game spreads
     *     players round it. Since 26.1 that may be another dimension than the overworld; Paper's note reads the first
     *     world's. Tested headless for the overworld's spawn (session_return_at_the_worlds_spawn, GitHub run
     *     53079240361);
     *     a spawn in another dimension is not run: Hypothesis.
     */
    @Override
    public Optional<Standing> worldSpawn() {
        LevelData.RespawnData spawn = server.getRespawnData();
        ServerLevel level = server.findRespawnDimension();
        BlockPos at = spawn.pos();
        return Optional.of(new Standing(new Position(Levels.nameOf(level), at.getX() + 0.5, at.getY(), at.getZ() + 0.5),
                new Facing(spawn.yaw(), spawn.pitch())));
    }

    /** Only what is loaded there is seen, and nothing is loaded to look, as on Paper. */
    @Override
    public boolean isMonsterNear(Position at) {
        double across = 2 * MonsterClearance.BLOCKS;
        AABB near = AABB.ofSize(new Vec3(at.x(), at.y(), at.z()), across, across, across);
        return Levels.named(server, at.world())
                .map(level -> !level.getEntities((Entity) null, near, LevelReturn::isLivingMonster).isEmpty())
                .orElse(false);
    }

    private static boolean isLivingMonster(Entity entity) {
        return entity instanceof Enemy && entity.isAlive();
    }
}
