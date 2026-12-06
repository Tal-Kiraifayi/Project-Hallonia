package dev.hallonia.spike.core;

import java.util.OptionalDouble;

/**
 * The port through which the way-finding sees the world: two questions about one cell, in plain numbers. The
 * game side answers them for a body one block wide and two tall; what counts as standing room, a floor, water
 * or harm is the adapter's to say, and the rules it follows are written beside it.
 */
public interface Terrain {
    /**
     * The height a body stands at with its feet in this cell, or empty if it cannot stand there: no floor, no
     * room for the body above the floor, something harmful, or a closed door or gate.
     */
    OptionalDouble standingHeight(int x, int y, int z);

    /**
     * True if a body can pass through this cell at its bottom: nothing it would collide with, and nothing
     * harmful, in the two cells from here up. Floor is not asked for: a body can pass over a drop.
     */
    boolean hasRoom(int x, int y, int z);

    default OptionalDouble standingHeight(Cell cell) {
        return standingHeight(cell.x(), cell.y(), cell.z());
    }

    default boolean hasRoom(Cell cell) {
        return hasRoom(cell.x(), cell.y(), cell.z());
    }
}
