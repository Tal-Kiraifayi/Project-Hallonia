package dev.hallonia.spike.core;

/** Which way a body turns to face a place, in the game's degrees ({@link Facing}). */
public final class Aim {
    /** Straight above or below a place there is no distance across; the pitch is then worked out over this much. */
    private static final double LEAST_ACROSS = 0.001;

    private Aim() {
    }

    /** From one position towards another; their worlds are not asked. */
    public static Facing at(Position from, Position to) {
        double rise = to.y() - from.y();
        double across = Math.max(HorizontalDistance.between(from.x(), from.z(), to.x(), to.z()), LEAST_ACROSS);
        return new Facing(yaw(from.x(), from.z(), to.x(), to.z()), (float) -Math.toDegrees(Math.atan2(rise, across)));
    }

    /** The yaw from one point towards another, height not asked. */
    public static float yaw(double fromX, double fromZ, double toX, double toZ) {
        return (float) Math.toDegrees(Math.atan2(-(toX - fromX), toZ - fromZ));
    }
}
