package dev.hallonia.spike.paper.home;

import dev.hallonia.spike.core.Position;
import dev.hallonia.spike.core.ReturnRule;
import dev.hallonia.spike.paper.owner.Locations;
import dev.hallonia.spike.paper.owner.Owner;
import java.util.Optional;
import org.bukkit.Location;
import org.bukkit.World;

/**
 * Where a dead companion comes back in a try, from where its owner is at that moment ({@link ReturnRule}): at their home
 * ({@link Home}, the place it would come back today) or beside them. A try resolves one home with one lookup
 * ({@link #decide}, which may load the home's chunk, as in #414) and measures from that same home; the enemy question,
 * the ground and the arrival of the same try, and the lines told after it, read that one answer ({@link #last}) and look
 * nothing up. The owner in the Nether or the End needs no home question at all.
 */
public final class ReturnPlace {
    /** What the owner hears for a place beside them, where a home's name stands: "your side". */
    static final String BESIDE_THE_OWNER = "your side";

    /** The answer of one try: beside the owner, or at this home. */
    record Place(Home home) {
        static Place beside() {
            return new Place(null);
        }

        boolean isBesideTheOwner() {
            return home == null;
        }

        String called() {
            return isBesideTheOwner() ? BESIDE_THE_OWNER : home.called();
        }
    }

    private final Owner owner;
    private Place last;

    public ReturnPlace(Owner owner) {
        this.owner = owner;
    }

    /**
     * The answer for a new try, looked up now and kept as {@link #last}.
     *
     * @platform.paper owner-dimension: World#getEnvironment, NETHER or THE_END for the Nether and the End; a custom
     *     dimension is not "away" by itself. Tested headless in the normal world only.
     * @platform.neoforge owner-dimension: ServerLevel#dimension() compared with Level.NETHER and Level.END. Not built.
     */
    Place decide() {
        last = resolve();
        return last;
    }

    /** The answer of the latest try, with no lookup; a new one if there has been none. */
    Place last() {
        return last != null ? last : decide();
    }

    private Place resolve() {
        Location at = owner.location();
        World world = at.getWorld();
        if (world == null) {
            // An owner's place with no world has nothing to measure from: home, as it was.
            return new Place(Home.of(owner));
        }
        boolean dead = owner.isDead();
        boolean inNetherOrEnd = world.getEnvironment() == World.Environment.NETHER
                || world.getEnvironment() == World.Environment.THE_END;
        if (!dead && inNetherOrEnd) {
            return Place.beside();
        }
        Home home = Home.of(owner);
        Optional<Position> measured = home.at().isWorldLoaded()
                ? Optional.of(Locations.position(home.at())) : Optional.empty();
        return ReturnRule.of(dead, inNetherOrEnd, Locations.position(at), measured) == ReturnRule.Where.BESIDE_THE_OWNER
                ? Place.beside() : new Place(home);
    }
}
