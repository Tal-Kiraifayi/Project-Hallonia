package dev.hallonia.spike.core;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * The cells near a place, nearest first, for finding the nearest one a body can stand in: round a spot that is not one
 * itself ({@link #around}: a bed, a spawn point, the place a body last stood, now built over), or within a reach of
 * where one stands ({@link #withinReachOf}: an owner who joins with no ground beside them). A cell's distance is the
 * one straight across to its middle ({@link HorizontalDistance}), so across counts before height: a place on the same
 * level is taken before one a block up or down at the same distance; ties go the same way every time.
 */
public final class NearbyCells {
    /** Hallonia's own: how far across from the spot a place may be, in blocks. */
    public static final int ACROSS = 3;
    /** Hallonia's own: how far above or below the spot a place may be, in blocks. */
    public static final int UP_OR_DOWN = 2;

    /** A cell, how far its middle is straight across from where one stands, and how many blocks above their feet. */
    private record Near(Cell cell, double across, int up) {
    }

    /** At the same distance across: the smaller height difference, up before down, the lower x, the lower z. */
    private static final Comparator<Near> NEAREST_FIRST = Comparator.comparingDouble(Near::across)
            .thenComparingInt(near -> Math.abs(near.up()))
            .thenComparingInt(near -> -near.up())
            .thenComparingInt(near -> near.cell().x())
            .thenComparingInt(near -> near.cell().z());
    /**
     * {@link #around}'s cells by their offset from its centre, worked out once: from the middle of a block, a column is
     * as far off as its offset.
     */
    private static final List<Cell> OFFSETS = withinReachOf(0.5, 0, 0.5, ACROSS, UP_OR_DOWN);

    private NearbyCells() {
    }

    /** The cell itself first, then every cell within {@link #ACROSS} across and {@link #UP_OR_DOWN} up or down. */
    public static List<Cell> around(Cell centre) {
        return OFFSETS.stream().map(offset -> centre.offset(offset.x(), offset.y(), offset.z())).toList();
    }

    /**
     * Every cell whose middle is within {@code reach} blocks, straight across, of where one stands at {@code x} and
     * {@code z}, and no more than {@code upOrDown} above or below the block at {@code y} their feet are in. Worked out
     * afresh each time, as the order changes with where in their block they stand. A column within the reach is never
     * more columns than the reach from their own, along x or along z, so the square of that many each way holds them
     * all.
     */
    public static List<Cell> withinReachOf(double x, int y, double z, int reach, int upOrDown) {
        Cell feet = new Cell((int) Math.floor(x), y, (int) Math.floor(z));
        List<Near> within = new ArrayList<>();
        for (int dx = -reach; dx <= reach; dx++) {
            for (int dz = -reach; dz <= reach; dz++) {
                Cell column = feet.offset(dx, 0, dz);
                double across = HorizontalDistance.between(column.middleX(), column.middleZ(), x, z);
                if (across > reach) {
                    continue;
                }
                for (int up = -upOrDown; up <= upOrDown; up++) {
                    within.add(new Near(column.offset(0, up, 0), across, up));
                }
            }
        }
        within.sort(NEAREST_FIRST);
        return within.stream().map(Near::cell).toList();
    }
}
