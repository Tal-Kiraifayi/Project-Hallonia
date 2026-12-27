package dev.hallonia.spike.core;

import java.util.ArrayList;
import java.util.List;

/**
 * What a walk of a body over a wall's stub in the row below the feet must show (issue #471). No game class: the checks
 * gather the facts, this holds the geometry and the judgement they share.
 *
 * <p>The check asks for one outcome: the room sweep says "room", the body stood on the stub in one grounded tick, came
 * across, and never rose above the step limit. Anything else fails, naming which it was. If a body is ever stopped
 * here, the check fails and the sweep's answer has to be decided anew.
 */
public final class WallWalk {
    /** The game's step height: a body whose feet rose higher than this, with the tolerance, jumped. */
    public static final double STEP_HEIGHT = 0.6;
    /** The tolerance on heights, in blocks. */
    public static final double TOLERANCE = 0.05;
    /** How near the body's box must come to the stub's box, in blocks, to have touched it. */
    public static final double NEAR = 0.02;

    private WallWalk() {
    }

    /** The overlap of a body's footprint (square, half-width {@code half}) with a box: negative is the gap along the
     * axis it lies furthest apart on; positive means they overlap on both axes. */
    public static double overlap(double bodyX, double bodyZ, double half, double minX, double minZ, double maxX,
            double maxZ) {
        double alongX = Math.min(bodyX + half, maxX) - Math.max(bodyX - half, minX);
        double alongZ = Math.min(bodyZ + half, maxZ) - Math.max(bodyZ - half, minZ);
        return Math.min(alongX, alongZ);
    }

    /** True if feet at {@code rise} above the rest height are at the stub's top, {@code stub} above it. */
    public static boolean isAtTheTop(double rise, double stub) {
        return Math.abs(rise - stub) <= TOLERANCE / 5;
    }

    /** What failed, in words, in a fixed order; empty if the walk shows what the check asks for. */
    public static List<String> failures(boolean sweepGivesRoom, boolean stoodOnTheStub, boolean across,
            double highestRise) {
        List<String> failed = new ArrayList<>();
        if (!sweepGivesRoom) {
            failed.add("the sweep says no room");
        }
        if (highestRise > STEP_HEIGHT + TOLERANCE) {
            failed.add("the body jumped");
        }
        if (!stoodOnTheStub) {
            failed.add("the body never stood on the post");
        }
        if (!across) {
            failed.add("the body did not come across");
        }
        return failed;
    }
}
