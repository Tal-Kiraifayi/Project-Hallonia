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
 * <p>The side is set anew only by a companion who went through: into the door's cell from one side, and out of it on
 * another. One who comes near, or turns back in the doorway, wants the door but sets no side.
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
     * A companion this tick: where they are, their From cell and To cell (empty if they stand still), and the cells of
     * their route that are still ahead of To (empty if they are not on a route).
     */
    public record Companion(UUID id, Position at, Cell from, Optional<Cell> to, List<Cell> ahead) {
    }

    private static final class Entry {
        private Cell cameFrom;
        private final String data;
        /** Who is in the door's cell now, with the cell beside it that they came in from. */
        private final Map<UUID, Cell> cameInFrom = new HashMap<>();
        private int unwanted;

        private Entry(Cell cameFrom, String data) {
            this.cameFrom = cameFrom;
            this.data = data;
        }
    }

    private final Doors doors;
    private final Map<Doors.Place, Entry> entries = new LinkedHashMap<>();
    /** Every companion as they were on the tick before, by their id. */
    private final Map<UUID, Companion> before = new HashMap<>();

    public OpenedDoors(Doors doors) {
        this.doors = doors;
    }

    /** A companion opened this door, coming from this cell; {@code dataAfterOpening} is what it stands as now. */
    public void opened(Doors.Place place, Cell cameFrom, String dataAfterOpening) {
        entries.put(place, new Entry(cameFrom, dataAfterOpening));
    }

    /** Looks at every door in the list, once a tick. */
    public void tick(List<Companion> companions) {
        entries.entrySet().removeIf(entry -> settle(entry.getKey(), entry.getValue(), companions));
        before.clear();
        companions.forEach(companion -> before.put(companion.id(), companion));
    }

    /** The plugin stops: closes at once every door that is unchanged and free, and forgets all. */
    public void stop() {
        entries.forEach((place, entry) -> {
            if (doors.dataAt(place).filter(entry.data::equals).isPresent()
                    && doors.spaceWhenClosed(place) == Doors.Space.FREE) {
                doors.close(place);
            }
        });
        entries.clear();
    }

    /** True if the door leaves the list: closed, or changed by somebody else. */
    private boolean settle(Doors.Place place, Entry door, List<Companion> companions) {
        Optional<String> data = doors.dataAt(place);
        if (data.isEmpty()) {
            // Nobody can want it there, so the time counts. All the rest is asked on its return.
            door.unwanted++;
            return false;
        }
        if (!data.get().equals(door.data)) {
            return true;
        }
        noteWhoWentThrough(place, door, companions);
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

    /** Whoever comes out of the door's cell on another side than they went in went through: their side counts now. */
    private void noteWhoWentThrough(Doors.Place place, Entry door, List<Companion> companions) {
        Map<UUID, Cell> stillIn = new HashMap<>();
        for (Companion companion : companions) {
            boolean isInThisWorld = companion.at().world().equals(place.world());
            Cell cameInFrom = door.cameInFrom.get(companion.id());
            if (isInThisWorld && companion.from().equals(place.cell())) {
                Companion last = before.get(companion.id());
                if (cameInFrom == null && last != null && last.at().world().equals(place.world())
                        && isBeside(last.from(), place.cell())) {
                    cameInFrom = last.from();
                }
                if (cameInFrom != null) {
                    stillIn.put(companion.id(), cameInFrom);
                }
            } else if (isInThisWorld && cameInFrom != null && isBeside(companion.from(), place.cell())
                    && !isSameColumn(companion.from(), cameInFrom)) {
                door.cameFrom = cameInFrom;
            }
        }
        door.cameInFrom.clear();
        door.cameInFrom.putAll(stillIn);
    }

    private static boolean isBeside(Cell one, Cell other) {
        return Math.abs(one.x() - other.x()) + Math.abs(one.z() - other.z()) == 1;
    }

    private static boolean isSameColumn(Cell one, Cell other) {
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
            boolean hasItOnTheirStep = companion.from().equals(cell) || companion.to().filter(cell::equals).isPresent();
            if (companion.at().world().equals(place.world()) && (hasItOnTheirStep || companion.ahead().contains(cell)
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
