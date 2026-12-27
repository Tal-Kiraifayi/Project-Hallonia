package dev.hallonia.spike.core;

/**
 * What a walk of a body over a wall's stub in the row below the feet proves, and what the check should then say
 * (issue #471). No game class: the checks gather the facts, this decides which outcome they stand for.
 *
 * <p>The rule: the room sweep's answer must equal what the body does. "Across" counts only with one sample in which the
 * body stood on the stub (on the ground, feet at the stub's top, its footprint over the stub's box); "stopped" counts
 * only if the body's age went on, it came up to the stub and was held there while being driven. Anything else cannot
 * show the answer, and is "cannot stage", never a pass.
 */
public final class WallWalk {
    /** The game's step height: a body whose feet rose higher than this, with the tolerance, jumped. */
    public static final double STEP_HEIGHT = 0.6;
    /** The tolerance on heights, in blocks. */
    public static final double TOLERANCE = 0.05;
    /** How near the body's box must come to the stub's box, in blocks, to have come up to it. */
    public static final double NEAR = 0.02;
    /**
     * Ticks in a row, driven and at the stub, without moving (under 0.003 a tick), that make a body stopped. A body
     * that slides along the post's corner moves more than that, so it ends as "cannot stage": a failure to look at,
     * never a pass.
     */
    public static final int HELD_TICKS = 20;

    private WallWalk() {
    }

    /** The facts of one walk. {@code heldTicks} is the longest run of driven ticks at the stub with no movement. */
    public record Facts(boolean across, boolean stoodOnTheStub, double highestRise, boolean aged,
            boolean cameUpToTheStub, int heldTicks) {
    }

    public enum Kind { PASS, FAIL, CANNOT_STAGE }

    public record Decision(Kind kind, String why) {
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

    public static Decision decide(boolean sweepGivesRoom, Facts facts) {
        if (facts.highestRise() > STEP_HEIGHT + TOLERANCE) {
            return new Decision(Kind.FAIL, "jumped, not stepped");
        }
        if (!facts.aged()) {
            return new Decision(Kind.CANNOT_STAGE, "the body's age did not go on");
        }
        if (facts.across()) {
            if (!facts.stoodOnTheStub()) {
                return new Decision(Kind.CANNOT_STAGE, "never stood on the post");
            }
            return sweepGivesRoom ? new Decision(Kind.PASS, "") : new Decision(Kind.FAIL, "the body got across");
        }
        if (!facts.cameUpToTheStub()) {
            return new Decision(Kind.CANNOT_STAGE, "the body never came up to the post");
        }
        if (facts.heldTicks() < HELD_TICKS) {
            return new Decision(Kind.CANNOT_STAGE, "the body was not held at the post for " + HELD_TICKS + " ticks");
        }
        return sweepGivesRoom ? new Decision(Kind.FAIL, "the body was stopped") : new Decision(Kind.PASS, "");
    }
}
