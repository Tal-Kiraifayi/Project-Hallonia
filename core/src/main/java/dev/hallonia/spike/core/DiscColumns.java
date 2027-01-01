package dev.hallonia.spike.core;

import java.util.ArrayList;
import java.util.List;

/** The offsets of the columns of a disc round a centre, in the order a search visits them: east-west first. */
public final class DiscColumns {
    private DiscColumns() {
    }

    /**
     * Every (dx, dz) from -reach to +reach, {@code reach} being the range rounded up, whose distance from the centre is
     * at most the range. Ordered by dx, then dz, each rising. The cell's y is 0.
     */
    public static List<Cell> offsets(double range) {
        List<Cell> columns = new ArrayList<>();
        int reach = (int) Math.ceil(range);
        for (int dx = -reach; dx <= reach; dx++) {
            for (int dz = -reach; dz <= reach; dz++) {
                if (Math.hypot(dx, dz) <= range) {
                    columns.add(new Cell(dx, 0, dz));
                }
            }
        }
        return columns;
    }
}
