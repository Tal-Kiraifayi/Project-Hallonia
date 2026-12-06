package dev.hallonia.spike.core;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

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

    private NearbyCells() {
    }

    /** The cell itself first, then every cell within {@link #ACROSS} across and {@link #UP_OR_DOWN} up or down. */
    public static List<Cell> around(Cell centre) {
        List<Cell> offsets = new ArrayList<>();
        for (int dx = -ACROSS; dx <= ACROSS; dx++) {
            for (int dz = -ACROSS; dz <= ACROSS; dz++) {
                if (dx * dx + dz * dz > ACROSS * ACROSS) {
                    continue;
                }
                for (int dy = -UP_OR_DOWN; dy <= UP_OR_DOWN; dy++) {
                    offsets.add(new Cell(dx, dy, dz));
                }
            }
        }
        offsets.sort(NEAREST_FIRST);
        return offsets.stream().map(offset -> centre.offset(offset.x(), offset.y(), offset.z())).toList();
    }
}
