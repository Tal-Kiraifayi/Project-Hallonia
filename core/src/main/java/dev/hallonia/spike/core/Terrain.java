package dev.hallonia.spike.core;

import java.util.OptionalDouble;

/**
 * The port through which the way-finding and the standing-place rules see the world, in plain numbers. The game side
 * answers for a body 0.6 wide and 1.8 tall standing at the middle of a cell; what counts as standing room, a floor,
 * water or harm is the adapter's to say, and the rules it follows are written beside it. Asking never loads a chunk.
 *
 * <p>The first two are about one cell. The third is about the edge between two: a board set upright at the side
 * of a cell, a pane, or the end of a thin wall a corner would cut past, is in neither cell's middle and still
 * stops a body crossing from one to the other. The fourth is the third's sweep from where a body stands, not from a
 * cell's middle. The last five are what the look straight down a column for a standing
 * place asks.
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

    /**
     * True if a body standing where it is, its middle at (x, z) and its feet at {@code feet}, can move straight across
     * to the middle of the cell's column touching nothing it would collide with: the sweep of {@link #hasRoomAcross},
     * from the body's own place rather than a cell's middle. A rail the body is pressed against, and moves away from,
     * does not count.
     */
    boolean hasRoomFrom(double x, double z, Cell to, double feet);

    /** The lowest height a block can be at in this world: nothing is looked for below it. */
    int lowestHeight();

    /** True if this cell is water. False in a chunk that is not loaded. */
    boolean isWater(int x, int y, int z);

    /** True if what is in this cell hurts a body standing on it or in it. False in a chunk that is not loaded. */
    boolean isHarmful(int x, int y, int z);

    /**
     * True if a body at the middle of this cell, anywhere in its height, would collide with something in it: a body
     * falling down this column lands on it or in it. True in a chunk that is not loaded.
     */
    boolean isInTheWay(int x, int y, int z);

    /**
     * True if a body with its feet at this height, in the middle of this column, has nothing it collides with and
     * nothing harmful over its whole height. False in a chunk that is not loaded.
     */
    boolean hasRoomAt(int x, int z, double feet);

    default OptionalDouble standingHeight(Cell cell) {
        return standingHeight(cell.x(), cell.y(), cell.z());
    }

    default boolean hasRoom(Cell cell) {
        return hasRoom(cell.x(), cell.y(), cell.z());
    }
}
