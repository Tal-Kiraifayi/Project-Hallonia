package dev.hallonia.spike.core;

import java.util.Optional;

/**
 * Makes an owner's companion for the session, with no body yet: the session puts it under the owner's id and then has
 * it arrive, so a throw during the arrival leaves it where the session can take it out.
 */
@FunctionalInterface
public interface MemberMaker<O extends Owner, M extends SessionMember> {
    /** A companion made in the place of an old one, and the line for its owner. */
    record Replacement<M>(M member, String ownerLine) {
    }

    /** @param owner the owner the companion answers for as long as it is in the session, whichever login that is */
    M make(OwnerSeat<O> owner);

    /**
     * A new companion that takes the place of {@code old}: it has its body, where and as the old one's was, and the
     * old one has none. Called when the old one asks to be replaced ({@link SessionMember#asksToBeReplaced}). Empty
     * if it could not be done, and then the old one is as it was; a throw means the same. The old one is not ended
     * here: the session does that.
     *
     * @param owner the old companion's seat, which the new one sits in
     * @return the new companion and the line its owner is told; by default empty, for a maker that cannot replace
     */
    default Optional<Replacement<M>> makeInPlaceOf(OwnerSeat<O> owner, M old) {
        return Optional.empty();
    }
}
