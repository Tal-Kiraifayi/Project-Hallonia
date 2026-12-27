package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.BedMarks;
import dev.hallonia.spike.core.HeldBodies;
import dev.hallonia.spike.core.MemberMaker;
import dev.hallonia.spike.core.OwnerSeat;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.UnaryOperator;

/**
 * Makes the demo's companions for the session: a new one with its starting kit, one that takes the place of a
 * companion whose tick kept throwing ({@link CompanionReplacement}), and one made by {@code /companion fresh}, with the
 * old one's pack ({@link DemoCompanion#keepsThePackOf}): the last two with no kit.
 */
final class CompanionMaker implements MemberMaker<PlayerOwner, DemoCompanion> {
    private final HeldBodies held;
    private final BedMarks beds;
    private final String name;
    private final Consumer<String> events;

    /**
     * @param held the plugin's one set of body ids
     * @param beds the plugin's one set of marked beds
     * @param name the name every companion made here is given
     * @param events where what a companion does goes: a line of the server's log
     */
    CompanionMaker(HeldBodies held, BedMarks beds, String name, Consumer<String> events) {
        this.held = held;
        this.beds = beds;
        this.name = name;
        this.events = events;
    }

    @Override
    public DemoCompanion make(OwnerSeat<PlayerOwner> seat) {
        return new DemoCompanion(held, beds, name, new SeatedOwner(seat), events);
    }

    @Override
    public Optional<Replacement<DemoCompanion>> makeInPlaceOf(OwnerSeat<PlayerOwner> seat, DemoCompanion old) {
        return CompanionReplacement.make(old,
                DemoCompanion.replacing(held, beds, name, new SeatedOwner(seat), events, old));
    }

    /** Made while the old one's body still stands; its meal and screens end first, then the new one is made. */
    @Override
    public DemoCompanion makeFresh(OwnerSeat<PlayerOwner> seat, DemoCompanion old) {
        DemoCompanion next = DemoCompanion.keepingThePack(held, beds, name, new SeatedOwner(seat), events,
                UnaryOperator.identity());
        old.settlesForFresh();
        return next;
    }

    @Override
    public void handOver(DemoCompanion next, DemoCompanion old) {
        next.keepsThePackOf(old, PackHandOver.PLAIN);
    }
}
