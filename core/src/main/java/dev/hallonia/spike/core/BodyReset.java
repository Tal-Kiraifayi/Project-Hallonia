package dev.hallonia.spike.core;

import java.util.Objects;
import java.util.Optional;
import java.util.function.Consumer;

/**
 * The end of a companion's tick, counted: clean, or one in which a counted part threw ({@link BodyTrouble}). The tick
 * that reaches the limit for the first time in a trouble gives the companion a new body where it stands
 * ({@link BodyPresence#remakeInPlace}), logs it and tells their owner once ({@link JoinLines#reset}); if that could not
 * be done, or threw, the owner is not told and the log says so. The next time the limit is reached, for a companion
 * that can be replaced, the companion asks to be ({@link SessionMember#asksToBeReplaced}); the session does it. The
 * time after that, and for a companion that cannot be replaced the next time, the log says the tick still throws, once,
 * and nothing else is done. A tick that ends with no body, a dead one or one gone from the world is
 * not counted, so the one new body of a trouble is not used up on a tick that can't be given one.
 *
 * <p>One is kept for one companion, not for a body: a new body does not end the trouble. No game types.
 *
 * @param <B> the body, as the core's rules see it
 */
public final class BodyReset<B extends BodyLife & BodyState> {
    /** Logged when a companion whose tick kept throwing is given a new body where it stood. */
    public static final String RESET_LINE = "its tick kept throwing: it was given a new body where it stood";
    /** Logged when a new body was due and was refused, or making it threw; what threw follows on the same line. */
    public static final String NOT_RESET_LINE =
            "its tick kept throwing: giving it a new body where it stands did not work";
    /** Logged when the tick still throws 100 ticks in a row after its new body; nothing more is done. */
    public static final String STILL_THROWING_LINE =
            "its tick still throws with its new body: nothing more is done about it";

    private final String name;
    private final BodyPresence<B> presence;
    private final Owner owner;
    private final Consumer<String> say;
    private final BodyTrouble trouble;
    /** What is done when a replacement is due; empty for a companion that cannot be replaced. */
    private final Optional<Runnable> askToBeReplaced;

    /**
     * For a companion that cannot be replaced: its second run of throws is only logged, as before a replacement
     * existed. Paper's companion is one until its stage B; stage B removes this constructor.
     */
    public BodyReset(String name, BodyPresence<B> presence, Owner owner, Consumer<String> say) {
        this(name, presence, owner, say, new BodyTrouble(), Optional.empty());
    }

    /**
     * For a companion that can be replaced.
     *
     * @param trouble the trouble of the companion this one replaces, or a new one for a first companion
     * @param askToBeReplaced called once, on the throw that reaches the limit for the second time in a trouble
     */
    public BodyReset(String name, BodyPresence<B> presence, Owner owner, Consumer<String> say, BodyTrouble trouble,
                     Runnable askToBeReplaced) {
        this(name, presence, owner, say, trouble, Optional.of(askToBeReplaced));
    }

    /** For tests, with a smaller limit and run of clean ticks, for a companion that cannot be replaced. */
    BodyReset(String name, BodyPresence<B> presence, Owner owner, Consumer<String> say, BodyTrouble trouble) {
        this(name, presence, owner, say, trouble, Optional.empty());
    }

    private BodyReset(String name, BodyPresence<B> presence, Owner owner, Consumer<String> say, BodyTrouble trouble,
                      Optional<Runnable> askToBeReplaced) {
        this.name = Objects.requireNonNull(name);
        this.presence = presence;
        this.owner = owner;
        this.say = say;
        this.trouble = trouble;
        this.askToBeReplaced = askToBeReplaced;
    }

    /**
     * The end of a tick: {@code threw} is true if a counted part of it threw. A throw from the new body is said, then
     * thrown again, for the tick to report with what else it threw.
     */
    public void count(boolean threw) {
        if (presence.body().filter(body -> body.isInTheWorld() && !body.isDead()).isEmpty()) {
            return;
        }
        if (!threw) {
            trouble.ranClean();
            return;
        }
        switch (trouble.threw()) {
            case NOTHING -> {
            }
            case RESET -> remake();
            case REPLACE -> askToBeReplaced.ifPresentOrElse(Runnable::run, () -> say.accept(STILL_THROWING_LINE));
            case STILL_THROWING -> {
                if (askToBeReplaced.isPresent()) {
                    say.accept(STILL_THROWING_LINE);
                }
            }
        }
    }

    /** The companion died: the count and the trouble are forgotten. */
    public void startOver() {
        trouble.startOver();
    }

    private void remake() {
        boolean remade;
        try {
            remade = presence.remakeInPlace();
        } catch (RuntimeException failed) {
            // Said here too: the tick is in trouble already, so what it throws now is not logged again.
            say.accept(NOT_RESET_LINE + ": " + failed);
            throw failed;
        }
        if (remade) {
            say.accept(RESET_LINE);
            owner.tell(JoinLines.reset(name));
        } else {
            say.accept(NOT_RESET_LINE);
        }
    }
}
