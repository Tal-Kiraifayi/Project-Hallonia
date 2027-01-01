package dev.hallonia.spike.core;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The doors and gates of one server's companions: each companion's own way of opening them, and the one list of those
 * that are to be closed again. A companion that was not given its part opens none.
 */
public final class ServerDoors {
    private final OpenedDoors opened;
    private final OwnerPassages passages;

    /** {@code openingNone} is for the one list, which opens no door itself: it has nobody to ask for. */
    public ServerDoors(Doors openingNone) {
        opened = new OpenedDoors(openingNone);
        passages = new OwnerPassages(openingNone, opened);
    }

    /**
     * For one companion, for as long as they are there: what they were refused goes with them, not with a body.
     * {@code asTheirOwner} opens what their owner may open.
     */
    public DoorsOnTheWay forOneOf(Doors asTheirOwner) {
        return new DoorsOnTheWay(asTheirOwner, opened);
    }

    /** This player clicked this door while it was shut ({@link OwnerPassages#clicked}). */
    public void clicked(UUID player, Doors.Place shutDoor) {
        passages.clicked(player, shutDoor);
    }

    /**
     * Once on every tick, with or without companions, after they have walked: where each owner is, and every companion
     * with a body in the world, also one that did not move.
     */
    public void tick(Map<UUID, Position> owners, List<OpenedDoors.Companion> companions) {
        passages.tick(owners);
        opened.tick(companions);
    }

    /** The server or the plugin stops: what a companion opened, and is free, is closed at once. */
    public void stop() {
        opened.stop();
    }
}
