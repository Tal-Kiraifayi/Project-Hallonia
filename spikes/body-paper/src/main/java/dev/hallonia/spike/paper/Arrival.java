package dev.hallonia.spike.paper;

import java.util.function.Consumer;
import org.bukkit.Location;

/**
 * Putting a companion's body beside its owner, or waiting until it can be: the place comes from
 * {@link StandingPlace}. While there is none, the owner is told once, and it tries again every second.
 * Being placed ends the wait, so a later wait is told again.
 */
final class Arrival {
    private static final int RETRY_TICKS = 20;
    static final String WAITING = " is waiting: there is no ground under you it can stand on.";

    private final Owner owner;
    private final Consumer<String> say;
    private boolean waiting;
    private int ticksToRetry;

    Arrival(Owner owner, Consumer<String> say) {
        this.owner = owner;
        this.say = say;
    }

    /** Call every tick the body should be placed: a place to put it now, or null while it waits. */
    Location place() {
        if (ticksToRetry > 0) {
            ticksToRetry--;
            return null;
        }
        return placeNow();
    }

    /** Looks for a place at once, whatever the wait: for an order the owner has just given. */
    Location placeNow() {
        Location place = StandingPlace.besideOwner(owner);
        if (place != null) {
            waiting = false;
            ticksToRetry = 0;
            return place;
        }
        ticksToRetry = RETRY_TICKS - 1;
        if (!waiting) {
            waiting = true;
            say.accept("waiting: no ground beside its owner to stand on");
            owner.tell(DemoCompanion.NAME + WAITING);
        }
        return null;
    }
}
