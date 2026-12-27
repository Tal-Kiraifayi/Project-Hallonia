package dev.hallonia.spike.core;

import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/**
 * A dead companion's return, with no game class: the countdown, what holds the return when it ends, and which of the
 * owner's parts ({@link DeathLines}) is told when. The game side says whether a monster is near the place it comes back
 * and puts the body there; this says when to ask and what follows.
 *
 * <p>The rules: it comes back when its countdown ends, unless a monster is near that place or there is no ground there,
 * and then on the first tick neither holds it. Its owner being dead does not hold it (the owner, 2026-12-07: "So why
 * not resurrect the companions while I am dead? That is fine as long as I am still logged into the server"). Each hold
 * is told once, when it begins, and the return once, when it comes (the loop contract, W3; Proposed). Each kind of hold
 * is told once for each death, as the hold by a monster was logged once for each death before. So is a try that throws:
 * the first throw of a death goes on to the caller, and a later one of that death only means no return yet, with a line
 * in the log if its cause is a new one (issue 432).
 */
public final class Resurrection {
    /** 5 seconds of game ticks: a respawned companion's wait, Hallonia's own number. */
    public static final int COUNTDOWN_TICKS = 100;

    /**
     * How often, in ticks, a return that waits tries to come back: once a second, the rhythm
     * {@link Arrival#RETRY_TICKS} keeps for a place with no ground, which it replaces here (the return asks
     * {@link Arrival#placeAsAsked}), so the
     * two cannot drift apart or add up. A try asks, in one tick, whether a monster is near the place and then for the
     * ground there; the place is the owner's bed, anchor or the world's spawn, which the game may load to answer for,
     * however far the owner is, so no question is asked on every tick of a wait that may last minutes. The first try
     * after the countdown is not delayed.
     */
    public static final int TRY_EVERY_TICKS = 20;

    /** What holds the return once its countdown has ended, and the part its owner is told of it. */
    public enum Hold {
        /** A monster within the clearance of the place it comes back. */
        MONSTERS(DeathLines.monsterNearby),
        /** No ground at that place to put its body on. */
        NO_GROUND(DeathLines.noValidLocation);

        private final DeathLines part;

        Hold(DeathLines part) {
            this.part = part;
        }

        public DeathLines part() {
            return part;
        }
    }

    /** 0 while it has not begun; otherwise the ticks left, held at 1 while the return is held. */
    private int countdown;
    private Hold hold;
    /** Ticks until the next try; 0 means the next tick tries. */
    private int ticksToTryAgain;
    private final Set<Hold> told = EnumSet.noneOf(Hold.class);
    /** How many causes a death tells apart; what throws after that is not logged. */
    static final int MOST_CAUSES = 10;

    /** What the tries of this death have thrown, each cause once ({@link #causeOf}), at most {@link #MOST_CAUSES}. */
    private final Set<String> causes = new HashSet<>();
    private final Consumer<String> say;

    /** @param say the log, for a try that throws for another cause than the tries of that death before it */
    public Resurrection(Consumer<String> say) {
        this.say = say;
    }

    /** True from the first tick dead until it is back. */
    public boolean hasBegun() {
        return countdown > 0;
    }

    /** On the first tick dead: the countdown starts over, and nothing is held or told yet. */
    public void begin() {
        countdown = COUNTDOWN_TICKS;
        hold = null;
        ticksToTryAgain = 0;
        told.clear();
        causes.clear();
    }

    /**
     * One tick after it has begun. When the countdown has ended, it asks whether a monster is near the place, and if none
     * is, tries to come back there. That is one try; while it is held, a try comes once in {@link #TRY_EVERY_TICKS}
     * ticks, the monster question first and then the ground, and between tries neither is asked, so a monster that
     * comes between two tries is met by the next. Gives the part its owner is told this tick: a hold that begins, or
     * the
     * return.
     *
     * <p>A try that throws is no return, and the next try comes when it would. The first throw in a death goes on to
     * the caller; a later one does not, or whoever reports it, with clean ticks between two tries, would report one a
     * second. A later one with a cause new in that death is logged, once for each cause, {@link #MOST_CAUSES} at most.
     *
     * @param monsterNear asked only in a try, once the countdown has ended
     * @param comeBack puts the body back, asked only in a try with no monster near; false if there was no ground there,
     *     to be tried again in the next try
     */
    public Optional<DeathLines> tick(BooleanSupplier monsterNear, BooleanSupplier comeBack) {
        if (countdown > 1) {
            countdown--;
            return Optional.empty();
        }
        if (ticksToTryAgain > 0) {
            ticksToTryAgain--;
            return Optional.empty();
        }
        ticksToTryAgain = TRY_EVERY_TICKS - 1;
        try {
            return oneTry(monsterNear, comeBack);
        } catch (RuntimeException threw) {
            boolean isTheFirst = causes.isEmpty();
            if (causes.size() == MOST_CAUSES || !causes.add(causeOf(threw))) {
                return Optional.empty();
            }
            if (isTheFirst) {
                throw threw;
            }
            // A log that throws changes nothing: the return is tried again all the same.
            new TickParts().run(() -> say.accept("the return threw again, for another cause: " + threw));
            return Optional.empty();
        }
    }

    /** Its class and the line that threw it. Not its message, which may name the new body and so be new at each try. */
    private static String causeOf(RuntimeException threw) {
        StackTraceElement[] trace = threw.getStackTrace();
        return threw.getClass().getName() + (trace.length == 0 ? "" : " at " + trace[0]);
    }

    private Optional<DeathLines> oneTry(BooleanSupplier monsterNear, BooleanSupplier comeBack) {
        // What held the last try holds this one only if this one finds it so, also when it throws.
        hold = null;
        if (monsterNear.getAsBoolean()) {
            return heldBy(Hold.MONSTERS);
        }
        if (!comeBack.getAsBoolean()) {
            return heldBy(Hold.NO_GROUND);
        }
        countdown = 0;
        return Optional.of(DeathLines.resurrectedStatus);
    }

    private Optional<DeathLines> heldBy(Hold now) {
        hold = now;
        return told.add(now) ? Optional.of(now.part()) : Optional.empty();
    }

    /** What holds the return now, if anything. */
    public Optional<Hold> hold() {
        return Optional.ofNullable(hold);
    }

    /**
     * The whole countdown in seconds, rounded up as {@link DeathLines#clock} rounds, so the owner is never told a shorter
     * wait than the countdown runs.
     */
    public static int countdownSeconds() {
        return GameTime.secondsRoundedUp(COUNTDOWN_TICKS);
    }

    /** Ticks left on the countdown; before it has begun, the whole countdown it begins with. */
    public int ticksLeft() {
        return hasBegun() ? countdown : COUNTDOWN_TICKS;
    }

    /**
     * The two parts of the line its owner hears on {@code /companion come} while it is dead: that it is dead, then the
     * time left, or what holds it.
     */
    public List<DeathLines> heardOnCome() {
        return List.of(DeathLines.deathNotice, hold().map(Hold::part).orElse(DeathLines.resurrectTimer));
    }
}
