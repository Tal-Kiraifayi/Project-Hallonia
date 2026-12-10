package dev.hallonia.spike.core;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The cells round one, nearest first, for finding the nearest place a body can stand near a spot that is not one
 * itself: a bed, a spawn point, the place a body last stood, now built over. Across counts before height, so a
 * place on the same level is taken before one a block up or down at the same distance; ties go the same way every
 * time.
 */
public final class NearbyCells {
    /** Hallonia's own: how far across from the spot a place may be, in blocks. */
    public static final int ACROSS = 3;
    /** Hallonia's own: how far above or below the spot a place may be, in blocks. */
    public static final int UP_OR_DOWN = 2;

    private static final Comparator<Cell> NEAREST_FIRST = Comparator.<Cell>comparingInt(cell -> cell.x() * cell.x() + cell.z() * cell.z())
            .thenComparingInt(cell -> Math.abs(cell.y()))
            .thenComparingInt(cell -> -cell.y())
            .thenComparingInt(Cell::x)
            .thenComparingInt(Cell::z);
    /**
     * The sorted offsets of each reach asked for, worked out the first time it is asked and kept: two reaches so far.
     */
    private static final Map<List<Integer>, List<Cell>> OFFSETS = new ConcurrentHashMap<>();

    private NearbyCells() {
    }

    /** The cell itself first, then every cell within {@link #ACROSS} across and {@link #UP_OR_DOWN} up or down. */
    public static List<Cell> around(Cell centre) {
        return around(centre, ACROSS, UP_OR_DOWN);
    }

    /**
     * As {@link #around(Cell)}, with a reach of the caller's own: every cell whose column is within {@code across}
     * blocks straight across of the centre's, as the work area's search counts its 16 blocks (a column's offset within
     * the range), and within {@code upOrDown} up or down.
     */
    public static List<Cell> around(Cell centre, int across, int upOrDown) {
        return offsets(across, upOrDown).stream().map(offset -> centre.offset(offset.x(), offset.y(), offset.z()))
                .toList();
    }

    /**
     * The cells round where one stands, at {@code x} and {@code z} as they are with their feet in the block at
     * {@code y}. For now the answer of {@link #around(Cell, int, int)} for their block.
     */
    public static List<Cell> withinReachOf(double x, int y, double z, int reach, int upOrDown) {
        return around(new Cell((int) Math.floor(x), y, (int) Math.floor(z)), reach, upOrDown);
    }

    /**
     * The offsets of a reach from its centre, sorted nearest first: worked out once for each reach, then the same list.
     */
    static List<Cell> offsets(int across, int upOrDown) {
        return OFFSETS.computeIfAbsent(List.of(across, upOrDown), reach -> sortedOffsets(across, upOrDown));
    }

    private static List<Cell> sortedOffsets(int across, int upOrDown) {
        List<Cell> offsets = new ArrayList<>();
        for (int dx = -across; dx <= across; dx++) {
            for (int dz = -across; dz <= across; dz++) {
                if (dx * dx + dz * dz > across * across) {
                    continue;
                }
                for (int dy = -upOrDown; dy <= upOrDown; dy++) {
                    offsets.add(new Cell(dx, dy, dz));
                }
            }
        }
        offsets.sort(NEAREST_FIRST);
        return List.copyOf(offsets);
    }
}
