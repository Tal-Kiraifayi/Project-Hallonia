package dev.hallonia.spike.core;

/**
 * Makes an owner's companion for the session, with no body yet: the session puts it under the owner's id and then has
 * it arrive, so a throw during the arrival leaves it where the session can take it out.
 */
@FunctionalInterface
public interface MemberMaker<O extends Owner, M extends SessionMember> {
    /** @param owner the owner the companion answers for as long as it is in the session, whichever login that is */
    M make(OwnerSeat<O> owner);
}
