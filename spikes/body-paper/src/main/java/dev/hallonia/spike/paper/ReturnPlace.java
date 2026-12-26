package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.Position;
import dev.hallonia.spike.core.ReturnRule;
import java.util.Optional;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;

/**
 * Where a dead companion comes back in this try, from where its owner is at this moment ({@link ReturnRule}): at their
 * home ({@link Home}) or beside them. Reads the game for the rule and loads nothing to do it: how far home is comes
 * from where the respawn point is held ({@link Owner#respawnPointPlace}) or the world's spawn, never from
 * {@link Home#of}, which may load the home's chunk and is asked only where the return is at home.
 */
final class ReturnPlace {
    /** What the owner hears for a place beside them, where a home's name stands: "your side". */
    static final String BESIDE_THE_OWNER = "your side";

    private ReturnPlace() {
    }

    /**
     * @platform.paper owner-dimension: World#getEnvironment, NETHER or THE_END for the Nether and the End; a custom
     *     dimension is not "away" by itself. Tested headless in the normal world only.
     * @platform.neoforge owner-dimension: ServerLevel#dimension() compared with Level.NETHER and Level.END. Not built.
     */
    static ReturnRule.Where where(Owner owner) {
        Location at = owner.location();
        World world = at.getWorld();
        if (world == null) {
            // An owner's place with no world has nothing to measure from: home, as it was.
            return ReturnRule.Where.HOME;
        }
        boolean inNetherOrEnd = world.getEnvironment() == World.Environment.NETHER
                || world.getEnvironment() == World.Environment.THE_END;
        return ReturnRule.of(owner.isDead(), inNetherOrEnd, Locations.position(at), homeToMeasure(owner));
    }

    /** The respawn point's place or the world's spawn, read without loading; empty if its world is not loaded. */
    private static Optional<Position> homeToMeasure(Owner owner) {
        Location home = owner.respawnPointPlace().orElseGet(() -> Bukkit.getWorlds().getFirst().getSpawnLocation());
        return home.isWorldLoaded() ? Optional.of(Locations.position(home)) : Optional.empty();
    }

    /** The place the owner is told of: their side, or what their home is called. */
    static String called(Owner owner) {
        return where(owner) == ReturnRule.Where.BESIDE_THE_OWNER ? BESIDE_THE_OWNER : Home.of(owner).called();
    }
}
