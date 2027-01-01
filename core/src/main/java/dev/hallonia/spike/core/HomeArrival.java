package dev.hallonia.spike.core;

import java.util.function.Supplier;

/**
 * Coming back after dying: the try {@link Arrival} is aimed at ({@link Arrival#aimAt}), at the owner's
 * respawn point or the world's spawn ({@link Home}), or beside them. Where it waits is named as it is tried, so
 * a respawn point set or lost meanwhile is named; the words of both its lines are
 * {@link Arrival#waitingAt}'s. The return tries once in {@link Resurrection#TRY_EVERY_TICKS}
 * ticks, with no limit, for as long as there is no ground at its home (known issue HAL-DEF-18).
 */
final class HomeArrival {
    private HomeArrival() {
    }

    /**
     * Each try: beside the owner as they are now, if they are away from home, else the nearest standing place to their
     * home, as the try's one answer ({@link ReturnPlace#last}, set by the enemy question that opens every try) has it.
     * None if there is none there, or if the home's world is not loaded, which is not looked up by name: a place whose
     * world has gone has no ground.
     */
    static Supplier<Arrival.Attempt> tries(String name, Owner owner, ReturnPlace place, Ground ground) {
        return () -> {
            ReturnPlace.Place now = place.last();
            if (now.isBesideTheOwner()) {
                return Arrival.besideOwnerTry(name, ground, owner);
            }
            Home home = now.home();
            return Arrival.waitingAt(name, home.called(), home.at().flatMap(at -> StandingPlace.nearest(ground, at)));
        };
    }
}
