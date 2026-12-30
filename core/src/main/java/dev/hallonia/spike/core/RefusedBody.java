package dev.hallonia.spike.core;

import java.util.Optional;
import java.util.function.Consumer;

/**
 * What is said while the world refuses a companion's body ({@link BodyMaker#make} answers empty): one line in the log
 * and one to the owner for a run of refusals, however many tries it takes, and the same line as the answer to a word
 * typed meanwhile. When the next body is tried is {@link RemakeBackoff}'s; this class only holds what was said. No game
 * types.
 */
final class RefusedBody {
    /** Logged once for a run of refusals. */
    static final String LOG_LINE = "body refused: something on this server, probably a plugin or a mod, cancelled its"
            + " spawn; that is not supported; tries again, longer each time, up to "
            + RemakeBackoff.LONGEST_WAIT_TICKS / GameTime.TICKS_PER_SECOND + " seconds";

    private final String name;
    private final Owner owner;
    private final Consumer<String> say;
    /** Whether the last try for a body was refused, so that this is why there is none. */
    private boolean isWhy;
    /** Whether this run of refusals is in the log and its owner has heard of it. */
    private boolean told;
    /** Ticks in a row the body that stands has been found in the world. */
    private int ticksStayed;

    RefusedBody(String name, Owner owner, Consumer<String> say) {
        this.name = name;
        this.owner = owner;
        this.say = say;
    }

    /** A try of the companion's own was refused: told if this run of refusals has not been. */
    void refused() {
        isWhy = true;
        if (!told) {
            tellBoth();
        }
    }

    /** A try their owner has just asked for was refused: the owner is answered each time, the log is told once. */
    void refusedOnCome() {
        isWhy = true;
        if (told) {
            owner.tell(JoinLines.bodyRefused(name));
        } else {
            tellBoth();
        }
    }

    private void tellBoth() {
        told = true;
        say.accept(LOG_LINE);
        owner.tell(JoinLines.bodyRefused(name));
    }

    /**
     * A new body stands, or the last try found no place for one: a refusal is no longer why there is none. How long a
     * body stays is counted anew.
     */
    void isNoLongerWhy() {
        isWhy = false;
        ticksStayed = 0;
    }

    /**
     * Call on each tick a live body is found in the world. The count is its own, as a death or a real unload ends
     * {@link RemakeBackoff}'s run before the next body has stayed.
     */
    void stayedATick() {
        ticksStayed++;
        if (ticksStayed == RemakeBackoff.STAYED_TICKS) {
            startOver();
        }
    }

    /** A body has stayed, or the companion is put away: the next refusal is told again. */
    void startOver() {
        isWhy = false;
        told = false;
    }

    /** The owner's line, while a refusal is why there is no body. */
    Optional<String> line() {
        return isWhy ? Optional.of(JoinLines.bodyRefused(name)) : Optional.empty();
    }
}
