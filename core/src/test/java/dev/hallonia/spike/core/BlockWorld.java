package dev.hallonia.spike.core;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.OptionalDouble;
import java.util.Set;

/**
 * A fake {@link Terrain} for the tests: blocks with a height, and boards one block tall set upright on the edge
 * between two cells, nothing else. A full block is 1.0 tall, a fence post 1.5. It answers the questions by the
 * rules the Paper adapter follows: a body stands on the top of the block below it (one that reaches at least to
 * this cell), with nothing in the cells its 1.8 blocks of height take up; it has room where this cell and the one
 * over it are empty. A board is in no cell's middle: it only stops a body crossing its edge, at the heights it
 * stands at. A diagonal step passes the corner where four edges meet, so a board on any of them stops it.
 */
final class BlockWorld implements Terrain {
    static final double FULL = 1.0;
    static final double FENCE = 1.5;
    private static final double BODY_HEIGHT = 1.8;
    private final Map<Cell, Double> blocks = new HashMap<>();
    /** Boards, by the cell at the lower x or z of the edge and the edge's direction from it (+x or +z). */
    private final Set<List<Integer>> boards = new HashSet<>();

    /**
     * A board one block tall, set upright in the block (x, y, z) on its edge towards (dx, dz), one of the four
     * sides.
     */
    BlockWorld board(int x, int y, int z, int dx, int dz) {
        boards.add(edge(x, y, z, dx, dz));
        return this;
    }

    /** A row of boards on the edges towards (dx, dz) of the blocks from (x1, z1) to (x2, z2), at height y. */
    BlockWorld boards(int x1, int z1, int x2, int z2, int y, int dx, int dz) {
        for (int x = Math.min(x1, x2); x <= Math.max(x1, x2); x++) {
            for (int z = Math.min(z1, z2); z <= Math.max(z1, z2); z++) {
                board(x, y, z, dx, dz);
            }
        }
        return this;
    }

    private static List<Integer> edge(int x, int y, int z, int dx, int dz) {
        return dx < 0 || dz < 0 ? List.of(x + dx, y, z + dz, -dx, -dz) : List.of(x, y, z, dx, dz);
    }

    @Override
    public boolean hasRoomAcross(int x, int z, int dx, int dz, double feet) {
        if (dx != 0 && dz != 0) {
            return isOpen(x, z, dx, 0, feet) && isOpen(x, z, 0, dz, feet) && isOpen(x + dx, z, 0, dz, feet)
                    && isOpen(x, z + dz, dx, 0, feet);
        }
        return isOpen(x, z, dx, dz, feet);
    }

    /** True if no board on the side edge from (x, z) towards (dx, dz) stands between the two heights a body takes up. */
    private boolean isOpen(int x, int z, int dx, int dz, double feet) {
        for (int y = (int) Math.floor(feet); y < feet + BODY_HEIGHT; y++) {
            if (boards.contains(edge(x, y, z, dx, dz))) {
                return false;
            }
        }
        return true;
    }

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
