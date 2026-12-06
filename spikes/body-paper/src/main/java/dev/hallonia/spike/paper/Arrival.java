package dev.hallonia.spike.paper;

import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.Supplier;
import org.bukkit.Location;

/**
 * Putting a companion's body somewhere, or waiting until it can be: the place comes from {@link StandingPlace}.
 * Where it is aimed depends on why it is being put (owner, 2026-12-05, asked which arrivals may still place it
 * beside them: "Only on /companion come"):
 * <ul>
 *   <li>Beside its owner: {@code /companion come}, at once ({@link #placeNow}), and {@code /companion fresh}, an
 *       operator's test command, which makes it as new.</li>
 *   <li>Joining: where its body last stood when its owner left, or the nearest standing place to it; with none,
 *       at its owner's respawn point or the world's spawn ({@link Home}).</li>
 *   <li>Coming back after dying: at its owner's respawn point or the world's spawn.</li>
 *   <li>Its body unloaded with its chunk: where it stood, once that chunk is loaded again. Nothing is said: it
 *       has not gone anywhere.</li>
 * </ul>
 * While there is no place, the owner is told once, and it tries again every second. Being placed ends the wait,
 * so a later wait is told again.
 */
final class Arrival {
    private static final int RETRY_TICKS = 20;
    static final String WAITING = " is waiting: there is no ground under you it can stand on.";
    /** Filled with where: "your bed", "the world's spawn", "where it stood". */
    static final String WAITING_AT = " is waiting: there is no ground it can stand on at %s.";

    /** Where the next body goes, and what is said while there is no place there. */
    private record Aim(Supplier<Location> place, String toldWhileWaiting, String loggedWhileWaiting) {
    }

    private final Owner owner;
    private final Consumer<String> say;
    private Aim aim;
    private boolean waiting;
    private int ticksToRetry;

    Arrival(Owner owner, Consumer<String> say) {
        this.owner = owner;
        this.say = say;
        aimBesideOwner();
    }

    /** The next body goes beside its owner: {@code /companion fresh}. */
    void aimBesideOwner() {
        aim(new Aim(() -> StandingPlace.besideOwner(owner), DemoCompanion.NAME + WAITING, "waiting: no ground beside its owner to stand on"));
    }

    /** The next body goes where it stood when its owner left, or near it; with none, home. Joining. */
    void aimAtLastPlace(Location lastPlace) {
        if (lastPlace == null) {
            aimHome();
            return;
        }
        aim(new Aim(() -> {
            Location there = StandingPlace.nearest(lastPlace);
            return there != null ? there : StandingPlace.nearest(Home.of(owner).at());
        }, waitingAt(Home.of(owner).called()), "waiting: no ground where it stood or at " + Home.of(owner).called()));
    }

    /** The next body goes to its owner's respawn point, or the world's spawn. Coming back after dying. */
    void aimHome() {
        aim(new Aim(() -> StandingPlace.nearest(Home.of(owner).at()), waitingAt(Home.of(owner).called()),
                "waiting: no ground at " + Home.of(owner).called()));
    }

    /** The next body goes where this one stood when its chunk was unloaded, once the chunk is loaded again. Said nothing. */
    void aimWhereItStood(Location stood) {
        aim(new Aim(() -> stood.getWorld().isChunkLoaded(stood.getBlockX() >> 4, stood.getBlockZ() >> 4) ? StandingPlace.nearest(stood) : null,
                null, null));
    }

    private void aim(Aim next) {
        aim = next;
        waiting = false;
        ticksToRetry = 0;
    }

    private static String waitingAt(String where) {
        return DemoCompanion.NAME + String.format(Locale.ROOT, WAITING_AT, where);
    }

    /** Call every tick the body should be placed: a place to put it now, or null while it waits. */
    Location place() {
        if (ticksToRetry > 0) {
            ticksToRetry--;
            return null;
        }
        return placeAt(aim);
    }

    /** Beside its owner at once, whatever the wait: {@code /companion come}, an order the owner has just given. */
    Location placeNow() {
        return placeAt(new Aim(() -> StandingPlace.besideOwner(owner), DemoCompanion.NAME + WAITING,
                "waiting: no ground beside its owner to stand on"));
    }

    private Location placeAt(Aim tried) {
        Location place = tried.place().get();
        if (place != null) {
            waiting = false;
            ticksToRetry = 0;
            return place;
        }
        ticksToRetry = RETRY_TICKS - 1;
        if (!waiting && tried.toldWhileWaiting() != null) {
            waiting = true;
            say.accept(tried.loggedWhileWaiting());
            owner.tell(tried.toldWhileWaiting());
        }
        return null;
    }
}
