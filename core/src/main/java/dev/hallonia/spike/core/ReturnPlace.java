package dev.hallonia.spike.core;

import java.util.Optional;

/**
 * Where a dead companion comes back in a try, from where its owner is at that moment ({@link ReturnRule}): at their
 * home ({@link Home}) or beside them. A try resolves one home with one lookup ({@link #decide}, which may load the
 * home's chunk, as in #414) and measures from that same home; the enemy question, the ground and the arrival of the
 * same try, and the lines told after it, read that one answer ({@link #last}) and look nothing up. The owner in the
 * Nether or the End needs no home question at all.
 */
final class ReturnPlace {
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

    private final ReturnWorld world;
    private Place last;

    ReturnPlace(ReturnWorld world) {
        this.world = world;
    }

    /** The answer for a new try, looked up now and kept as {@link #last}. */
    Place decide() {
        last = resolve();
        return last;
    }

    /** The answer of the latest try, with no lookup; a new one if there has been none. */
    Place last() {
        return last != null ? last : decide();
    }

    private Place resolve() {
        Optional<Position> ownerAt = world.ownerAt();
        if (ownerAt.isEmpty()) {
            // An owner's place with no world has nothing to measure from: home, as it was.
            return new Place(Home.of(world));
        }
        boolean dead = world.isOwnerDead();
        boolean inNetherOrEnd = world.isOwnerInNetherOrEnd();
        if (!dead && inNetherOrEnd) {
            return Place.beside();
        }
        Home home = Home.of(world);
        return ReturnRule.of(dead, inNetherOrEnd, ownerAt.get(), home.position()) == ReturnRule.Where.BESIDE_THE_OWNER
                ? Place.beside() : new Place(home);
    }
}
