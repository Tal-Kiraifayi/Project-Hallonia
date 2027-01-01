package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/** The numbers are the game's, 26.3: {@code Player.getFlyingSpeed} and {@code LivingEntity.travelInWater}. */
class GaitPhysicsTest {
    private static final double EXACT = 0.0;
    private static final double FLOAT_ROUNDING = 1e-6;

    @Test
    void walkingInTheAirGainsTwoHundredthsATick() {
        assertEquals(0.02, GaitPhysics.airPush(Gait.WALKING), EXACT);
    }

    @Test
    void sprintingInTheAirGainsTwentySixThousandthsATick() {
        assertEquals(0.026, GaitPhysics.airPush(Gait.SPRINTING), EXACT);
    }

    /** A mannequin gets a walker's 0.02 from the game itself: a sprint lacks 0.006, a walk nothing. */
    @Test
    void theGameLeavesASprintersLastSixThousandthsOutInTheAir() {
        assertEquals(0.006, GaitPhysics.airPushTheGameLeavesOut(Gait.SPRINTING), 1e-12);
        assertEquals(0.0, GaitPhysics.airPushTheGameLeavesOut(Gait.WALKING), EXACT);
    }

    @Test
    void walkingInWaterKeepsEightTenthsATick() {
        assertEquals(0.8, GaitPhysics.waterKeep(Gait.WALKING, 0.0, true, false), EXACT);
    }

    @Test
    void sprintingInWaterKeepsNineTenthsATick() {
        assertEquals(0.9, GaitPhysics.waterKeep(Gait.SPRINTING, 0.0, true, false), EXACT);
    }

    @Test
    void dolphinsGraceKeepsNinetySixHundredthsAtEitherPace() {
        assertEquals(0.96, GaitPhysics.waterKeep(Gait.WALKING, 0.0, true, true), EXACT);
        assertEquals(0.96, GaitPhysics.waterKeep(Gait.SPRINTING, 0.0, true, true), EXACT);
    }

    @Test
    void fullWaterEfficiencyOnTheGroundKeepsTheDragFloorAtEitherPace() {
        assertEquals(0.546, GaitPhysics.waterKeep(Gait.WALKING, 1.0, true, false), FLOAT_ROUNDING);
        assertEquals(0.546, GaitPhysics.waterKeep(Gait.SPRINTING, 1.0, true, false), FLOAT_ROUNDING);
    }

    @Test
    void offTheGroundOnlyHalfTheWaterEfficiencyCounts() {
        double sprint = 0.9 + (0.546 - 0.9) * 0.5;
        double walk = 0.8 + (0.546 - 0.8) * 0.5;
        assertEquals(sprint, GaitPhysics.waterKeep(Gait.SPRINTING, 1.0, false, false), FLOAT_ROUNDING);
        assertEquals(walk, GaitPhysics.waterKeep(Gait.WALKING, 1.0, false, false), FLOAT_ROUNDING);
    }

    @Test
    void aHalfEfficiencyBlendsHalfWayToTheFloor() {
        double expected = 0.9 + (0.546 - 0.9) * 0.5;
        assertEquals(expected, GaitPhysics.waterKeep(Gait.SPRINTING, 0.5, true, false), FLOAT_ROUNDING);
    }

    @Test
    void theCarryWithNoEfficiencyIsNineTenthsOverEightTenths() {
        assertEquals(0.9 / 0.8, GaitPhysics.waterCarry(0.0, true, false), 1e-12);
    }

    @Test
    void theCarryIsOneWhereBothPacesKeepTheSame() {
        assertEquals(1.0, GaitPhysics.waterCarry(1.0, true, false), FLOAT_ROUNDING);
        assertEquals(1.0, GaitPhysics.waterCarry(0.0, true, true), EXACT);
    }

    @Test
    void theCarryWithHalfEfficiencyIsTheRatioOfTheTwoBlendedKeeps() {
        double sprint = 0.9 + (0.546 - 0.9) * 0.5;
        double walk = 0.8 + (0.546 - 0.8) * 0.5;
        assertEquals(sprint / walk, GaitPhysics.waterCarry(0.5, true, false), FLOAT_ROUNDING);
    }
}
