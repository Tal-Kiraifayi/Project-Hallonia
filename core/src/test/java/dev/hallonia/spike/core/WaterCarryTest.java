package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * The model: a tick, then an ask. The player keeps its share of the speed before the move (water 0.9 at a sprint,
 * air 0.91, Dolphin's Grace 0.96) and gets the push of the tick after (water 0.02, air 0.026). The body is kept by
 * the game's share (water 0.8, the others as the player's) and is asked what it reads: in water or not, and the keep
 * and carry it works out then.
 */
class WaterCarryTest {
    private static final double KEEP = 0.9;
    private static final double CARRY = 0.9 / 0.8;
    private static final double WATER_PUSH = 0.02;
    private static final double AIR_PUSH = 0.026;
    private static final double TOP_SPEED = WATER_PUSH / (1.0 - KEEP);
    private static final double EXACT = 1e-12;

    @Test
    void whatTheFirstAskReadsIsNeverMadeGood() {
        assertEquals(1.0, new WaterCarry().factor(0.1, Gait.SPRINTING, true, KEEP, CARRY), 0.0);
    }

    @Test
    void aSprintedTickInStillWaterIsMadeGoodToAPlayersNineTenths() {
        WaterCarry carry = asked(Gait.SPRINTING, true, 0.2);
        assertEquals(0.9 * 0.2, 0.8 * 0.2 * carry.factor(0.8 * 0.2, Gait.SPRINTING, true, KEEP, CARRY), EXACT);
    }

    @Test
    void anAirTickIsLeftAsTheGameMadeIt() {
        WaterCarry carry = asked(Gait.SPRINTING, true, 0.2);
        assertEquals(1.0, carry.factor(0.91 * 0.2, Gait.SPRINTING, true, KEEP, CARRY), 0.0);
    }

    @Test
    void aTickWithDolphinsGraceIsLeftEvenWhenTheGraceHasEndedByTheAsk() {
        WaterCarry carry = asked(Gait.SPRINTING, true, 0.2);
        assertEquals(1.0, carry.factor(0.96 * 0.2, Gait.SPRINTING, true, KEEP, CARRY), 0.0);
    }

    @Test
    void aKnockThatLeftMoreThanTheSprintKeepsIsLeftAsItIs() {
        WaterCarry carry = asked(Gait.SPRINTING, true, 0.2);
        assertEquals(1.0, carry.factor(0.8 * 0.2 + 0.3, Gait.SPRINTING, true, KEEP, CARRY), 0.0);
    }

    @Test
    void aBodyTheServerDidNotTickIsLeftAndSoIsOneAskedTwiceInATick() {
        WaterCarry carry = asked(Gait.SPRINTING, true, 0.2);
        assertEquals(1.0, carry.factor(0.2, Gait.SPRINTING, true, KEEP, CARRY), 0.0);
    }

    @Test
    void aBodyAWallStoppedIsMadeGoodByTheCarryAtMost() {
        WaterCarry carry = asked(Gait.SPRINTING, true, 0.2);
        assertEquals(1.0, carry.factor(0.0, Gait.SPRINTING, true, KEEP, CARRY), 0.0);
        assertEquals(0.9 * 0.1, 0.8 * 0.1 * carry.factor(0.8 * 0.1, Gait.SPRINTING, true, KEEP, CARRY), EXACT);
    }

    @Test
    void aTickThatBeganOnLandIsNotMadeGoodBecauseItsKeepWasNotTheWaters() {
        WaterCarry carry = asked(Gait.SPRINTING, false, 0.28);
        assertEquals(1.0, carry.factor(0.546 * 0.28, Gait.SPRINTING, true, KEEP, CARRY), 0.0);
    }

    @Test
    void aDryReadIsAnAirTickAndNotMadeGood() {
        WaterCarry carry = asked(Gait.SPRINTING, true, 0.2);
        assertEquals(1.0, carry.factor(0.8 * 0.2, Gait.SPRINTING, false, KEEP, CARRY), 0.0);
    }

    @Test
    void aWalkIsNeverMadeGoodNorIsASprintThatFollowsOne() {
        assertEquals(1.0, asked(Gait.WALKING, true, 0.1).factor(0.08, Gait.WALKING, true, KEEP, CARRY), 0.0);
        assertEquals(1.0, asked(Gait.WALKING, true, 0.1).factor(0.08, Gait.SPRINTING, true, KEEP, CARRY), 0.0);
        assertEquals(1.0, asked(Gait.SPRINTING, true, 0.1).factor(0.08, Gait.WALKING, true, KEEP, CARRY), 0.0);
    }

    @Test
    void aHundredTicksOfStillWaterGoTheSameWayAsAPlayersAndEndAtTheTopSpeed() {
        Model model = new Model();
        for (int tick = 0; tick < 100; tick++) {
            model.tick(0.9, 0.8, true, WATER_PUSH, WATER_PUSH);
            assertEquals(model.player, model.body, EXACT, "tick " + tick);
        }
        assertTrue(model.body <= TOP_SPEED, "never above the top speed " + model.body);
        assertEquals(TOP_SPEED, model.body, 1e-4);
    }

