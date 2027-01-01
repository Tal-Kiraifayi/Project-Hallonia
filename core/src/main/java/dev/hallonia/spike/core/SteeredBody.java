package dev.hallonia.spike.core;

/**
 * A body that {@link Steering} walks: what it asks of the body and what it has the body do. Each platform's adapter
 * answers it for its mannequin, in the way that platform can move one.
 */
public interface SteeredBody extends WalkingBody {
    boolean isInWater();

    /** How many ticks the body has lived. It stands still while the server does not tick the body. */
    int ageInTicks();

    /** The game's time, in ticks, of the world the body is in. */
    long gameTime();

    /** How many chunks round a player the server ticks entities in, in the world the body is in. */
    int simulationDistanceInChunks();

    /** Turns the body and its head to face this way. */
    void face(Facing facing);

    /** From now on it jumps whenever it can, or swims up in water; or does neither. */
    void jump(boolean jumps);

    /** One tick of walking straight ahead in the direction of {@code yaw}, at this gait. */
    void walk(float yaw, Gait gait);

    /** Nothing walks it any more: what it still has of its speed, friction takes. */
    void stopWalking();
}
