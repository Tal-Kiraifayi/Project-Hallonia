package dev.hallonia.spike.core;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Sees each owner go through a door or gate and leave it open, and tells {@link OpenedDoors} so (design of the doors,
 * D9): one report for each leaf they went through, into the doorway on one side and out of it on another. Only a door
 * that it saw shut since the owner came near: one that stood open before is nobody's to close. Seen from where the
 * owner is on each tick, as nothing tells who opened a door; so a door that another player opened for them counts too.
 *
 * <p>Hallonia's own: near is {@link #REACH} blocks across, a little more than a player's arm (4.5), and a block up or
 * down. It looks only as the owner comes into another cell, since walking near a door is what makes it seen shut.
 */
public final class OwnerPassages {
    static final int REACH = 5;

    private static final class Watched {
        private Position last;
        private final Set<Doors.Place> seenShut = new HashSet<>();
        private Passage under;
    }

    /** An owner in a doorway, with the cell beside it that they came in from. */
    private record Passage(Doors.Place door, Cell cameFrom) {
    }

    private final Doors doors;
    private final OpenedDoors opened;
    private final Map<UUID, Watched> owners = new HashMap<>();

    public OwnerPassages(Doors doors, OpenedDoors opened) {
        this.doors = doors;
        this.opened = opened;
    }

    /** Where these owners are, once a tick, before {@link OpenedDoors#tick}. Who is not named is forgotten. */
    public void tick(Map<UUID, Position> ownersNow) {
        owners.keySet().retainAll(ownersNow.keySet());
        ownersNow.forEach((owner, at) -> look(owner, owners.computeIfAbsent(owner, id -> new Watched()), at));
    }

    private void look(UUID owner, Watched watched, Position now) {
        Position last = watched.last;
        watched.last = now;
        if (last != null && last.world().equals(now.world()) && last.cell().equals(now.cell())) {
            return;
        }
        if (last == null || !OpenedDoors.isOneMove(last, now)) {
            watched.under = null;
        } else if (!OpenedDoors.isSameColumn(last.cell(), now.cell())) {
            step(owner, watched, last.cell(), now);
        }
        noteWhatIsShutNear(watched.seenShut, now);
    }

    /** From one cell to the next: out of a doorway, and maybe into one. */
    private void step(UUID owner, Watched watched, Cell was, Position now) {
        Passage under = watched.under;
        if (under != null && !OpenedDoors.isSameColumn(under.cameFrom(), now.cell())) {
            leftBehind(owner, watched, under);
        }
        watched.under = doorwayAt(now).map(door -> new Passage(door, was)).orElse(null);
    }

    private void leftBehind(UUID owner, Watched watched, Passage through) {
        Doors.Place door = through.door();
        if (watched.seenShut.contains(door) && !doors.isClosedAndOpenable(door)
                && doors.doorAt(door.world(), door.cell()).isPresent()) {
            doors.dataAt(door).ifPresent(data -> opened.leftOpenByTheOwner(door, owner, through.cameFrom(), data));
        }
    }

    /** The door in the cell of the owner's feet, or in the one below it, as one jumping through a gate is over it. */
    private Optional<Doors.Place> doorwayAt(Position now) {
        return doors.doorAt(now.world(), now.cell()).or(() -> doors.doorAt(now.world(), now.cell().below()));
    }

    private void noteWhatIsShutNear(Set<Doors.Place> seenShut, Position now) {
        Cell middle = now.cell();
        seenShut.removeIf(door -> !door.world().equals(now.world()) || !isNear(door.cell(), middle));
        for (int dx = -REACH; dx <= REACH; dx++) {
            for (int dz = -REACH; dz <= REACH; dz++) {
                for (int dy = -1; dy <= 1; dy++) {
                    Doors.Place place = new Doors.Place(now.world(), middle.offset(dx, dy, dz));
                    if (doors.isClosedAndOpenable(place)) {
                        seenShut.add(place);
                    }
                }
            }
        }
    }

    private static boolean isNear(Cell door, Cell owner) {
        return Math.abs(door.x() - owner.x()) <= REACH && Math.abs(door.z() - owner.z()) <= REACH
                && Math.abs(door.y() - owner.y()) <= 1;
    }
}
