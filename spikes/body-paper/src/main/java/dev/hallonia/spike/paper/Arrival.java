package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.Ground;
import dev.hallonia.spike.core.JoinRule;
import dev.hallonia.spike.core.StandingPlace;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Supplier;
import org.bukkit.Location;

/**
 * Putting a companion's body somewhere, or waiting until it can be: the place comes from {@link StandingPlace}.
 * Where the companion is aimed depends on why they are being put. In play they are put beside their owner only by
 * {@code /companion come} (owner, 2026-12-05, asked which arrivals may still place their companion beside them: "Only
 * on /companion come"); that ruling is about play, and joining is the Epic 0 design's decision 38 (owner, 2026-12-08:
 * "companions tbh should be at this minion level and cohort level just appearing at login if you are using the mod,
 * within 1 chunk"; of the earlier ruling, "I didn't want them constantly moving to in front of me no matter what was
 * happening during the early tests"):
 * <ul>
 *   <li>Beside their owner: {@code /companion come}, at once ({@link #placeNow}), and {@code /companion fresh}, an
 *       operator's test command, which makes them as new.</li>
 *   <li>Joining: where the core's rule of decision 38 says ({@link JoinRule}), each place it names in its order: where
 *       their body stood when their owner left, or the nearest standing place to it, only when that is within 16
 *       blocks of their owner and the owner was away for less than the expiry; beside their owner; the nearest
 *       standing place within 16 blocks of them. A place found is taken only if it is within 16 blocks of where the
 *       owner is at that try.</li>
 *   <li>Coming back after dying: at their owner's respawn point or the world's spawn ({@link Home}).</li>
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
    /** The server's loaded worlds, where every place is looked for. */
    private static final Ground GROUND = new WorldGround();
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

    /**
     * Joining: the next body goes to the first of the places the join rule names, in its order, with ground to stand on
     * ({@link JoinRule.Aim#tries}); {@code keptPlace} is where their body stood when their owner left, if the rule
     * names it. With none, the companion waits, tries again every second, and their owner is told once, with the line
     * for no ground beside them.
     */
    void aimOnJoining(List<JoinRule.Place> tries, Optional<Location> keptPlace) {
        aim(() -> new Attempt(firstOf(tries, keptPlace), waitingLine(name),
                "waiting: no ground beside their owner or within 16 blocks of them"));
    }

    /**
     * The first place found, in the rule's order, that the rule says is within 16 blocks of where the owner is now
     * ({@link JoinRule#withinAChunk}), asked at each try; or null.
     */
    private Location firstOf(List<JoinRule.Place> tries, Optional<Location> keptPlace) {
        JoinRule.Spot ownerAt = JoinRule.Spot.of(owner.position());
        for (JoinRule.Place place : tries) {
            Location found = switch (place) {
                case KEPT_PLACE -> keptPlace.map(Arrival::nearest).orElse(null);
                case BESIDE_THE_OWNER -> besideTheOwner();
                case WITHIN_A_CHUNK_OF_THE_OWNER -> StandingPlace.withinAChunkOf(GROUND,
                        Locations.standing(owner.location())).map(Locations::location).orElse(null);
            };
            if (found != null && JoinRule.withinAChunk(JoinRule.Spot.of(Locations.position(found)), ownerAt)) {
                return found;
            }
        }
        return null;
    }

    /** The next body goes to its owner's respawn point, or the world's spawn. Coming back after dying. */
    void aimHome() {
        aim(() -> {
            Home home = Home.of(owner);
            return new Attempt(nearest(home.at()), waitingAt(name, home.called()), "waiting: no ground at " + home.called());
        });
    }

    /** The next body goes where this one stood when its chunk was unloaded, once the chunk is loaded again. Said nothing. */
    void aimWhereItStood(Location stood) {
        aim(() -> new Attempt(stood.getWorld().isChunkLoaded(stood.getBlockX() >> 4, stood.getBlockZ() >> 4)
                ? nearest(stood) : null, null, null));
    }

    /**
     * The nearest standing place to a spot not at the owner's side ({@link StandingPlace#nearest}); null if there is
     * none, or if the spot's world is not loaded, which is not looked up by name: a place whose world has gone has no
     * ground.
     *
     * @platform.paper home-world-loaded: Location#isWorldLoaded first; the world is not loaded to look. Tested headless.
     */
    private static Location nearest(Location spot) {
        if (!spot.isWorldLoaded()) {
            return null;
        }
        return StandingPlace.nearest(GROUND, Locations.standing(spot)).map(Locations::location).orElse(null);
    }

    /** Where to put the body beside its owner ({@link StandingPlace#besideOwner}); null if there is no standing place. */
    private Location besideTheOwner() {
        return StandingPlace.besideOwner(GROUND, owner).map(Locations::location).orElse(null);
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
        return new Attempt(besideTheOwner(), waitingLine(name), "waiting: no ground beside its owner to stand on");
    }

    private void tell(Attempt tried) {
        say.accept(tried.loggedWhileWaiting());
        owner.tell(tried.toldWhileWaiting());
    }
}
