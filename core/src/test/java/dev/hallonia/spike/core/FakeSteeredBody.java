package dev.hallonia.spike.core;

import java.util.Optional;

/**
 * A fake {@link SteeredBody} for the tests: it stands on the ground where the test puts it, and keeps the last thing
 * it was told of each kind. Nothing moves it and no tick passes for it but by the test's word. Like a body walked by
 * input, it keeps walking until it is told to stop.
 */
final class FakeSteeredBody implements SteeredBody {
    private Position at;
    private int age;
    boolean inWater;
    boolean onTheGround = true;
    int simulationDistance = 10;
    /** The gait it walks at; empty while nothing walks it. */
    Optional<Gait> walks = Optional.empty();
    boolean jumps;
    Facing faces = new Facing(0.0F, 0.0F);
    /** How many times it was walked. */
    int strides;

    FakeSteeredBody(Position at) {
        this.at = at;
    }

    void moveTo(Position place) {
        at = place;
    }

    /** The server ticks it once. */
    void lives() {
        age++;
    }

    @Override
    public Standing standing() {
        return new Standing(at, faces);
    }

    @Override
    public boolean isOnTheGround() {
        return onTheGround;
    }

    @Override
    public boolean isInWater() {
        return inWater;
    }

    @Override
    public int ageInTicks() {
        return age;
    }

    @Override
    public long gameTime() {
        return age;
    }

    @Override
    public int simulationDistanceInChunks() {
        return simulationDistance;
    }

    @Override
    public void face(Facing facing) {
        faces = facing;
    }

    @Override
    public void jump(boolean nowJumps) {
        jumps = nowJumps;
    }

    @Override
    public void walk(float yaw, Gait gait) {
        walks = Optional.of(gait);
        strides++;
    }

    @Override
    public void stopWalking() {
        walks = Optional.empty();
    }
}
