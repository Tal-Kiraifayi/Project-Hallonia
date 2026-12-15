package dev.hallonia.spike;

import dev.hallonia.spike.core.BodyLife;
import dev.hallonia.spike.core.BodyMaker;
import dev.hallonia.spike.core.BodyPose;
import dev.hallonia.spike.core.BodyPresence;
import dev.hallonia.spike.core.BodyState;
import dev.hallonia.spike.core.Ground;
import dev.hallonia.spike.core.JoinRule;
import dev.hallonia.spike.core.Owner;
import dev.hallonia.spike.core.Posture;
import dev.hallonia.spike.core.Standing;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;

/**
 * One owner's companion on the mod, as far as it goes yet: the core's presence of its body, and the pose that follows
 * its owner's sneaking. It does not walk, follow, fight, carry a pack, answer a command or come back after a death.
 *
 * @param <B> the body, as the core's rules see it
 * @platform.neoforge death-return: Not built: the mod's companion gets a death return that is never under way
 *     (NoDeathReturn), so a dead companion stays gone until their owner joins again. The dead body stays referenced and
 *     its id held until the owner leaves or joins again, a throw takes the companion out, or the server stops.
 */
final class DemoCompanion<B extends BodyLife & BodyState & BodyPose> {
    private final BodyPresence<B> presence;
    private final Posture posture;

    DemoCompanion(String name, Owner owner, Ground ground, BodyMaker<B> maker, Consumer<String> say) {
        this.presence = new BodyPresence<>(name, owner, ground, maker, say, new NoBodyChanges<>(),
                made -> new NoDeathReturn());
        this.posture = new Posture(owner, () -> false, say);
    }

    /** The first body, at the first of the join rule's places with ground to stand on; none yet while there is none. */
    void arrive(List<JoinRule.Place> tries) {
        presence.arrive(arrival -> arrival.aimOnJoining(tries, Optional.empty()));
    }

    /**
     * Its part of a server tick: the presence first, every tick; then, only with a live body for the rest of the tick,
     * the pose. A missing or dead body is never posed. Asleep is always false: the mod's companion does not sleep.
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

    /** Nothing more of the companion changes with its body yet: it has no pack, steering or fight on the mod. */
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

    /** No return after a death on the mod yet ({@code death-return} above). */
    private static final class NoDeathReturn implements BodyPresence.DeathReturn {
        @Override
        public void tick() {
        }

        @Override
        public boolean isUnderway() {
            return false;
        }

        /** Nothing on the mod asks it: there is no {@code /companion come} there yet. */
        @Override
        public String comeLine() {
            throw new IllegalStateException("Nothing asks for the come line on NeoForge yet: there is no come command");
        }
    }
}
