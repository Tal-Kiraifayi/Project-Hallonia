package dev.hallonia.spike.core;

import java.util.List;
import java.util.Optional;

/** What the session ({@link CompanionSession}) asks of one owner's companion; each platform gives its own. */
public interface SessionMember {
    /**
     * The first body, at the first of the join rule's places with ground to stand on, the kept place tried at the
     * nearest standing place to {@code keptPlace}; none yet while there is none.
     */
    void arrive(List<JoinRule.Place> tries, Optional<Standing> keptPlace);

    /** The first body, beside the owner, as a companion made fresh appears; none yet while there is no ground. */
    void arriveBesideOwner();

    /**
     * Where its body stands now, or stood when its area went, even before its own tick has seen it go; empty while it
     * is dead or has not appeared.
     */
    Optional<Standing> lastPlace();

    /** Its part of a server tick. */
    void tick();

    /**
     * Its owner left for a second login and it waits for the new one ({@link CompanionSession#leftForSecondLogin}): it
     * stops what its body is doing, which no tick will end now, and keeps everything it has. Called once, when the wait
     * begins; the next tick after the new login joins carries on as after any pause.
     */
    void pause();

    /**
     * True if it asks to be replaced by a new companion that takes its place: from the moment its tick finds that it
     * cannot recover ({@link BodyTrouble.Answer#REPLACE}) until it is asked once, so that the answer is true once. The
     * session asks right after the guarded tick of this companion, also when that tick threw. Default: false, for a
     * companion that cannot be replaced.
     */
    default boolean asksToBeReplaced() {
        return false;
    }

    /** Its body, if it has one, out of the world, and whatever else of it must end. It is not used again. */
    void remove();
}
