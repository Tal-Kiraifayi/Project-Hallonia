package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.JoinLines;
import dev.hallonia.spike.core.MemberMaker;
import dev.hallonia.spike.core.SlotHandOver;
import dev.hallonia.spike.paper.pack.PackHandOver;
import java.util.Optional;

/**
 * A new companion takes the place of one whose tick kept throwing even with a new body
 * ({@link DemoCompanion#asksToBeReplaced}). It is handed everything the old one has that is the owner's: its pack,
 * with worn and held items, each at the same slot; its food level, saturation, exhaustion and hunger's timers; its
 * place, facing and health; follow or hold; its skin. Its errand and backlog are not (either may be the fault), nor an
 * asked pose, absorption, effects or fire. The new one gets no starting kit and no rations. Nothing a player owns may
 * be lost or doubled: what the new pack does not take is dropped on the ground beside the owner, and the owner's line
 * says so ({@link JoinLines#replaced}).
 */
final class CompanionReplacement {
    private CompanionReplacement() {
    }

    /** As {@link #make(DemoCompanion, DemoCompanion, PackHandOver.PackWrite)}, with the plain write. */
    static Optional<MemberMaker.Replacement<DemoCompanion>> make(DemoCompanion old, DemoCompanion next) {
        return make(old, next, PackHandOver.PLAIN);
    }

    /**
     * The new companion's body is made where the old one's stood and the old body is taken out
     * ({@link dev.hallonia.spike.core.BodyPresence#takeThePlaceOf}); then the hand-over; then the new body is dressed
     * from the new pack. Empty if no body could be made: nothing was handed over then and the old one is as it was. A
     * throw is the same for the session.
     *
     * @param write how the new pack's slots are written; the checks give one that refuses
     */
    static Optional<MemberMaker.Replacement<DemoCompanion>> make(DemoCompanion old, DemoCompanion next,
                                                                 PackHandOver.PackWrite write) {
        // Read before anything is paused: what the owner must be told to ask again.
        boolean workForgotten = old.workload().hasErrand() || old.workload().waitingJobs() > 0;
        if (!next.takeThePlaceOf(old, write)) {
            return Optional.empty();
        }
        // No answer means the pack's hand-over did not run to its end: nothing is known to be safe.
        SlotHandOver.Result handedOver = next.handedOver().orElse(new SlotHandOver.Result(0, 1));
        // With items in doubt it takes on no work, so its owner is not told to ask again.
        boolean askAgain = workForgotten && !next.pack().moves().inDoubt();
        return Optional.of(new MemberMaker.Replacement<>(next,
                JoinLines.replaced(next.name(), askAgain, handedOver.dropped(), handedOver.lost())));
    }
}
