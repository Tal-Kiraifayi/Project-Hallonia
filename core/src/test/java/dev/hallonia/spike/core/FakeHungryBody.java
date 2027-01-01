package dev.hallonia.spike.core;

import java.util.OptionalInt;

/** A body for the tests of hunger: every answer is a field, and healing and starving change its health. */
final class FakeHungryBody implements HungryBody {
    Position at = new Position("world", 0.0, 1.0, 0.0);
    boolean onTheGround = true;
    boolean underWater;
    boolean inWater;
    double upwardSpeed;
    OptionalInt hungerEffect = OptionalInt.empty();
    double health = 20.0;
    HungerDifficulty difficulty = HungerDifficulty.NORMAL;

    @Override
    public Position at() {
        return at;
    }

    @Override
    public boolean isOnTheGround() {
        return onTheGround;
    }

    @Override
    public boolean isUnderWater() {
        return underWater;
    }

    @Override
    public boolean isInWater() {
        return inWater;
    }

    @Override
    public double upwardSpeed() {
        return upwardSpeed;
    }

    @Override
    public OptionalInt hungerEffect() {
        return hungerEffect;
    }

    @Override
    public double health() {
        return health;
    }

    @Override
    public double greatestHealth() {
        return 20.0;
    }

    @Override
    public void heal(float gained) {
        health += gained;
    }

    @Override
    public void starve(float lost) {
        health -= lost;
    }

    @Override
    public HungerDifficulty difficulty() {
        return difficulty;
    }

    @Override
    public boolean healsNaturally() {
        return true;
    }
}
