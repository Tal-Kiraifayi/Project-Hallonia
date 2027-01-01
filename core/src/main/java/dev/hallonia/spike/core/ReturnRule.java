package dev.hallonia.spike.core;

import java.util.Objects;
import java.util.Optional;

/**
 * Where a companion comes back after dying, with no game class: at its owner's home as before, or beside its owner when
 * the owner is adventuring. The owner's rulings: 2026-12-25, "3, when adventuring for now, mechanics can evolve later"
 * (option 3, "Beside you, once safe"); 2026-12-26, what counts as adventuring, "Away from home (Recommended)" ("You're
 * more than a set distance from your bed or respawn point, or in the Nether or the End."); 2026-12-26, the distance,
 * "128 blocks (Recommended)". The owner's place counts, not the companion's.
 *
 * <p>Asked afresh at each try of a waiting return, from where the owner is at that moment. An owner who is dead has no
 * place beside them: the companion comes back at home, as the ruling of 2026-12-07 lets it while its owner is dead.
 * The distance is flat, height not asked, as the limit for keeping up measures ({@link HorizontalDistance}). Exactly
 * 128 blocks is not more than 128. A home in another world than the owner's is further than any distance.
 */
public final class ReturnRule {
    /** The owner's own: farther than this from home is adventuring, in blocks. */
    public static final double AWAY_BEYOND_BLOCKS = 128.0;

    /** Where the companion comes back. */
    public enum Where {
        /** The owner's respawn point, or the world's spawn if there is none. */
        HOME,
        /** Beside the owner, once safe. */
        BESIDE_THE_OWNER
    }

    private ReturnRule() {
    }

    /**
     * @param ownerDead true while the owner is dead, on the respawn screen too
     * @param ownerInNetherOrEnd true if the owner is in the Nether or the End
     * @param owner where the owner is now
     * @param home where home is, if it can be measured: empty for a home whose world is not loaded, which is not
     *     measured and stays home, as it was
     */
    public static Where of(boolean ownerDead, boolean ownerInNetherOrEnd, Position owner,
                           Optional<Position> home) {
        Objects.requireNonNull(owner, "owner");
        Objects.requireNonNull(home, "home");
        if (ownerDead) {
            return Where.HOME;
        }
        if (ownerInNetherOrEnd) {
            return Where.BESIDE_THE_OWNER;
        }
        return home.map(place -> isAway(owner, place) ? Where.BESIDE_THE_OWNER : Where.HOME).orElse(Where.HOME);
    }

    private static boolean isAway(Position owner, Position home) {
        return !owner.world().equals(home.world())
                || HorizontalDistance.between(owner.x(), owner.z(), home.x(), home.z()) > AWAY_BEYOND_BLOCKS;
    }
}
