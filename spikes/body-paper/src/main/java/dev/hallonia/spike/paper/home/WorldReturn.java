package dev.hallonia.spike.paper.home;

import dev.hallonia.spike.core.Arrival;
import dev.hallonia.spike.core.Ground;
import dev.hallonia.spike.core.Home;
import dev.hallonia.spike.core.Hunger;
import dev.hallonia.spike.core.HungerRules;
import dev.hallonia.spike.core.MonsterClearance;
import dev.hallonia.spike.core.Position;
import dev.hallonia.spike.core.Respawn;
import dev.hallonia.spike.core.ReturnWorld;
import dev.hallonia.spike.core.Standing;
import dev.hallonia.spike.paper.owner.Locations;
import dev.hallonia.spike.paper.owner.Owner;
import java.util.Locale;
import java.util.Optional;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Supplier;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Enemy;

/**
 * What a dead companion's return asks of the server ({@link ReturnWorld}), for one owner, and that return as the
 * plugin's companion has it ({@link #fedReturn}). The rules are the core's ({@link Respawn}).
 *
 * @platform.paper death-return: Built: the companion comes back at their owner's respawn point or the world's spawn, or
 *     beside their owner when the owner is more than 128 blocks from it or in the Nether or the End.
 * @platform.paper home-world-loaded: Location#isWorldLoaded, false for a place with no world or one unloaded since; the
 *     world is not loaded to look. Such a home has no place for the core: no monster is asked about there, and its
 *     return is held as for lack of ground. Tested headless with a place with no world.
 */
public final class WorldReturn implements ReturnWorld {
    private static final double CLEARANCE = MonsterClearance.BLOCKS;
    private final Owner owner;

    private WorldReturn(Owner owner) {
        this.owner = owner;
    }

    /**
     * The return of a companion that comes back fed, as a respawned player does: full food level, 5 saturation.
     *
     * @param letGo as the core's return takes it: run on the first tick dead, with where the next body goes
     * @param newBody as the core's return takes it: spawns the new body, false if there is none yet
     */
    public static Respawn fedReturn(String name, Owner owner, Ground ground, Hunger hunger, Consumer<String> say,
            Consumer<Supplier<Arrival.Attempt>> letGo, BooleanSupplier newBody) {
        return new Respawn(name, owner, new WorldReturn(owner), ground, say, letGo, newBody, () -> {
            hunger.respawn();
            say.accept(String.format(Locale.ROOT, "returned fed: food %d of %d, saturation %.1f",
                    hunger.foodLevel(), HungerRules.MAX_FOOD, hunger.saturation()));
        });
    }

    @Override
    public boolean isOwnerDead() {
        return owner.isDead();
    }

    /**
     * @platform.paper owner-dimension: World#getEnvironment, NETHER or THE_END for the Nether and the End; a custom
     *     dimension is not "away" by itself. Tested headless in the normal world only.
     * @platform.neoforge owner-dimension: ServerLevel#dimension() compared with Level.NETHER and Level.END. Not built.
     */
    @Override
    public boolean isOwnerInNetherOrEnd() {
        World.Environment environment = owner.location().getWorld().getEnvironment();
        return environment == World.Environment.NETHER || environment == World.Environment.THE_END;
    }

    @Override
    public Optional<Position> ownerAt() {
        Location at = owner.location();
        return at.getWorld() == null ? Optional.empty() : Optional.of(Locations.position(at));
    }

    @Override
    public Optional<Home> respawnPoint() {
        return owner.respawnPoint().map(point -> new Home(standingIfLoaded(point.at()), point.called()));
    }

    /**
     * @platform.paper world-spawn: Bukkit.getWorlds().getFirst().getSpawnLocation(), the world a player without a
     *     respawn point comes back in. Tested headless.
     * @platform.neoforge world-spawn: MinecraftServer.overworld().getSharedSpawnPos(). Not built.
     */
    @Override
    public Optional<Standing> worldSpawn() {
        return standingIfLoaded(owner.fallBackSpawn());
    }

    private static Optional<Standing> standingIfLoaded(Location at) {
        return at.isWorldLoaded() ? Optional.of(Locations.standing(at)) : Optional.empty();
    }

    @Override
    public boolean isMonsterNear(Position place) {
        Location at = Locations.location(place);
        return at.isWorldLoaded() && at.getWorld().getNearbyEntities(at, CLEARANCE, CLEARANCE, CLEARANCE).stream()
                .anyMatch(near -> near instanceof Enemy && !near.isDead());
    }
}
