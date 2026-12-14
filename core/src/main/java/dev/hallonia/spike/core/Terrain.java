package dev.hallonia.spike.core;

import java.util.OptionalDouble;

/**
 * The port through which the way-finding sees the world: three questions, in plain numbers. The game side
 * answers them for a body 0.6 wide and 1.8 tall standing at the middle of a cell; what counts as standing room,
 * a floor, water or harm is the adapter's to say, and the rules it follows are written beside it.
 *
 * <p>The first two are about one cell. The third is about the edge between two: a board set upright at the side
 * of a cell, a pane, or the end of a thin wall a corner would cut past, is in neither cell's middle and still
 * stops a body crossing from one to the other.
 */
public interface Terrain {
    /**
     * The height a body stands at with its feet in this cell, or empty if it cannot stand there: nothing under
     * its footprint holds it, no room for the body above the floor, something harmful, or a closed door or gate.
     */
    OptionalDouble standingHeight(int x, int y, int z);

    /**
     * True if a body can pass through this cell at its bottom: nothing it would collide with, and nothing
     * harmful, in the two cells from here up. Floor is not asked for: a body can pass over a drop.
     */
    boolean hasRoom(int x, int y, int z);

    /**
     * True if a body with its feet at height {@code feet} can move straight across from the middle of the column
     * (x, z) to the middle of the column (x + dx, z + dz), each of dx and dz -1, 0 or 1, touching nothing it would
     * collide with on the way. Whether it can stand at either end is the other two questions'.
     */
    boolean hasRoomAcross(int x, int z, int dx, int dz, double feet);

    default OptionalDouble standingHeight(Cell cell) {
        return standingHeight(cell.x(), cell.y(), cell.z());
    }

    default boolean hasRoom(Cell cell) {
        return hasRoom(cell.x(), cell.y(), cell.z());
    }
}
