package dev.hallonia.spike.core;

import java.util.ArrayList;
import java.util.Comparator;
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
 *
 * <p>For the look down a column for a standing place: water cells, floated in at half a block up as the Paper adapter
 * floats a body; harmful cells, neither stood in nor on, nor passed; and the lowest height of the world, below which it
 * answers nothing, so a test can see that nothing below it was asked.
 */
final class BlockWorld implements Terrain {
    static final double FULL = 1.0;
    static final double FENCE = 1.5;
    private static final double BODY_HEIGHT = 1.8;
    private final Map<Cell, Double> blocks = new HashMap<>();
    /** Boards, by the cell at the lower x or z of the edge and the edge's direction from it (+x or +z). */
    private final Set<List<Integer>> boards = new HashSet<>();
    private final Set<Cell> water = new HashSet<>();
    private final Set<Cell> harmful = new HashSet<>();
    /** Every cell the look down a column asked about, by any of its questions. */
    private final Set<Cell> asked = new HashSet<>();
    /** Every sweep from where a body stands that was asked for, with what it was asked with. */
    private final List<SweepFrom> sweeps = new ArrayList<>();
    private int lowest = -64;

    /** What {@link #hasRoomFrom} was asked with. */
    record SweepFrom(double x, double z, Cell to, double feet) {
    }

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

    /**
     * A walk from where the body stands to the cell's column, one block at a time along x, then along z: it has room
     * if each of those steps does across ({@link #hasRoomAcross}). The body's own place only says which column it
     * starts in.
     */
    @Override
    public boolean hasRoomFrom(double x, double z, Cell to, double feet) {
        sweeps.add(new SweepFrom(x, z, to, feet));
        int column = (int) Math.floor(x);
        int row = (int) Math.floor(z);
        while (column != to.x()) {
            int step = Integer.signum(to.x() - column);
            if (!hasRoomAcross(column, row, step, 0, feet)) {
                return false;
            }
            column += step;
        }
        while (row != to.z()) {
            int step = Integer.signum(to.z() - row);
            if (!hasRoomAcross(column, row, 0, step, feet)) {
                return false;
            }
            row += step;
        }
        return true;
    }

    /** The sweeps from where a body stands, in the order they were asked for. */
    List<SweepFrom> sweepsAsked() {
        return List.copyOf(sweeps);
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

    /** Water in this cell: a source, with nothing it collides with. */
    BlockWorld water(int x, int y, int z) {
        water.add(new Cell(x, y, z));
        return this;
    }

    /** Something harmful in this cell (lava, fire and the like), with nothing it collides with. */
    BlockWorld harmful(int x, int y, int z) {
        harmful.add(new Cell(x, y, z));
        return this;
    }

    /** The lowest height a block can be at in this world. */
    BlockWorld lowest(int height) {
        lowest = height;
        return this;
    }

    /** The cells asked about by the look down a column, below or at {@code height}, lowest first. */
    List<Cell> askedAtOrBelow(int height) {
        return asked.stream().filter(cell -> cell.y() <= height).sorted(Comparator.comparingInt(Cell::y)).toList();
    }

    BlockWorld remove(int x, int y, int z) {
        blocks.remove(new Cell(x, y, z));
        return this;
    }

    @Override
    public OptionalDouble standingHeight(int x, int y, int z) {
        Cell here = new Cell(x, y, z);
        asked.add(here);
        if (water.contains(here)) {
            return water.contains(here.above()) || !hasRoomAt(x, z, y + 0.5) ? OptionalDouble.empty()
                    : OptionalDouble.of(y + 0.5);
        }
        if (blocks.containsKey(here) || harmful.contains(here) || harmful.contains(here.below())) {
            return OptionalDouble.empty();
        }
        Double below = blocks.get(new Cell(x, y - 1, z));
        if (below == null || below < FULL) {
            return OptionalDouble.empty();
        }
        double floor = y - 1 + below;
        for (int up = y + 1; up < floor + BODY_HEIGHT; up++) {
            if (blocks.containsKey(new Cell(x, up, z)) || harmful.contains(new Cell(x, up, z))) {
                return OptionalDouble.empty();
            }
        }
        return OptionalDouble.of(floor);
    }

    @Override
    public int lowestHeight() {
        return lowest;
    }

    @Override
    public boolean isWater(int x, int y, int z) {
        asked.add(new Cell(x, y, z));
        return water.contains(new Cell(x, y, z));
    }

    @Override
    public boolean isHarmful(int x, int y, int z) {
        asked.add(new Cell(x, y, z));
        return harmful.contains(new Cell(x, y, z));
    }

    /** A block of any height in the cell is in the way of a body falling down its column. */
    @Override
    public boolean isInTheWay(int x, int y, int z) {
        asked.add(new Cell(x, y, z));
        return blocks.containsKey(new Cell(x, y, z));
    }

    /**
     * Nothing it collides with and nothing harmful over the body's height from its feet: no block, and no harmful cell,
     * in a cell the body's 1.8 reaches into, and no block below reaching above its feet.
     */
    @Override
    public boolean hasRoomAt(int x, int z, double feet) {
        int lowestCell = (int) Math.floor(feet);
        Double below = blocks.get(new Cell(x, lowestCell - 1, z));
        if (below != null && lowestCell - 1 + below > feet) {
            return false;
        }
        for (int y = lowestCell; y < feet + BODY_HEIGHT; y++) {
            Cell cell = new Cell(x, y, z);
            boolean filledBelowTheFeet = blocks.containsKey(cell) && y + blocks.get(cell) <= feet;
            if (harmful.contains(cell) || blocks.containsKey(cell) && !filledBelowTheFeet) {
                return false;
            }
        }
        return true;
    }

    @Override
    public boolean hasRoom(int x, int y, int z) {
        return !blocks.containsKey(new Cell(x, y, z)) && !blocks.containsKey(new Cell(x, y + 1, z));
    }
}
