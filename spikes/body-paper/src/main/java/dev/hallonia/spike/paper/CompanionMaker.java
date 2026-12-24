package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.HeldBodies;
import dev.hallonia.spike.core.MemberMaker;
import dev.hallonia.spike.core.OwnerSeat;
import java.util.Optional;
import java.util.function.Consumer;

/**
 * Makes the demo's companions for the session: a new one with its starting kit, and one that takes the place of a
 * companion whose tick kept throwing ({@link CompanionReplacement}), with none.
 */
final class CompanionMaker implements MemberMaker<PlayerOwner, DemoCompanion> {
    private final HeldBodies held;
    private final String name;
    private final Consumer<String> events;

    /**
     * @param held the plugin's one set of body ids
     * @param name the name every companion made here is given
     * @param events where what a companion does goes: a line of the server's log
     */
    CompanionMaker(HeldBodies held, String name, Consumer<String> events) {
        this.held = held;
        this.name = name;
        this.events = events;
    }

    @Override
    public DemoCompanion make(OwnerSeat<PlayerOwner> seat) {
        return new DemoCompanion(held, name, new SeatedOwner(seat), events);
    }

    @Override
    public Optional<Replacement<DemoCompanion>> makeInPlaceOf(OwnerSeat<PlayerOwner> seat, DemoCompanion old) {
        return CompanionReplacement.make(old, DemoCompanion.replacing(held, name, new SeatedOwner(seat), events, old));
    }
}
