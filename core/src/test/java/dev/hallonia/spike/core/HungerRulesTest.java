package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/**
 * Expectations: the numbers HungerChecks states for a player (20 food, 5 saturation, 4 and 40 exhaustion,
 * sprint level 6, heal level 18, 80 and 10 ticks, 6 per health point, peaceful 10 and 20 ticks, the per-block
 * costs) and README items for the demo. Each constant is named for its game source in its Javadoc.
 */
class HungerRulesTest {
    private static final float TOLERANCE = 1e-6F;

    @Test
    void foodRunsToTwenty() {
        assertEquals(20, HungerRules.MAX_FOOD);
    }

    @Test
    void aNewPlayerHasFiveSaturation() {
        assertEquals(5.0F, HungerRules.START_SATURATION, TOLERANCE);
    }

    @Test
    void aPointIsSpentAboveFourExhaustion() {
        assertEquals(4.0F, HungerRules.EXHAUSTION_DROP, TOLERANCE);
    }

    @Test
    void exhaustionIsCappedAtForty() {
        assertEquals(40.0F, HungerRules.MAX_EXHAUSTION, TOLERANCE);
    }

    @Test
    void thereIsNoSprintingAtSixOrBelow() {
        assertEquals(6, HungerRules.SPRINT_LEVEL);
    }

    @Test
    void aHurtPlayerHealsAtEighteen() {
        assertEquals(18, HungerRules.HEAL_LEVEL);
    }

    @Test
    void slowHealsAndStarvationAreEightyTicksApart() {
        assertEquals(80, HungerRules.HEALTH_TICKS);
    }

    @Test
    void fastHealsAreTenTicksApart() {
        assertEquals(10, HungerRules.SATURATED_HEALTH_TICKS);
    }

    @Test
    void oneHealthPointCostsSixExhaustion() {
        assertEquals(6.0F, HungerRules.EXHAUSTION_PER_HEALTH, TOLERANCE);
    }

    @Test
    void aHealOrStarvationHitIsOneHealthPoint() {
        assertEquals(1.0F, HungerRules.HEALTH_STEP, TOLERANCE);
    }

    @Test
    void sprintingCostsATenthPerBlock() {
        assertEquals(0.1F, HungerRules.SPRINT_PER_BLOCK, TOLERANCE);
    }

    @Test
    void swimmingCostsAHundredthPerBlock() {
        assertEquals(0.01F, HungerRules.SWIM_PER_BLOCK, TOLERANCE);
    }

    @Test
    void walkingIsFree() {
        assertEquals(0.0F, HungerRules.WALK_PER_BLOCK, TOLERANCE);
    }

    @Test
    void aBlockIsAHundredCentimetres() {
        assertEquals(100.0F, HungerRules.CENTIMETRES_PER_BLOCK, TOLERANCE);
    }

    @Test
    void theHungerEffectCostsAFiveThousandthPerTick() {
        assertEquals(0.005F, HungerRules.HUNGER_EFFECT_PER_TICK, TOLERANCE);
    }

    @Test
    void peacefulHealsEveryTwentyTicks() {
        assertEquals(20, HungerRules.PEACEFUL_HEALTH_TICKS);
    }

    @Test
    void peacefulFeedsEveryTenTicks() {
        assertEquals(10, HungerRules.PEACEFUL_FOOD_TICKS);
    }

    @Test
    void peacefulStopsToppingSaturationUpAtTwenty() {
        assertEquals(20.0F, HungerRules.MAX_SATURATION, TOLERANCE);
    }
}
