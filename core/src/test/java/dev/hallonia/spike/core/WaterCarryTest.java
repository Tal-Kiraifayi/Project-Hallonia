package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class WaterCarryTest {
    private static final double CARRY = 0.9 / 0.8;
    private static final double PUSH = 0.02;
    private static final double TOP_SPEED = PUSH / (1.0 - 0.9);

    @Test
    void theFirstCallScalesNothing() {
        assertEquals(1.0, new WaterCarry().factorAt(5, Gait.SPRINTING, true, CARRY), 0.0);
    }

    @Test
    void aSprintOnTheNextAgeInWaterIsScaled() {
        WaterCarry carry = new WaterCarry();
        carry.factorAt(5, Gait.SPRINTING, true, CARRY);
        assertEquals(CARRY, carry.factorAt(6, Gait.SPRINTING, true, CARRY), 0.0);
    }

    @Test
    void walkingIsNeverScaled() {
        WaterCarry carry = new WaterCarry();
        carry.factorAt(5, Gait.WALKING, true, CARRY);
        assertEquals(1.0, carry.factorAt(6, Gait.WALKING, true, CARRY), 0.0);
    }

    @Test
    void aSprintAfterAWalkIsNotScaled() {
        WaterCarry carry = new WaterCarry();
        carry.factorAt(5, Gait.WALKING, true, CARRY);
        assertEquals(1.0, carry.factorAt(6, Gait.SPRINTING, true, CARRY), 0.0);
    }

    @Test
    void aWalkAfterASprintIsNotScaled() {
        WaterCarry carry = new WaterCarry();
        carry.factorAt(5, Gait.SPRINTING, true, CARRY);
        assertEquals(1.0, carry.factorAt(6, Gait.WALKING, true, CARRY), 0.0);
    }

    @Test
    void outOfWaterIsNotScaled() {
        WaterCarry carry = new WaterCarry();
        carry.factorAt(5, Gait.SPRINTING, true, CARRY);
        assertEquals(1.0, carry.factorAt(6, Gait.SPRINTING, false, CARRY), 0.0);
    }

    @Test
    void askedAgainAtTheSameAgeItScalesNothingAndKeepsTheFirstAnswer() {
        WaterCarry carry = new WaterCarry();
        carry.factorAt(5, Gait.SPRINTING, true, CARRY);
        assertEquals(CARRY, carry.factorAt(6, Gait.SPRINTING, true, CARRY), 0.0);
        for (int again = 0; again < 20; again++) {
            assertEquals(1.0, carry.factorAt(6, Gait.SPRINTING, true, CARRY), 0.0, "call " + again);
        }
        assertEquals(CARRY, carry.factorAt(7, Gait.SPRINTING, true, CARRY), 0.0);
    }

    @Test
    void aSkippedAgeIsNotScaledBecauseTheBodyWasSlowedMoreThanOnce() {
        WaterCarry carry = new WaterCarry();
        carry.factorAt(5, Gait.SPRINTING, true, CARRY);
        assertEquals(1.0, carry.factorAt(7, Gait.SPRINTING, true, CARRY), 0.0);
    }

    /** The player: the push, the move, then the slowdown of 0.9; the speed before the move settles at 0.2. */
    @Test
    void aHundredTicksOfACleanSprintGoTheSameWayAsAPlayersAndEndAtTheTopSpeed() {
        WaterCarry carry = new WaterCarry();
        double player = 0.0;
        double stored = 0.0;
        double body = 0.0;
        for (int age = 0; age < 100; age++) {
            player = player * 0.9 + PUSH;
            body = stored * carry.factorAt(age, Gait.SPRINTING, true, CARRY) + PUSH;
            stored = body * 0.8;
            assertEquals(player, body, 1e-12, "age " + age);
        }
        assertTrue(body <= TOP_SPEED, "never above the top speed " + body);
        assertEquals(TOP_SPEED, body, 1e-4);
    }

    /** A body held by the server is asked many times at one age and spends no push; it must not grow. */
    @Test
    void aBodyHeldAndAskedManyTimesNeverGoesAboveTheTopSpeed() {
        WaterCarry carry = new WaterCarry();
        double stored = 0.0;
        double body = 0.0;
        double fastest = 0.0;
        int age = 0;
        int pushedAge = -1;
        for (int tick = 0; tick < 100; tick++) {
            if (tick % 7 != 3) {
                stored = body * 0.8;
                age++;
            }
            for (int call = 0; call < 3; call++) {
                double factor = carry.factorAt(age, Gait.SPRINTING, true, CARRY);
                if (pushedAge != age) {
                    body = stored * factor + PUSH;
                    pushedAge = age;
                }
            }
            fastest = Math.max(fastest, body);
        }
        assertTrue(fastest <= TOP_SPEED, "fastest " + fastest);
        assertTrue(fastest > 0.19, "it still gets there " + fastest);
    }
}
