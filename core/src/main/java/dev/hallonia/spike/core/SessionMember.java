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

    /**
     * It begins to leave by itself ({@link CompanionSession#putAway}): called once, before the first
     * {@link #putAway}. From now on it takes nothing from its owner's screens, whether or not they close.
     */
    void startsToLeave();

    /**
     * One try at putting it away: whatever its body is doing is settled, then the body is taken out of the world, with
     * everything it carries, its health and its hunger kept by this member. Called again each tick until it answers
     * true, so what a try has done must not be done twice. A throw counts as false.
     *
     * @return true once no living body of it is in the world; only then does it count as put away
     */
    boolean putAway();

    /**
     * It comes back after it was put away ({@link CompanionSession#comeBack}): the next tick carries on, and makes a
     * body by the usual pacing.
     */
    void comesBack();

    /**
     * Its end is about to be told ({@link SessionListener#ended}), and no tick comes any more: what has befallen its
     * body and waited for its next tick to be told, as a death does, is told now. By default nothing waits.
     */
    default void beforeItsEndIsTold() {
    }

    /** Its body, if it has one, out of the world, and whatever else of it must end. It is not used again. */
    void remove();

    /**
     * After {@link #remove} threw: its body only, out of the world once more, with the proof of a putting away: true
     * only if the world no longer has it. False or a throw means it may still be there. What else ended with
     * {@link #remove} is not ended twice. By default the whole {@link #remove}, which is taken as proof.
     */
    default boolean removeBodyAgain() {
        remove();
        return true;
    }

    /**
     * The one gate for its bodies (issue 447): before any body is made for it, by any road, {@code earlierBodiesOut}
     * is asked; false means a body of this owner's earlier companion still stands, and nothing is made. By default no
     * gate: a member that makes no bodies of its own.
     */
    default void gateBodiesOn(java.util.function.BooleanSupplier earlierBodiesOut) {
    }
}
