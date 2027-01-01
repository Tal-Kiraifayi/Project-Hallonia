package dev.hallonia.spike.core;

/** How far and which way a place lies from the owner, as the companion says it: "20 blocks east". */
public record Bearing(int blocks, String way) {
    /** The whole blocks straight across, rounded, and the compass word ({@link Compass}) from the owner to the place. */
    public static Bearing of(double ownerX, double ownerZ, double placeX, double placeZ) {
        int blocks = (int) Math.round(HorizontalDistance.between(ownerX, ownerZ, placeX, placeZ));
        return new Bearing(blocks, Compass.way(placeX - ownerX, placeZ - ownerZ));
    }
}
