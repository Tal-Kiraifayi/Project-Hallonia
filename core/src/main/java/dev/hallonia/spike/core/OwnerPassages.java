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
 * that they opened themselves: one that stood open before, or that somebody else opened, is not a companion's to close.
 * They opened it if they clicked it while it was shut ({@link #clicked}) and it is open at the next look; that is kept
 * until it is shut or they are more than {@link #REACH} blocks away from it. Where they go is seen from where they are
 * on each tick.
 */
public final class OwnerPassages {
    /** Hallonia's own: a little more than a player's arm, also in creative mode (5 blocks), along each axis. */
    static final int REACH = 6;

    private static final class Watched {
        private Position last;
        /** Shut as they clicked them, since the last look. */
        private final Set<Doors.Place> clicked = new HashSet<>();
        private final Set<Doors.Place> openedByThem = new HashSet<>();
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

    /**
     * This player clicked this door while it was shut. Whether that opens it is seen at the next look: another plugin
     * may refuse the click, or the item in their hand use it. Who is no owner is passed over.
     */
    public void clicked(UUID player, Doors.Place shutDoor) {
        Watched watched = owners.get(player);
        if (watched != null) {
            watched.clicked.add(shutDoor);
        }
    }

    /** Where these owners are, once a tick, before {@link OpenedDoors#tick}. Who is not named is forgotten. */
    public void tick(Map<UUID, Position> ownersNow) {
        owners.keySet().retainAll(ownersNow.keySet());
        ownersNow.forEach((owner, at) -> look(owner, owners.computeIfAbsent(owner, id -> new Watched()), at));
    }

    private void look(UUID owner, Watched watched, Position now) {
        noteWhatTheyOpened(watched, now);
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
    }

    private void noteWhatTheyOpened(Watched watched, Position now) {
        watched.openedByThem.addAll(watched.clicked);
        watched.clicked.clear();
        watched.openedByThem.removeIf(door -> !door.world().equals(now.world()) || !isNear(door.cell(), now.cell())
                || doors.isClosedAndOpenable(door) || doors.doorAt(door.world(), door.cell()).isEmpty());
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
        if (watched.openedByThem.contains(door)) {
            doors.dataAt(door).ifPresent(data -> opened.leftOpenByTheOwner(door, owner, through.cameFrom(), data));
        }
    }

    /**
     * The door in the cell of the owner's feet; or in the one below it, as one jumping through a gate is over it; or in
     * the one above it, as for a gate on a dirt path ({@link OpenedDoors#isMetIn}).
     */
    private Optional<Doors.Place> doorwayAt(Position now) {
        return doors.doorAt(now.world(), now.cell()).or(() -> doors.doorAt(now.world(), now.cell().below()))
                .or(() -> doors.doorAt(now.world(), now.cell().above()));
    }

    private static boolean isNear(Cell door, Cell owner) {
        return Math.abs(door.x() - owner.x()) <= REACH && Math.abs(door.z() - owner.z()) <= REACH
                && Math.abs(door.y() - owner.y()) <= REACH;
    }
}
