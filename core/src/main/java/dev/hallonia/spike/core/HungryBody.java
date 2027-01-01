package dev.hallonia.spike.core;

import java.util.OptionalInt;

/** A companion's body and its world as its hunger sees them ({@link HungerUpkeep}); each platform's adapter answers. */
public interface HungryBody {
    Position at();

    boolean isOnTheGround();

    /** True with the eyes under water. */
    boolean isUnderWater();

    boolean isInWater();

    /** How fast it moves upward now, in blocks a tick; below 0 as it falls. */
    double upwardSpeed();

    /** The amplifier of the Hunger effect on it, 0 for level I; empty without that effect. */
    OptionalInt hungerEffect();

    double health();

    double greatestHealth();

    /** Heals it as being well fed heals a player. */
    void heal(float health);

    /** Hurts it as starving hurts a player. */
    void starve(float health);

    HungerDifficulty difficulty();

    /** Whether its world lets health come back by itself (the game rule). */
    boolean healsNaturally();
}
