package dev.hallonia.spike.core;

import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Supplier;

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
 *   <li>Coming back after dying: where the home try says ({@link HomeArrival}, {@link #aimAt}): the owner's respawn
 *       point or the world's spawn, or beside an owner who is away from home.</li>
 *   <li>Its body unloaded with its chunk: where it stood, once that chunk is loaded again. Nothing is said: it
 *       has not gone anywhere.</li>
 * </ul>
 * While there is no place, the owner is told once where it waits, and it tries again every second; where it waits is
 * worked out afresh on each try, with the place, so a respawn point set or lost meanwhile is named as it is tried, and
 * a wait somewhere else is told again. Being placed ends the wait, so a later wait is told again. {@code /companion
 * come} is an answer of its own: it is told each time it finds no ground, and leaves the wait for the next body as it
 * was.
 */
public final class Arrival {
    /** Hallonia's own: how often a companion with no place tries again, in ticks: once a second. */
    public static final int RETRY_TICKS = 20;
    private static final String WAITING = " is waiting: there is no ground under you they can stand on.";
    /** Filled with where: "your bed", "your respawn anchor", "your respawn point", "the world's spawn". */
    private static final String WAITING_AT = " is waiting: there is no ground they can stand on at %s.";

    /**
     * One try at putting a body: the place, if there is one, and what is said while there is none, worked out together.
     * Either both lines are there or neither is ({@link #unspoken}).
     */
    public record Attempt(Optional<Standing> place, Optional<String> toldWhileWaiting,
                          Optional<String> loggedWhileWaiting) {
        public Attempt {
            Objects.requireNonNull(place, "place");
            Objects.requireNonNull(toldWhileWaiting, "toldWhileWaiting");
            Objects.requireNonNull(loggedWhileWaiting, "loggedWhileWaiting");
        }

        /** A try that says nothing while it waits: the body has not gone anywhere. */
        public static Attempt unspoken(Optional<Standing> place) {
            return new Attempt(place, Optional.empty(), Optional.empty());
        }

        /** A try whose wait is told to the owner with {@code told} and logged with {@code logged}. */
        public static Attempt waiting(Optional<Standing> place, String told, String logged) {
            return new Attempt(place, Optional.of(told), Optional.of(logged));
        }
    }

    /** The name of the companion it puts, which the lines told while they wait carry. */
    private final String name;
    private final Owner owner;
    private final Ground ground;
    private final Consumer<String> say;
    private Supplier<Attempt> aim;
    /** What its owner was told of the wait for the next body; empty while nothing has been told since it was aimed or placed. */
    private Optional<String> toldOfWait = Optional.empty();
    private int ticksToRetry;

    public Arrival(String name, Owner owner, Ground ground, Consumer<String> say) {
        this.name = name;
        this.owner = owner;
        this.ground = ground;
        this.say = say;
        aimBesideOwner();
    }

    /** The next body goes beside its owner: {@code /companion fresh}. */
    public void aimBesideOwner() {
        aimAt(this::besideOwner);
    }

    /**
     * Joining: the next body goes to the first of the places the join rule names, in its order, with ground to stand on
     * ({@link JoinRule.Aim#tries}); {@code keptPlace} is where their body stood when their owner left, if the rule
     * names it. With none, the companion waits, tries again every second, and their owner is told once, with the line
     * for no ground beside them.
     */
    public void aimOnJoining(List<JoinRule.Place> tries, Optional<Standing> keptPlace) {
        aimAt(() -> Attempt.waiting(firstOf(tries, keptPlace), waitingLine(name),
                "waiting: no ground beside their owner or within " + JoinRule.WITHIN_BLOCKS + " blocks of them"));
    }

    /**
     * The first place found, in the rule's order, that the rule says is within 16 blocks of where the owner is now
     * ({@link JoinRule#withinAChunk}), asked at each try; or empty.
     */
    private Optional<Standing> firstOf(List<JoinRule.Place> tries, Optional<Standing> keptPlace) {
        JoinRule.Spot ownerAt = JoinRule.Spot.of(owner.position());
        for (JoinRule.Place place : tries) {
            Optional<Standing> found = switch (place) {
                case KEPT_PLACE -> keptPlace.flatMap(kept -> StandingPlace.nearest(ground, kept));
                case BESIDE_THE_OWNER -> StandingPlace.besideOwner(ground, owner);
                case WITHIN_A_CHUNK_OF_THE_OWNER ->
                        StandingPlace.withinAChunkOf(ground, new Standing(owner.position(), owner.facing()));
            };
            if (found.isPresent() && JoinRule.withinAChunk(JoinRule.Spot.of(found.get().at()), ownerAt)) {
                return found;
            }
        }
        return Optional.empty();
    }

    /**
     * The next body goes where this one stood when its chunk was unloaded, once the chunk is loaded again. Said nothing.
     * Until then the ground is asked only whether the chunk is loaded: false in a world that is not loaded, so it waits.
     */
    public void aimWhereItStood(Standing stood) {
        aimAt(() -> Attempt.unspoken(ground.isChunkLoadedAt(stood.at())
                ? StandingPlace.nearest(ground, stood) : Optional.empty()));
    }

    /**
     * The next body goes where this try says, asked afresh at each try: the home try after a death
     * ({@link HomeArrival}), whose lines come from {@link #waitingAt}.
     */
    public void aimAt(Supplier<Attempt> tries) {
        aim = tries;
        toldOfWait = Optional.empty();
        ticksToRetry = 0;
    }

    /**
     * The waiting line beside the owner, for the companion who has this name: no ground under their owner that they can
     * stand on. Told when a body cannot be put beside the owner, and to an order given before the companion has arrived.
     */
    public static String waitingLine(String name) {
        return name + WAITING;
    }

    /** The waiting line at a place called {@code where} ("your bed", "the world's spawn"), for this companion. */
    public static String waitingAtLine(String name, String where) {
        return name + String.format(Locale.ROOT, WAITING_AT, where);
    }

    /**
     * A try at a place called {@code where}, with both its lines: the one told ({@link #waitingAtLine}) and the one
     * logged, "waiting: no ground at " and where.
     */
    public static Attempt waitingAt(String name, String where, Optional<Standing> place) {
        return Attempt.waiting(place, waitingAtLine(name, where), "waiting: no ground at " + where);
    }

    /** Call every tick the body should be placed: a place to put it now, or empty while it waits. */
    public Optional<Standing> place() {
        if (ticksToRetry > 0) {
            ticksToRetry--;
            return Optional.empty();
        }
        Attempt tried = aim.get();
        if (tried.place().isPresent()) {
            toldOfWait = Optional.empty();
            return tried.place();
        }
        ticksToRetry = RETRY_TICKS - 1;
        if (tried.toldWhileWaiting().isPresent() && !tried.toldWhileWaiting().equals(toldOfWait)) {
            toldOfWait = tried.toldWhileWaiting();
            tell(tried);
        }
        return Optional.empty();
    }

    /**
     * A try the caller paces itself: made now, whatever is left of the wait between tries, which it ends. The return
     * after a death asks this once in {@link Resurrection#TRY_EVERY_TICKS} ticks, so the retry wait of {@link #place},
     * which counts the calls it gets, is not added to its own.
     */
    public Optional<Standing> placeAsAsked() {
        ticksToRetry = 0;
        return place();
    }

    /**
     * Beside its owner at once, whatever the wait: {@code /companion come}, an order the owner has just given. With no
     * ground there its owner is told so, each time they call; the wait for the next body, and its retries, are its own.
     */
    public Optional<Standing> placeNow() {
        Attempt tried = besideOwner();
        if (tried.place().isEmpty()) {
            tell(tried);
        }
        return tried.place();
    }

    private Attempt besideOwner() {
        return besideOwnerTry(name, ground, owner);
    }

    /**
     * A try at the place beside the owner as it is now, with its two lines for no ground there: the one told
     * ({@link #waitingLine}) and the one logged. Asked afresh at each try by a return that is aimed beside its owner
     * only when the owner is away from home ({@link ReturnRule}).
     */
    public static Attempt besideOwnerTry(String name, Ground ground, Owner owner) {
        return Attempt.waiting(StandingPlace.besideOwner(ground, owner), waitingLine(name),
                "waiting: no ground beside its owner to stand on");
    }

    private void tell(Attempt tried) {
        tried.loggedWhileWaiting().ifPresent(say);
        tried.toldWhileWaiting().ifPresent(owner::tell);
    }
}
