package dev.hallonia.spike.paper.home;

import dev.hallonia.spike.core.Arrival;
import dev.hallonia.spike.core.Ground;
import dev.hallonia.spike.core.Standing;
import dev.hallonia.spike.core.StandingPlace;
import dev.hallonia.spike.paper.owner.Locations;
import dev.hallonia.spike.paper.owner.Owner;
import java.util.Optional;
import java.util.function.Supplier;

/**
 * Coming back after dying: the try the core's {@link Arrival} is aimed at ({@link Arrival#aimAt}), at the owner's
 * respawn point or the world's spawn ({@link Home}), which only Paper reads. Where it waits is named as it is tried, so
 * a respawn point set or lost meanwhile is named; the words of both its lines are the core's
 * ({@link Arrival#waitingAt}). The return tries once in {@link dev.hallonia.spike.core.Resurrection#TRY_EVERY_TICKS}
 * ticks, with no limit, for as long as there is no ground at its home (known issue HAL-DEF-18).
 */
public final class HomeArrival {
    private HomeArrival() {
    }

    /**
     * Each try: beside the owner as they are now, if they are away from home, else the nearest standing place to their
     * home, as the try's one answer ({@link ReturnPlace#last}, set by the enemy question that opens every try) has it.
     */
    public static Supplier<Arrival.Attempt> tries(String name, Owner owner, ReturnPlace place, Ground ground) {
        return () -> {
            ReturnPlace.Place now = place.last();
            if (now.isBesideTheOwner()) {
                return Arrival.besideOwnerTry(name, ground, owner);
            }
            Home home = now.home();
            return Arrival.waitingAt(name, home.called(), nearest(ground, home));
        };
    }

    /**
     * The nearest standing place to the home; empty if there is none, or if the home's world is not loaded, which is
     * not looked up by name: a place whose world has gone has no ground.
     *
     * @platform.paper home-world-loaded: Location#isWorldLoaded first; the world is not loaded to look. Tested headless.
     */
    private static Optional<Standing> nearest(Ground ground, Home home) {
        if (!home.at().isWorldLoaded()) {
            return Optional.empty();
        }
        return StandingPlace.nearest(ground, Locations.standing(home.at()));
    }
}
