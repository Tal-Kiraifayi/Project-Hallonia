package dev.hallonia.spike.core;

/**
 * Slimes and magma cubes hurt by touch, and the game's touch rule names only players and iron golems, so they chase a
 * companion and can never damage it. This is the rule that gives a companion the same touch damage; each platform has
 * the cube make its own melee attack.
 */
public final class CubeTouch {
    /** Cubes whose box overlaps the body's box grown by this many blocks are looked at. */
    public static final double SEARCH = 3.0;
    /** A cube touches the body when its box grown by this many blocks overlaps the body's. */
    public static final double MARGIN = 0.1;
    private static final int SMALLEST = 1;

    private CubeTouch() {
    }

    /** As in the game: the smallest slime is harmless, and a magma cube of any size burns. */
    public static boolean hurts(boolean isMagmaCube, int size) {
        return isMagmaCube || size > SMALLEST;
    }
}
