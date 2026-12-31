package dev.hallonia.spike.paper.world;

import dev.hallonia.spike.core.DoorsOnTheWay;
import dev.hallonia.spike.core.OpenedDoors;
import dev.hallonia.spike.core.OwnerPassages;
import dev.hallonia.spike.core.Position;
import dev.hallonia.spike.paper.owner.ProtectedPlaces;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * The doors and gates of one server's companions: each companion's own way of opening them, and the one list of those
 * that are to be closed again. A companion that was not given its part opens none.
 */
public final class CompanionDoors {
    private final WorldDoors doors = WorldDoors.openingNone();
    private final OpenedDoors opened = new OpenedDoors(doors);
    private final OwnerPassages passages = new OwnerPassages(doors, opened);

    /** For one companion, for as long as they are there: what they were refused goes with them, not with a body. */
    public DoorsOnTheWay forOneOf(Supplier<ProtectedPlaces> owner) {
        return new DoorsOnTheWay(new WorldDoors(owner), opened);
    }

    /**
     * Once on every tick, with or without companions, after they have walked: where each owner is, and every companion
     * with a body in the world, also one that did not move.
     */
    public void tick(Map<UUID, Position> owners, List<OpenedDoors.Companion> companions) {
        passages.tick(owners);
        opened.tick(companions);
    }

    /** The plugin stops: what a companion opened, and is free, is closed at once. */
    public void stop() {
        opened.stop();
    }
}
