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
 * While there is no place, the owner is told once where it waits, and it tries again every second; where it waits is
 * worked out afresh on each try, with the place, so a respawn point set or lost meanwhile is named as it is tried, and
 * a wait somewhere else is told again. Being placed ends the wait, so a later wait is told again. {@code /companion
 * come} is an answer of its own: it is told each time it finds no ground, and leaves the wait for the next body as it
 * was.
 */
final class Arrival {
    private static final int RETRY_TICKS = 20;
    private static final String WAITING = " is waiting: there is no ground under you they can stand on.";
    /** Filled with where: "your bed", "your respawn anchor", "your respawn point", "the world's spawn". */
    static final String WAITING_AT = " is waiting: there is no ground they can stand on at %s.";

    /** One try at putting a body: the place, or null, and what is said while there is none, worked out together. */
    private record Attempt(Location place, String toldWhileWaiting, String loggedWhileWaiting) {
    }

    /** The name of the companion it puts, which the lines told while they wait carry. */
    private final String name;
    private final Owner owner;
    private final Consumer<String> say;
    private Supplier<Attempt> aim;
    /** What its owner was told of the wait for the next body; null while nothing has been told since it was aimed or placed. */
    private String toldOfWait;
    private int ticksToRetry;

    Arrival(String name, Owner owner, Consumer<String> say) {
        this.name = name;
        this.owner = owner;
        this.say = say;
        aimBesideOwner();
    }

    /** The next body goes beside its owner: {@code /companion fresh}. */
    void aimBesideOwner() {
        aim(this::besideOwner);
    }

    /** The next body goes where it stood when its owner left, or near it; with none, home. Joining. */
    void aimAtLastPlace(Location lastPlace) {
        if (lastPlace == null) {
            aimHome();
            return;
        }
        aim(() -> {
            Location there = StandingPlace.nearest(lastPlace);
            Home home = Home.of(owner);
            return new Attempt(there != null ? there : StandingPlace.nearest(home.at()), waitingAt(name, home.called()),
                    "waiting: no ground where it stood or at " + home.called());
        });
    }

    /** The next body goes to its owner's respawn point, or the world's spawn. Coming back after dying. */
    void aimHome() {
        aim(() -> {
            Home home = Home.of(owner);
            return new Attempt(StandingPlace.nearest(home.at()), waitingAt(name, home.called()), "waiting: no ground at " + home.called());
        });
    }

    /** The next body goes where this one stood when its chunk was unloaded, once the chunk is loaded again. Said nothing. */
    void aimWhereItStood(Location stood) {
        aim(() -> new Attempt(stood.getWorld().isChunkLoaded(stood.getBlockX() >> 4, stood.getBlockZ() >> 4)
                ? StandingPlace.nearest(stood) : null, null, null));
    }

    private void aim(Supplier<Attempt> next) {
        aim = next;
        toldOfWait = null;
        ticksToRetry = 0;
    }

    /**
     * The waiting line beside the owner, for the companion who has this name: no ground under their owner that they can
     * stand on. Told when a body cannot be put beside the owner, and to an order given before the companion has arrived.
     */
    static String waitingLine(String name) {
        return name + WAITING;
    }

    private static String waitingAt(String name, String where) {
        return name + String.format(Locale.ROOT, WAITING_AT, where);
    }

    /** Call every tick the body should be placed: a place to put it now, or null while it waits. */
    Location place() {
        if (ticksToRetry > 0) {
            ticksToRetry--;
            return null;
        }
        Attempt tried = aim.get();
        if (tried.place() != null) {
            toldOfWait = null;
            return tried.place();
        }
        ticksToRetry = RETRY_TICKS - 1;
        if (tried.toldWhileWaiting() != null && !tried.toldWhileWaiting().equals(toldOfWait)) {
            toldOfWait = tried.toldWhileWaiting();
            tell(tried);
        }
        return null;
    }

    /**
     * Beside its owner at once, whatever the wait: {@code /companion come}, an order the owner has just given. With no
     * ground there its owner is told so, each time they call; the wait for the next body, and its retries, are its own.
     */
    Location placeNow() {
        Attempt tried = besideOwner();
        if (tried.place() == null) {
            tell(tried);
        }
        return tried.place();
    }

    private Attempt besideOwner() {
        return new Attempt(StandingPlace.besideOwner(owner), waitingLine(name), "waiting: no ground beside its owner to stand on");
    }

    private void tell(Attempt tried) {
        say.accept(tried.loggedWhileWaiting());
        owner.tell(tried.toldWhileWaiting());
    }
}
