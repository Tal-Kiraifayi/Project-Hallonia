package dev.hallonia.spike.core;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Every door or gate a companion opened, for the whole server, and when to close it. It is closed once nobody has
 * wanted it for {@link #UNWANTED_TICKS} in a row, so that it does not swing to and fro as the leader walks to and fro.
 * It is wanted by a companion with it in From or To, or on a route within {@link #NEAR_BLOCKS} with it further on; by
 * a player within {@link #NEAR_BLOCKS} on the side the last companion came from; and by anything alive in the space it
 * would fill (not known counts as not free), so it closes that long after the body has left. A door is kept with its data
 * as it was after opening, compared on every tick: if anything differs, somebody else had a hand in it and it leaves
 * the list. Nothing is held by a body or an order, so a stop, a death or a removal needs nothing done. Call
 * {@link #tick} on every tick of the plugin, with or without companions, and {@link #stop} when it stops.
 *
 * <p>Not in the design: the distances count as inside at exactly 2 blocks, in three dimensions to the middle of the
 * door's lower half. A player on the door's own line, neither side, holds nothing. Ticks in which the chunk is not
 * loaded count as unwanted. The side is set anew by any companion with a To cell and the door in From or To, on a
 * route or not.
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
    public record Companion(Position at, Cell from, Optional<Cell> to, List<Cell> ahead) {
    }

    private static final class Entry {
        private Cell cameFrom;
        private final String data;
        private int unwanted;

        private Entry(Cell cameFrom, String data) {
            this.cameFrom = cameFrom;
            this.data = data;
        }
    }

    private final Doors doors;
    private final Map<Doors.Place, Entry> entries = new LinkedHashMap<>();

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
            door.unwanted++;
            return false;
        }
        if (!data.get().equals(door.data)) {
            return true;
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

    private boolean isWanted(Doors.Place place, Entry door, List<Companion> companions) {
        Cell cell = place.cell();
        Position middle = new Position(place.world(), cell.middleX(), cell.y(), cell.middleZ());
        double nearSquared = NEAR_BLOCKS * NEAR_BLOCKS;
        boolean wanted = doors.spaceWhenClosed(place) != Doors.Space.FREE;
        for (Companion companion : companions) {
            if (!companion.at().world().equals(place.world())) {
                continue;
            }
            if (companion.to().filter(cell::equals).isPresent()) {
                door.cameFrom = companion.from();
                wanted = true;
            } else if (companion.from().equals(cell)) {
                companion.to().ifPresent(to -> door.cameFrom =
                        new Cell(2 * cell.x() - to.x(), cell.y(), 2 * cell.z() - to.z()));
                wanted = true;
            } else if (companion.ahead().contains(cell) && companion.at().squaredDistanceTo(middle) <= nearSquared) {
                wanted = true;
            }
        }
        for (Position player : doors.playersNear(place)) {
            if (player.world().equals(place.world()) && player.squaredDistanceTo(middle) <= nearSquared
                    && isOnTheSideItCameFrom(door, cell, player)) {
                wanted = true;
            }
        }
        return wanted;
    }

    private static boolean isOnTheSideItCameFrom(Entry door, Cell cell, Position player) {
        double along = (player.x() - cell.middleX()) * (door.cameFrom.x() - cell.x())
                + (player.z() - cell.middleZ()) * (door.cameFrom.z() - cell.z());
        return along > 0;
    }
}
