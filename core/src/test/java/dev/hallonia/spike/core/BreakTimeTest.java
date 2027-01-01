package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** Expectations: BreakTime Javadoc (divisors, factors, 61 and 10 ticks, 5-tick rest) and the log numbers in GatherChecks. */
class BreakTimeTest {
    private static final float LOG_HARDNESS = 2.0F;
    private static final float IRON_AXE_SPEED = 6.0F;
    private static final float BARE_HAND_SPEED = 1.0F;
    private static final float DELTA = 1e-6F;

    @Test
    void anOakLogTakes61TicksByHand() {
        float damage = BreakTime.damagePerTick(LOG_HARDNESS, BARE_HAND_SPEED, true, false, true);
        assertEquals(61, BreakTime.ticks(damage));
    }

    @Test
    void anOakLogTakes10TicksWithAnIronAxe() {
        float damage = BreakTime.damagePerTick(LOG_HARDNESS, IRON_AXE_SPEED, true, false, true);
        assertEquals(10, BreakTime.ticks(damage));
    }

    @Test
    void sixtyAdditionsOfOneSixtiethStopShortOfOne() {
        assertEquals(61, BreakTime.ticks(1.0F / 60.0F));
    }

    @Test
    void theHandRests5TicksAfterABlock() {
        assertEquals(5, BreakTime.REST_AFTER_BLOCK);
    }

    @Test
    void damageIsSpeedOverHardnessOver30WithTheRightTool() {
        assertEquals(0.1F, BreakTime.damagePerTick(LOG_HARDNESS, IRON_AXE_SPEED, true, false, true), DELTA);
    }

    @Test
    void damageIsSpeedOverHardnessOver100WithTheWrongTool() {
        assertEquals(0.005F, BreakTime.damagePerTick(LOG_HARDNESS, BARE_HAND_SPEED, false, false, true), DELTA);
    }

    @Test
    void headUnderWaterTakesAFifthOfTheSpeed() {
        assertEquals(0.02F, BreakTime.damagePerTick(LOG_HARDNESS, IRON_AXE_SPEED, true, true, true), DELTA);
    }

    @Test
    void offTheGroundTakesAFifthOfTheSpeed() {
        assertEquals(0.02F, BreakTime.damagePerTick(LOG_HARDNESS, IRON_AXE_SPEED, true, false, false), DELTA);
    }

    @Test
    void underWaterAndOffTheGroundTakeAFifthAndAFifthAgain() {
        assertEquals(0.004F, BreakTime.damagePerTick(LOG_HARDNESS, IRON_AXE_SPEED, true, true, false), DELTA);
    }

    @Test
    void aBlockWithNegativeHardnessDoesNoDamage() {
        assertEquals(0.0F, BreakTime.damagePerTick(-1.0F, IRON_AXE_SPEED, true, false, true));
    }

    @Test
    void noDamageCannotBreak() {
        assertTrue(BreakTime.cannotBreak(0.0F));
    }

    @Test
    void damageTooSmallToEverAddUpCannotBreak() {
        assertTrue(BreakTime.cannotBreak(Float.MIN_VALUE));
    }

    @Test
    void aBlockThatTakesAnHourOfHittingCanStillBreak() {
        assertFalse(BreakTime.cannotBreak(1.0F / 72_000.0F));
    }

    /** BreakTime's least damage: a millionth a tick still breaks a block; below it the block counts as unbreakable. */
    @Test
    void aMillionthATickStillBreaksAndTheNextSmallerDamageDoesNot() {
        assertFalse(BreakTime.cannotBreak(1.0E-6F));
        assertTrue(BreakTime.cannotBreak(Math.nextDown(1.0E-6F)));
    }

    @Test
    void damageThatIsNotANumberCannotBreak() {
        assertTrue(BreakTime.cannotBreak(Float.NaN));
    }

    @Test
    void ticksForABlockThatCannotBeBrokenIsRefused() {
        assertThrows(IllegalArgumentException.class, () -> BreakTime.ticks(0.0F));
    }

    @Test
    void ticksForNegativeDamageIsRefused() {
        assertThrows(IllegalArgumentException.class, () -> BreakTime.ticks(-0.5F));
    }

    @Test
    void damageOfExactlyOneIsInstant() {
        assertTrue(BreakTime.isInstant(1.0F));
    }

    @Test
    void damageJustBelowOneIsNotInstant() {
        assertFalse(BreakTime.isInstant(Math.nextDown(1.0F)));
    }

    @Test
    void damageAboveOneIsInstant() {
        assertTrue(BreakTime.isInstant(1.5F));
    }

    @Test
    void anInstantBlockNeedsNoTicksOfHitting() {
        assertEquals(0, BreakTime.ticks(1.0F));
    }

    @Test
    void damageJustBelowOneTakesTwoTicks() {
        assertEquals(2, BreakTime.ticks(Math.nextDown(1.0F)));
    }

    @Test
    void halfADamagePerTickTakesTwoTicks() {
        assertEquals(2, BreakTime.ticks(0.5F));
    }

    @Test
    void aBlockWithNoHardnessIsInstant() {
        assertTrue(BreakTime.isInstant(BreakTime.damagePerTick(0.0F, BARE_HAND_SPEED, true, false, true)));
    }
}
