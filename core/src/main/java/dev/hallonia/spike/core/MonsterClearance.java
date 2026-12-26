package dev.hallonia.spike.core;

/**
 * The one distance the repository means by "no monster near": a monster within this many blocks, each way, of a place.
 * It is the distance a companion that died waits for before it comes back (Respawn), and the one a companion goes to
 * bed by.
 */
public final class MonsterClearance {
    public static final double BLOCKS = 10.0;

    private MonsterClearance() {
    }

    /** True if a monster at this offset from a place is near it. */
    public static boolean isNear(double across, double up, double along) {
        return Math.abs(across) <= BLOCKS && Math.abs(up) <= BLOCKS && Math.abs(along) <= BLOCKS;
    }
}
