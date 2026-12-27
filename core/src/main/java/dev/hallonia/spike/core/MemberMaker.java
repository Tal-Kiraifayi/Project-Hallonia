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

    /**
     * What a second login came to for the companion that is still here.
     *
     * @param ownerLine what the new login is told after the welcome if the companion is put back to what the stored
     *     record holds, which the session logs too; empty if nothing of it has changed
     * @param afterwards what is done last, once the companion answers the new login; a throw is logged, and the
     *     companion goes on
     */
    record GoneOn(Optional<String> ownerLine, Runnable afterwards) {
        /** Nothing of the companion has changed. */
        public static GoneOn asItWas() {
            return new GoneOn(Optional.empty(), () -> { });
        }
    }

    /** @param owner the owner the companion answers for as long as it is in the session, whichever login that is */
    M make(OwnerSeat<O> owner);

    /**
     * A new login of the owner's joins while their companion is still here, and does not sit in its seat yet: the maker
     * may look whether what the companion has in memory still holds, and change it. By default nothing is asked and the
     * companion goes on as it is. A throw ends the companion, with nothing handed out
     * ({@link CompanionSession#joined}).
     */
    default GoneOn goesOn(O newLogin, M inMemory) {
        return GoneOn.asItWas();
    }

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

    /**
     * A new companion for {@code /companion fresh}, made while {@code old} is still in the world, and nothing of
     * either's moved: a throw here changes nothing, the old one stays as it is. Whatever else must end for the old one
     * before its body goes (a meal in its hand, its screens) ends here, each step on its own. By default a plain new
     * companion ({@link #make}), which keeps nothing of the old one.
     *
     * @param owner the seat the new one sits in
     * @return the new companion, with no body yet
     */
    default M makeFresh(OwnerSeat<O> owner, M old) {
        return make(owner);
    }

    /**
     * What a staged pack hands over once the swap is done: from then the new one has the word and the old one's pack
     * is retired. It exists only as the answer of {@link #stage}, so nothing can be retired that was not staged first.
     */
    @FunctionalInterface
    interface Staged {
        /**
         * Called once the old companion is out of the world and the new one is in the session, before the new one's
         * body is made. It must not throw (a throw is logged and the new one goes on as it is).
         */
        void handOver();

        /**
         * The hand-over of a maker that really keeps nothing of the old companion: no pack, no meal, nothing to
         * retire. A maker says so by name; one that only forgot {@link MemberMaker#stage} gets no hand-over at all.
         */
        static Staged nothingToKeep() {
            return () -> { };
        }
    }

    /**
     * A maker whose companions keep nothing of the old one on {@code /companion fresh}: it has {@code make} only,
     * and a fresh one is a plain new companion.
     */
    static <O extends Owner, M extends SessionMember> MemberMaker<O, M> keepingNothing(
            MemberMaker<O, M> make) {
        return new MemberMaker<>() {
            @Override
            public M make(OwnerSeat<O> owner) {
                return make.make(owner);
            }

            @Override
            public GoneOn goesOn(O newLogin, M inMemory) {
                return make.goesOn(newLogin, inMemory);
            }

            @Override
            public Optional<Replacement<M>> makeInPlaceOf(OwnerSeat<O> owner, M old) {
                return make.makeInPlaceOf(owner, old);
            }

            @Override
            public M makeFresh(OwnerSeat<O> owner, M old) {
                return make.makeFresh(owner, old);
            }

            @Override
            public Optional<Staged> stage(M next, M old) {
                return Optional.of(Staged.nothingToKeep());
            }
        };
    }

    /**
     * Before the old companion is touched: the new one's pack is filled with copies of what the old one holds. Until
     * this answers, the old one has the word on every item, and the copies are copies, in a pack nobody can see or
     * reach; the new one is thrown away on an empty answer. The answer holds the hand-over only if every item is
     * surely in the new pack (a write that threw, a look that threw, an item that is not there all make it empty).
     * It must not move or drop anything of the old one's. By default empty, that is a no: a maker that forgot
     * this step stops {@code /companion fresh} and the old companion stays as it is, with its pack, because the swap
     * would else lose what it holds, in silence. A maker that keeps nothing says so by name
     * ({@link Staged#nothingToKeep}, {@link #keepingNothing}).
     */
    default Optional<Staged> stage(M next, M old) {
        return Optional.empty();
    }
}
