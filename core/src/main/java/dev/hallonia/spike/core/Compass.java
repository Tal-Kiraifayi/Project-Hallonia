package dev.hallonia.spike.core;

/**
 * The way from one place to another as one of the eight compass words, for chat lines: "south-west". The
 * axes are the game's: +X is east and +Z is south, so north is -Z.
 */
public final class Compass {
    private static final String[] WINDS = {
        "north", "north-east", "east", "south-east", "south", "south-west", "west", "north-west"};
    private static final double DEGREES_PER_WIND = 360.0 / 8;

    private Compass() {
    }

    /** The word for the way {@code dx} east and {@code dz} south point. Straight south if both are 0. */
    public static String way(double dx, double dz) {
        double degreesFromNorth = Math.toDegrees(Math.atan2(dx, -dz));
        return WINDS[Math.floorMod(Math.round(degreesFromNorth / DEGREES_PER_WIND), WINDS.length)];
    }
}