    /** Ysera's case: out of the water read wet, one air tick, back in and read wet again, for 200 ticks. */
    @Test
    void oneAirTickBetweenTwoWetReadsAlternatingForTwoHundredTicksIsNeverFasterThanAPlayer() {
        Model model = new Model();
        for (int tick = 0; tick < 200; tick++) {
            boolean waterTick = tick % 2 == 0;
            double next = waterTick ? AIR_PUSH : WATER_PUSH;
            model.tick(waterTick ? 0.9 : 0.91, waterTick ? 0.8 : 0.91, true, WATER_PUSH, next);
            assertTrue(model.body <= model.player + EXACT, "tick " + tick + " " + model.body + " " + model.player);
            if (tick > 20) {
                assertTrue(model.body >= 0.85 * model.player, "tick " + tick + " " + model.body + " " + model.player);
            }
        }
    }

    @Test
    void graceEndingBetweenTwoAsksIsNeverFasterThanAPlayer() {
        Model model = new Model();
        for (int tick = 0; tick < 20; tick++) {
            model.tick(0.96, 0.96, true, WATER_PUSH, WATER_PUSH, 0.96, 1.0);
            assertEquals(model.player, model.body, EXACT, "tick " + tick);
        }
        model.tick(0.96, 0.96, true, WATER_PUSH, WATER_PUSH);
        assertEquals(model.player, model.body, EXACT, "the tick that had the grace, asked without it");
        model.tick(0.9, 0.8, true, WATER_PUSH, WATER_PUSH);
        assertTrue(model.body <= model.player + EXACT);
    }

    @Test
    void aKnockInWaterIsNeverFasterThanAPlayer() {
        Model model = settledInWater();
        model.knock(0.3);
        model.tick(0.9, 0.8, true, WATER_PUSH, WATER_PUSH);
        assertTrue(model.body <= model.player + EXACT, model.body + " " + model.player);
    }

    @Test
    void aWallThatStopsTheBodyInWaterGivesAPlayersSpeedAndHalfAWallToo() {
        Model model = settledInWater();
        model.wall(0.5);
        model.tick(0.9, 0.8, true, WATER_PUSH, WATER_PUSH);
        assertEquals(model.player, model.body, EXACT, "half a wall");
        model.wall(0.0);
        model.tick(0.9, 0.8, true, WATER_PUSH, WATER_PUSH);
        assertEquals(model.player, model.body, EXACT, "a whole wall");
    }

    @Test
    void aCurrentWithTheBodyIsNeverFasterThanAPlayer() {
        Model model = settledInWater();
        model.current(0.014);
        model.tick(0.9, 0.8, true, WATER_PUSH, WATER_PUSH);
        assertTrue(model.body <= model.player + EXACT, model.body + " " + model.player);
    }

    @Test
    void aCurrentAgainstTheBodyIsMadeGoodExactly() {
        Model model = settledInWater();
        model.current(-0.014);
        model.tick(0.9, 0.8, true, WATER_PUSH, WATER_PUSH);
        assertEquals(model.player, model.body, EXACT);
    }

    private static Model settledInWater() {
        Model model = new Model();
        for (int tick = 0; tick < 30; tick++) {
            model.tick(0.9, 0.8, true, WATER_PUSH, WATER_PUSH);
        }
        return model;
    }

    private static WaterCarry asked(Gait gait, boolean inWater, double speed) {
        WaterCarry carry = new WaterCarry();
        carry.remember(speed, gait, inWater);
        return carry;
    }

    /** A sprinting player and a sprinting body, side by side, speeds before the move. */
    private static final class Model {
        private final WaterCarry carry = new WaterCarry();
        private double player = WATER_PUSH;
        private double body = WATER_PUSH;
        private double current;
        private double left = 1.0;
        private double knock;

        Model() {
            carry.remember(body, Gait.SPRINTING, true);
        }

        void tick(double playerKeep, double bodyKeep, boolean readInWater, double bodyPush, double playerPush) {
            tick(playerKeep, bodyKeep, readInWater, bodyPush, playerPush, KEEP, CARRY);
        }

        void tick(double playerKeep, double bodyKeep, boolean readInWater, double bodyPush, double playerPush,
                double keepAtTheAsk, double carryAtTheAsk) {
            double kept = bodyKeep * (body + current) * left + knock;
            double playerKept = playerKeep * (player + current) * left + knock;
            current = 0.0;
            left = 1.0;
            knock = 0.0;
            double factor = carry.factor(kept, Gait.SPRINTING, readInWater, keepAtTheAsk, carryAtTheAsk);
            body = kept * factor + bodyPush;
            player = playerKept + playerPush;
            carry.remember(body, Gait.SPRINTING, readInWater);
        }

        /** A current's push, added before the move of the next tick. */
        void current(double speed) {
            current = speed;
        }

        /** A knock, added after the next tick's slowdown and before the ask. */
        void knock(double speed) {
            knock = speed;
        }

        /** The share of the speed a wall leaves in the next tick's move, before its slowdown. */
        void wall(double share) {
            left = share;
        }
    }
}
