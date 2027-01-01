package dev.hallonia.spike.core;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Every door or gate a companion opened, for the whole server, and when to close it. It is closed once nobody has
 * wanted it for {@link #UNWANTED_TICKS} in a row, so that it does not swing to and fro as the leader walks to and fro.
 * It is wanted by a companion with it in From or To, or on a route within {@link #NEAR_BLOCKS} with it further on; by
 * a player within {@link #NEAR_BLOCKS} on the side the last companion came from; and by anything alive in the space it
 * would fill (not known counts as not free), so it closes that long after the body has left. A door is kept with its
 * data as it was after opening, compared on every tick: if anything differs, somebody else had a hand in it and it
 * leaves the list. Nothing is held by a body or an order, so a stop, a death or a removal needs nothing done. Call
 * {@link #tick} on every tick of the plugin, with or without companions, and {@link #stop} when it stops.
 *
 * <p>A door that the companion's owner went through and left open ({@link #leftOpenByTheOwner}) is in the list too,
 * but is only waiting: it is kept, and not closed, until a companion that follows that owner has actually gone through
 * it (into the doorway on one side, out on another). Following is asked at the exit only (the PO's reading: one
 * switched to follow inside the doorway comes out behind its owner, so it counts). From then on it is as one the
 * companion opened; the exit tick is not one of its 10. One that nobody reported is never in the list, so a stranger's
 * open door is left alone.
 *
 * <p>The side is set anew only by a companion who went through: into the doorway from the cell on one side, and out of
 * it on another. That is seen from where the body is on each tick, not from From and To, which can lag behind it. One
 * who comes near, turns back in the doorway, is put elsewhere from it or is first seen inside sets no side.
 *
 * <p>Not in the design: near is from the feet to the middle of the door's floor, height included, and exactly
 * {@link #NEAR_BLOCKS} is near. A player on the door's own line, neither side, holds nothing.
 */
public final class OpenedDoors {
    /** Hallonia's own: ticks in a row that nobody wants a door before it is closed (an estimate, set by play). */
    public static final int UNWANTED_TICKS = 10;
    /** Hallonia's own: how near, in blocks, a companion or player holds a door open. */
    public static final double NEAR_BLOCKS = 2.0;
    /**
     * Ticks (30 s) that a door left open by an owner waits for a companion of theirs before it is forgotten, left open:
     * the owner's own answer, 2026-12-26. The tick that is the 600th still counts a crossing that ends on it: the exit
     * is handled first, then the expiry.
     */
    public static final int WAIT_FOR_A_COMPANION_TICKS = 600;
    /**
     * Hallonia's own, the PO's reading: ticks in a row with no companion following the owner after which the wait is
     * dropped, door left open. A shorter gap, such as a new way being found, keeps it.
     */
    public static final int NO_FOLLOWER_TICKS = 20;

    /**
     * A companion this tick: where they are, their From cell and To cell (empty if they stand still), and the cells of
     * their route that are still ahead of To (empty if they are not on a route). {@code following} is the id of the
     * owner they are following now, empty if they follow nobody: only a following companion ends the wait of a door
     * that an owner left open, and the caller says so by filling it.
     */
    public record Companion(UUID id, Position at, Cell from, Optional<Cell> to, List<Cell> ahead,
            Optional<UUID> following) {
        public Companion(UUID id, Position at, Cell from, Optional<Cell> to, List<Cell> ahead) {
            this(id, at, from, to, ahead, Optional.empty());
        }
    }

    private static final class Entry {
        private Cell cameFrom;
        private final String data;
        /** Who is in the doorway now, with the cell beside it that they came in from. */
        private final Map<UUID, Cell> cameInFrom = new HashMap<>();
        private int unwanted;
        /** Left open by this owner, and no companion of theirs has passed it yet: kept, never closed; else null. */
        private final UUID waitsForTheCompanionOf;
        private boolean waitingForACompanion;
        private int waited;
        private int withoutAFollower;

        private Entry(Cell cameFrom, String data, UUID owner) {
            this.cameFrom = cameFrom;
            this.data = data;
            this.waitsForTheCompanionOf = owner;
            this.waitingForACompanion = owner != null;
        }
    }

    private final Doors doors;
    private final Map<Doors.Place, Entry> entries = new LinkedHashMap<>();
    /** Where every companion was on the tick before, by their id. */
    private final Map<UUID, Position> before = new HashMap<>();

    public OpenedDoors(Doors doors) {
        this.doors = doors;
    }

    /** A companion opened this door, coming from this cell; {@code dataAfterOpening} is what it stands as now. */
    public void opened(Doors.Place place, Cell cameFrom, String dataAfterOpening) {
        entries.put(place, new Entry(cameFrom, dataAfterOpening, null));
    }

    /**
     * The owner went through this open door and left it open, coming from this cell; {@code data} is what stands there
     * now. It is closed once a companion of theirs, following them, has passed it; it is forgotten, left open, after
     * {@link #WAIT_FOR_A_COMPANION_TICKS}. One report for each leaf of a double door that the owner went through. A
     * door already in the list as it stands now stays as it is.
     */
    public void leftOpenByTheOwner(Doors.Place place, UUID owner, Cell cameFrom, String data) {
        Entry listed = entries.get(place);
        if (listed == null || !listed.data.equals(data)) {
            entries.put(place, new Entry(cameFrom, data, owner));
        }
    }

    /** Looks at every door in the list, once a tick. */
    public void tick(List<Companion> companions) {
        entries.entrySet().removeIf(entry -> settle(entry.getKey(), entry.getValue(), companions));
        before.clear();
        companions.forEach(companion -> before.put(companion.id(), companion.at()));
    }

    /**
     * The plugin stops: closes at once every door that is unchanged and free, and forgets all. A door that an owner
     * left open and that no companion has been seen to go through is left as it is.
     */
    public void stop() {
        entries.forEach((place, entry) -> {
            if (!entry.waitingForACompanion && doors.dataAt(place).filter(entry.data::equals).isPresent()
                    && doors.spaceWhenClosed(place) == Doors.Space.FREE) {
                doors.close(place);
            }
        });
        entries.clear();
    }

    /** True if the door leaves the list: closed, or changed by somebody else. */
    private boolean settle(Doors.Place place, Entry door, List<Companion> companions) {
        boolean expired = false;
        if (door.waitingForACompanion) {
            door.withoutAFollower = companions.stream().anyMatch(companion -> follows(companion, door))
                    ? 0 : door.withoutAFollower + 1;
            // Over, or nobody has followed that owner for long: forgotten, left open, after this tick's crossing.
            expired = ++door.waited >= WAIT_FOR_A_COMPANION_TICKS || door.withoutAFollower >= NO_FOLLOWER_TICKS;
        }
        Optional<String> data = doors.dataAt(place);
        if (data.isEmpty()) {
            if (expired) {
                return true;
            }
            // Nobody can want it there, so the time counts. All the rest is asked on its return.
            door.unwanted++;
            door.cameInFrom.clear();
            return false;
        }
        if (!data.get().equals(door.data)) {
            return true;
        }
        boolean itsCompanionWentThrough = noteWhoWentThrough(place, door, companions);
        if (door.waitingForACompanion) {
            if (itsCompanionWentThrough) {
                door.waitingForACompanion = false; // From this tick on, as a door a companion opened.
                door.unwanted = 0;
            }
            return expired && !itsCompanionWentThrough;
        }
        if (isWanted(place, door, companions)) {
            door.unwanted = 0;
            return false;
        }
        door.unwanted++;
        if (door.unwanted < UNWANTED_TICKS) {
            return false;
        }
        doors.close(place);
        return true;
    }

    private static boolean follows(Companion companion, Entry door) {
        return companion.following().filter(door.waitsForTheCompanionOf::equals).isPresent();
    }

    /**
     * Whoever comes out of the doorway on another side than they went in went through: their side counts now. True if
     * one of them follows the owner who left this door open. A companion missing from one tick's list loses the
     * crossing under way, as one not seen on the tick before is not judged; that only leaves the door open.
     */
    private boolean noteWhoWentThrough(Doors.Place place, Entry door, List<Companion> companions) {
        Map<UUID, Cell> stillIn = new HashMap<>();
        boolean followerWentThrough = false;
        for (Companion companion : companions) {
            Position last = before.get(companion.id());
            if (last == null || !isOneMove(last, companion.at())) {
                continue;
            }
            Cell was = last.cell();
            Cell is = companion.at().cell();
            Cell cameInFrom = isInDoorway(was, place) ? door.cameInFrom.get(companion.id()) : was;
            if (!companion.at().world().equals(place.world()) || cameInFrom == null
                    || isSameColumn(cameInFrom, place.cell())) { // Down from above: from no side.
                continue;
            }
            if (isInDoorway(is, place)) {
                stillIn.put(companion.id(), cameInFrom);
            } else if (isInDoorway(was, place) && !isSameColumn(is, cameInFrom) && !isSameColumn(is, place.cell())) {
                door.cameFrom = cameInFrom;
                followerWentThrough |= door.waitsForTheCompanionOf != null && follows(companion, door);
            }
        }
        door.cameInFrom.clear();
        door.cameInFrom.putAll(stillIn);
        return followerWentThrough;
    }

    /**
     * In the door's cell; in the one above it, the door's upper half or the height of a jump in a gate; or in the one
     * below, for a gate on a floor less than a block high ({@link #isMetIn}).
     */
    private static boolean isInDoorway(Cell cell, Doors.Place place) {
        return isSameColumn(cell, place.cell()) && Math.abs(cell.y() - place.cell().y()) <= 1;
    }

    /**
     * True if a body with its feet in this cell has the door in its way: it is there, or in the cell above. On a dirt
     * path, farmland or a slab the feet are in the floor's own block and the gate stands on that.
     */
    static boolean isMetIn(Cell feet, Cell door) {
        return feet.equals(door) || feet.above().equals(door);
    }

    /** Within one tick: in the same cell or the next, no more than one block up or down. Else it was put there. */
    static boolean isOneMove(Position last, Position now) {
        Cell from = last.cell();
        Cell to = now.cell();
        return last.world().equals(now.world()) && Math.abs(from.y() - to.y()) <= 1
                && Math.abs(from.x() - to.x()) + Math.abs(from.z() - to.z()) <= 1;
    }

    static boolean isSameColumn(Cell one, Cell other) {
        return one.x() == other.x() && one.z() == other.z();
    }

    private boolean isWanted(Doors.Place place, Entry door, List<Companion> companions) {
        Cell cell = place.cell();
        Position floor = new Position(place.world(), cell.middleX(), cell.y(), cell.middleZ());
        double nearSquared = NEAR_BLOCKS * NEAR_BLOCKS;
        if (doors.spaceWhenClosed(place) != Doors.Space.FREE) {
            return true;
        }
        for (Companion companion : companions) {
            boolean hasItOnTheirStep = isMetIn(companion.from(), cell)
                    || companion.to().filter(to -> isMetIn(to, cell)).isPresent();
            boolean hasItAhead = companion.ahead().stream().anyMatch(next -> isMetIn(next, cell));
            if (companion.at().world().equals(place.world()) && (hasItOnTheirStep || hasItAhead
                    && companion.at().squaredDistanceTo(floor) <= nearSquared)) {
                return true;
            }
        }
        for (Position player : doors.playersNear(place)) {
            if (player.world().equals(place.world()) && player.squaredDistanceTo(floor) <= nearSquared
                    && isOnTheSideItCameFrom(door, cell, player)) {
                return true;
            }
        }
        return false;
    }

    private static boolean isOnTheSideItCameFrom(Entry door, Cell cell, Position player) {
        double along = (player.x() - cell.middleX()) * (door.cameFrom.x() - cell.x())
                + (player.z() - cell.middleZ()) * (door.cameFrom.z() - cell.z());
        return along > 0;
    }
}
