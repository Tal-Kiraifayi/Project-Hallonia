package dev.hallonia.spike.core;

import java.util.Objects;

/** Where a body stands and which way it faces: what the standing-place rules answer, and what an adapter makes a body at. */
public record Standing(Position at, Facing facing) {
    public Standing {
        Objects.requireNonNull(at, "at");
        Objects.requireNonNull(facing, "facing");
    }

    /** The middle of the block (x, z), at this height, in the same world, facing the same way. */
    public Standing atMiddle(int x, double height, int z) {
        return new Standing(new Position(at.world(), x + 0.5, height, z + 0.5), facing);
    }
}
