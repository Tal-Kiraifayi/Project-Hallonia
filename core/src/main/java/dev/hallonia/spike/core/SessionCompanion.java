package dev.hallonia.spike.core;

import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;

/**
 * One owner's companion in the session ({@link CompanionSession}), as far as it goes yet: the core's presence of its
 * body, and the pose that follows its owner's sneaking. It does not walk, follow, fight, carry a pack, answer a command
 * or come back after a death: a dead companion stays gone until their owner leaves and joins again, the dead body
 * referenced and its id held until the owner leaves, a throw takes the companion out, or the server stops.
 *
 * @param <B> the body, as the core's rules see it
 */
final class SessionCompanion<B extends BodyLife & BodyState & BodyPose> {
    private final BodyPresence<B> presence;
    private final Posture posture;
    private final OwnerSeat seat;

    SessionCompanion(String name, Owner login, Ground ground, BodyMaker<B> maker, Consumer<String> say) {
        this.seat = new OwnerSeat(login);
        this.presence = new BodyPresence<>(name, seat, ground, maker, say, new NoBodyChanges<>(),
                made -> new NoDeathReturn());
        this.posture = new Posture(seat, () -> false, say);
    }

    /** A line for their owner's chat. */
    void tell(String line) {
        seat.tell(line);
    }

    /** From now on this login is their owner; nothing else about them changes. */
    void answer(Owner newLogin) {
        seat.take(newLogin);
    }

    /**
     * The first body, at the first of the join rule's places with ground to stand on, the kept place tried at the
     * nearest standing place to {@code keptPlace}; none yet while there is none.
     */
    void arrive(List<JoinRule.Place> tries, Optional<Standing> keptPlace) {
        presence.arrive(arrival -> arrival.aimOnJoining(tries, keptPlace));
    }

    /**
     * Where its body stands now, or stood when its area went, even before its own tick has seen it go; empty while it
     * is dead or has not appeared ({@link BodyPresence#lastPlace}).
     */
    Optional<Standing> lastPlace() {
        return presence.lastPlace();
    }

    /**
     * Its part of a server tick: the presence first, every tick; then, only with a live body for the rest of the tick,
     * the pose. A missing or dead body is never posed. Asleep is always false: the session's companion does not sleep.
     */
    void tick() {
        if (presence.tick()) {
            presence.body().ifPresent(body -> posture.update(body, false, false));
        }
    }

    /** Its body, if it has one, out of the world. */
    void remove() {
        presence.remove(body -> {
        });
    }

    Optional<B> body() {
        return presence.body();
    }

    /** Nothing more of the companion changes with its body yet: it has no pack, steering or fight in the session. */
    private static final class NoBodyChanges<B> implements BodyPresence.BodyChanges<B> {
        @Override
        public void bodyMade(B body) {
        }

        @Override
        public void leavingWithItsArea(Standing stood, B body) {
        }

        @Override
        public void lettingGo(B body) {
        }
    }

    /** No return after a death in the session yet: it is never under way. */
    private static final class NoDeathReturn implements BodyPresence.DeathReturn {
        @Override
        public void tick() {
        }

        @Override
        public boolean isUnderway() {
            return false;
        }

        /** Nothing in the session asks it: the session has no come command. */
        @Override
        public String comeLine() {
            throw new IllegalStateException("Nothing asks this session for the come line: it has no come command");
        }
    }
}
