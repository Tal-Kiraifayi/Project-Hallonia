package dev.hallonia.spike.core;

import java.util.HashMap;
import java.util.Map;
import java.util.OptionalDouble;

/**
 * A fake {@link Terrain} for the tests: blocks with a height, nothing else. A full block is 1.0 tall, a fence
 * post 1.5. It answers the two questions by the rule the Paper adapter follows: a body stands on the top of
 * the block below it (one that reaches at least to this cell), with nothing in the cells its 1.8 blocks of
 * height take up; it has room where this cell and the one over it are empty.
 */
final class BlockWorld implements Terrain {
    static final double FULL = 1.0;
    static final double FENCE = 1.5;
    private static final double BODY_HEIGHT = 1.8;
    private final Map<Cell, Double> blocks = new HashMap<>();

    BlockWorld block(int x, int y, int z, double height) {
        blocks.put(new Cell(x, y, z), height);
        return this;
    }

    BlockWorld solid(int x, int y, int z) {
        return block(x, y, z, FULL);
    }

    /** Full blocks over a box, both corners included. */
    BlockWorld fill(int x1, int y1, int z1, int x2, int y2, int z2) {
        for (int x = Math.min(x1, x2); x <= Math.max(x1, x2); x++) {
            for (int y = Math.min(y1, y2); y <= Math.max(y1, y2); y++) {
                for (int z = Math.min(z1, z2); z <= Math.max(z1, z2); z++) {
                    solid(x, y, z);
                }
            }
        }
        return this;
    }

    /** A floor of full blocks at height 0, so bodies stand in cells at height 1. */
    BlockWorld floor(int x1, int z1, int x2, int z2) {
        return fill(x1, 0, z1, x2, 0, z2);
    }

    /** A wall two blocks tall on the floor: not to be walked through or jumped. */
    BlockWorld wall(int x1, int z1, int x2, int z2) {
        return fill(x1, 1, z1, x2, 2, z2);
    }

    BlockWorld remove(int x, int y, int z) {
        blocks.remove(new Cell(x, y, z));
        return this;
    }

    @Override
    public OptionalDouble standingHeight(int x, int y, int z) {
        if (blocks.containsKey(new Cell(x, y, z))) {
            return OptionalDouble.empty();
        }
        Double below = blocks.get(new Cell(x, y - 1, z));
        if (below == null || below < FULL) {
            return OptionalDouble.empty();
        }
        double floor = y - 1 + below;
        for (int up = y + 1; up < floor + BODY_HEIGHT; up++) {
            if (blocks.containsKey(new Cell(x, up, z))) {
                return OptionalDouble.empty();
            }
        }
        return OptionalDouble.of(floor);
    }

    @Override
    public boolean hasRoom(int x, int y, int z) {
        return !blocks.containsKey(new Cell(x, y, z)) && !blocks.containsKey(new Cell(x, y + 1, z));
    }
}
