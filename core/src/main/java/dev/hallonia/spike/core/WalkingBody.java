package dev.hallonia.spike.core;

/** A body that walks: where it stands, and whether it is on the ground. */
public interface WalkingBody extends BodyState {
    /** True if the body is on the ground; false in the air, half way up a jump or falling. */
    boolean isOnTheGround();
}
