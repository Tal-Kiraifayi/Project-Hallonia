package dev.hallonia.spike.core;

/**
 * How near a monster counts as near. A companion that died waits until none is within {@link #BLOCKS} of where it comes
 * back, up and down too (Respawn). To go to bed the distance is the same sideways and {@link #UP_OR_DOWN_FROM_A_BED} up
 * or down (owner, 2026-12-26, asked how far up or down a monster should still keep the companion out of bed: "5 up or
 * down, like players"; sideways it stays at 10). A player is refused a bed by the game with a monster within 8 blocks
 * sideways and 5 up or down of it (read in the game's 26.3 source, {@code ServerPlayer.startSleepInBed}). The game goes
 * by the monster's whole box; here it is where the monster stands.
 */
public final class MonsterClearance {
    public static final double BLOCKS = 10.0;
    /** The game's own number for a player's bed. */
    public static final double UP_OR_DOWN_FROM_A_BED = 5.0;

    private MonsterClearance() {
    }

    /** True if a monster at this offset from a bed, or from the companion, keeps the companion out of that bed. */
    public static boolean keepsOutOfBed(double across, double up, double along) {
        return Math.abs(across) <= BLOCKS && Math.abs(up) <= UP_OR_DOWN_FROM_A_BED && Math.abs(along) <= BLOCKS;
    }
}
