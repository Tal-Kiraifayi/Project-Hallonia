package dev.hallonia.spike.core;

import java.util.Objects;

/**
 * Where something is: its world's name and its coordinates, in the game's blocks. A value: nobody changes one they were
 * handed; a moved position is a new one. An adapter makes one from the game's own place, so the rules never hold a game
 * object.
 */
public record Position(String world, double x, double y, double z) {
    public Position {
        Objects.requireNonNull(world, "world");
    }

    /** The block a body's feet are in here: each coordinate rounded down to a whole block. */
    public Cell cell() {
        return new Cell((int) Math.floor(x), (int) Math.floor(y), (int) Math.floor(z));
    }

    /** This position moved by these amounts, in the same world. */
    public Position offset(double dx, double dy, double dz) {
        return new Position(world, x + dx, y + dy, z + dz);
    }

    /**
     * The square of the straight-line distance to a position in the same world, height counted. Positions in two
     * worlds have no distance between them: asking for one throws, as the game's own measure does.
     */
    public double squaredDistanceTo(Position other) {
        if (!world.equals(other.world)) {
            throw new IllegalArgumentException("No distance between a position in " + world + " and one in "
                    + other.world);
        }
        double dx = x - other.x;
        double dy = y - other.y;
        double dz = z - other.z;
        return dx * dx + dy * dy + dz * dz;
    }
}
