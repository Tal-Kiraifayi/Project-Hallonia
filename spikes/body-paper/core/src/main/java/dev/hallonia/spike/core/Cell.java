package dev.hallonia.spike.core;

/** The block a body's feet are in, by its whole-block coordinates. */
public record Cell(int x, int y, int z) {
    public Cell offset(int dx, int dy, int dz) {
        return new Cell(x + dx, y + dy, z + dz);
    }

    public Cell above() {
        return offset(0, 1, 0);
    }

    public Cell below() {
        return offset(0, -1, 0);
    }

    /** The cell's middle, across: where a body walking cell to cell aims. */
    public double middleX() {
        return x + 0.5;
    }

    /** The cell's middle, along. */
    public double middleZ() {
        return z + 0.5;
    }

    /** Straight-line distance between the two cells, counting height. */
    public double distanceTo(Cell other) {
        return Math.sqrt(squaredDistanceTo(other));
    }

    public int squaredDistanceTo(Cell other) {
        int dx = other.x - x;
        int dy = other.y - y;
        int dz = other.z - z;
        return dx * dx + dy * dy + dz * dz;
    }
}
