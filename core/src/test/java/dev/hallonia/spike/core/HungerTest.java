package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.function.Consumer;
import org.junit.jupiter.api.Test;

/**
 * Expectations: the Arithmetic check in HungerChecks (every rule of it is ported here as its own test), and
 * the Hunger and HungerRules Javadoc for the edges the check does not name (healing and starvation pace,
 * the branch order of state(), peaceful, set and eat clamps).
 */
class HungerTest {
    private static final float TOLERANCE = 0.0001F;
    private static final float FULL_HEALTH = 20.0F;

    /** Ticks with natural regeneration on and a full health of 20. Returns the health given. */
    private static float run(Hunger hunger, HungerDifficulty difficulty, float health, int ticks) {
        float healed = 0.0F;
        for (int i = 0; i < ticks; i++) {
            healed += hunger.tick(difficulty, true, health, FULL_HEALTH).healed();
        }
        return healed;
    }

    /** Health taken in 80 ticks at a food level of 0, with the regeneration rule off so peaceful does not refill. */
    private static float starved(HungerDifficulty difficulty, float health, int ticks) {
        Hunger hunger = new Hunger();
        hunger.set(0, 0.0F);
        float taken = 0.0F;
        for (int i = 0; i < ticks; i++) {
            taken += hunger.tick(difficulty, false, health, FULL_HEALTH).starved();
        }
        return taken;
    }

    private static float cost(Consumer<Hunger> action) {
        Hunger hunger = new Hunger();
        action.accept(hunger);
        return hunger.exhaustion();
    }

    // ---- as it was, from a stored record ----

    @Test
    void aRestoredHungerIsAsItWasAlsoWithMoreSaturationThanFood() {
        Hunger hunger = new Hunger();
        hunger.exhaust(3.0F);
        hunger.restore(7, 11.5);
        assertEquals(7, hunger.foodLevel());
        assertEquals(11.5F, hunger.saturation(), 0.0F, "peaceful fills it up over the food level");
        assertEquals(0.0F, hunger.exhaustion(), 0.0F, "not stored");
    }

    @Test
    void aRestoredHungerIsNeverOutsideThePlayersRange() {
        Hunger hunger = new Hunger();
        hunger.restore(99, -1.0);
        assertEquals(20, hunger.foodLevel());
        assertEquals(0.0F, hunger.saturation(), 0.0F);
    }

    // ---- starts as a player ----

    @Test
    void aNewHungerIs20Food() {
        assertEquals(20, new Hunger().foodLevel());
    }

    @Test
    void aNewHungerHas5Saturation() {
        assertEquals(5.0F, new Hunger().saturation(), TOLERANCE);
    }

    @Test
    void aNewHungerHasNoExhaustion() {
        assertEquals(0.0F, new Hunger().exhaustion(), TOLERANCE);
    }

    @Test
    void exhaustionIsCappedAt40() {
        Hunger hunger = new Hunger();
        hunger.exhaust(100.0F);
        assertEquals(40.0F, hunger.exhaustion(), TOLERANCE);
    }

    @Test
    void exhaustionBelowTheCapAdds() {
        Hunger hunger = new Hunger();
        hunger.exhaust(1.5F);
        hunger.exhaust(2.0F);
        assertEquals(3.5F, hunger.exhaustion(), TOLERANCE);
    }

    @Test
    void aRespawnClearsExhaustion() {
        Hunger hunger = new Hunger();
        hunger.exhaust(100.0F);
        hunger.respawn();
        assertEquals(0.0F, hunger.exhaustion(), TOLERANCE);
    }

    @Test
    void aRespawnRestoresFullFoodAndStartSaturation() {
        Hunger hunger = new Hunger();
        hunger.set(3, 0.0F);
        hunger.respawn();
        assertEquals(20, hunger.foodLevel());
        assertEquals(5.0F, hunger.saturation(), TOLERANCE);
    }

    @Test
    void itSprintsAtFoodLevel7() {
        Hunger hunger = new Hunger();
        hunger.set(7, 0.0F);
        assertTrue(hunger.canSprint());
    }

    @Test
    void itDoesNotSprintAtFoodLevel6() {
        Hunger hunger = new Hunger();
        hunger.set(6, 0.0F);
        assertFalse(hunger.canSprint());
    }

    @Test
    void itNeedsFoodBelowFullFood() {
        Hunger hunger = new Hunger();
        hunger.set(19, 0.0F);
        assertTrue(hunger.needsFood());
    }

    @Test
    void itNeedsNoFoodAtFullFood() {
        assertFalse(new Hunger().needsFood());
    }

    @Test
    void setLimitsFoodToTheRangeZeroTo20() {
        Hunger hunger = new Hunger();
        hunger.set(25, 0.0F);
        assertEquals(20, hunger.foodLevel());
        hunger.set(-4, 0.0F);
        assertEquals(0, hunger.foodLevel());
    }

    @Test
    void setLimitsSaturationToTheFoodLevel() {
        Hunger hunger = new Hunger();
        hunger.set(8, 30.0F);
        assertEquals(8.0F, hunger.saturation(), TOLERANCE);
    }

    @Test
    void setBuildsNoExhaustion() {
        Hunger hunger = new Hunger();
        hunger.exhaust(3.0F);
        hunger.set(10, 2.0F);
        assertEquals(0.0F, hunger.exhaustion(), TOLERANCE);
    }

    // ---- spending exhaustion ----

    @Test
    void exactly4ExhaustionSpendsNothing() {
        Hunger hunger = new Hunger();
        hunger.exhaust(4.0F);
        run(hunger, HungerDifficulty.NORMAL, FULL_HEALTH, 1);
        assertEquals(5.0F, hunger.saturation(), TOLERANCE);
    }

    @Test
    void above4ExhaustionOneSaturationIsSpent() {
        Hunger hunger = new Hunger();
        hunger.exhaust(4.1F);
        run(hunger, HungerDifficulty.NORMAL, FULL_HEALTH, 1);
        assertEquals(4.0F, hunger.saturation(), TOLERANCE);
    }

    @Test
    void above4ExhaustionFourOfItGoesWithTheSaturation() {
        Hunger hunger = new Hunger();
        hunger.exhaust(4.1F);
        run(hunger, HungerDifficulty.NORMAL, FULL_HEALTH, 1);
        assertEquals(0.1F, hunger.exhaustion(), TOLERANCE);
    }

    @Test
    void saturationIsSpentBeforeFood() {
        Hunger hunger = new Hunger();
        hunger.set(20, 1.0F);
        hunger.exhaust(8.5F);
        run(hunger, HungerDifficulty.NORMAL, FULL_HEALTH, 1);
        assertEquals(0.0F, hunger.saturation(), TOLERANCE);
    }

    @Test
    void foodIsUntouchedWhileSaturationLasts() {
        Hunger hunger = new Hunger();
        hunger.set(20, 1.0F);
        hunger.exhaust(8.5F);
        run(hunger, HungerDifficulty.NORMAL, FULL_HEALTH, 1);
        assertEquals(20, hunger.foodLevel());
    }

    @Test
    void foodIsSpentOnceSaturationIsGone() {
        Hunger hunger = new Hunger();
        hunger.set(20, 1.0F);
        hunger.exhaust(8.5F);
        run(hunger, HungerDifficulty.NORMAL, FULL_HEALTH, 2);
        assertEquals(19, hunger.foodLevel());
    }

    @Test
    void foodNeverGoesBelowZero() {
        Hunger hunger = new Hunger();
        hunger.set(0, 0.0F);
        hunger.exhaust(40.0F);
        run(hunger, HungerDifficulty.NORMAL, 20.0F, 12);
        assertEquals(0, hunger.foodLevel());
    }

    @Test
    void peacefulNeverSpendsFood() {
        Hunger hunger = new Hunger();
        hunger.set(5, 0.0F);
        hunger.exhaust(40.0F);
        for (int i = 0; i < 9; i++) {
            hunger.tick(HungerDifficulty.PEACEFUL, false, FULL_HEALTH, FULL_HEALTH);
        }
        assertEquals(5, hunger.foodLevel());
    }

    // ---- eating ----

    @Test
    void breadAt17FillsFoodTo20() {
        Hunger hunger = new Hunger();
        hunger.set(17, 0.0F);
        hunger.eat(5, 6.0F);
        assertEquals(20, hunger.foodLevel());
    }

    @Test
    void breadGivesItsSaturation() {
        Hunger hunger = new Hunger();
        hunger.set(17, 0.0F);
        hunger.eat(5, 6.0F);
        assertEquals(6.0F, hunger.saturation(), TOLERANCE);
    }

    @Test
    void twoGoldenApplesAt10Give18Food() {
        Hunger hunger = new Hunger();
        hunger.set(10, 0.0F);
        hunger.eat(4, 9.6F);
        hunger.eat(4, 9.6F);
        assertEquals(18, hunger.foodLevel());
    }

    @Test
    void saturationIsCappedAtTheFoodLevel() {
        Hunger hunger = new Hunger();
        hunger.set(10, 0.0F);
        hunger.eat(4, 9.6F);
        hunger.eat(4, 9.6F);
        assertEquals(18.0F, hunger.saturation(), TOLERANCE);
    }

    // ---- what actions cost ----

    @Test
    void aBlockSprintedCostsOneTenth() {
        assertEquals(0.1F, cost(hunger -> hunger.sprinted(1.0)), TOLERANCE);
    }

    @Test
    void aBlockSwumCostsOneHundredth() {
        assertEquals(0.01F, cost(hunger -> hunger.swam(1.0)), TOLERANCE);
    }

    @Test
    void underHalfACentimetreOfSprintingIsNoMovement() {
        assertEquals(0.0F, cost(hunger -> hunger.sprinted(0.004)), TOLERANCE);
    }

    @Test
    void overHalfACentimetreOfSprintingCountsAsACentimetre() {
        assertEquals(0.001F, cost(hunger -> hunger.sprinted(0.006)), TOLERANCE);
    }

    @Test
    void underHalfACentimetreOfSwimmingIsNoMovement() {
        assertEquals(0.0F, cost(hunger -> hunger.swam(0.004)), TOLERANCE);
    }

    @Test
    void aJumpCosts0Point05() {
        assertEquals(0.05F, cost(hunger -> hunger.exert(HungerExertion.JUMP)), TOLERANCE);
    }

    @Test
    void aSprintingJumpCosts0Point2() {
        assertEquals(0.2F, cost(hunger -> hunger.exert(HungerExertion.SPRINT_JUMP)), TOLERANCE);
    }

    @Test
    void aStrikeCosts0Point1() {
        assertEquals(0.1F, cost(hunger -> hunger.exert(HungerExertion.STRIKE)), TOLERANCE);
    }

    @Test
    void aBlockBrokenCosts0Point005() {
        assertEquals(0.005F, cost(hunger -> hunger.exert(HungerExertion.MINE_BLOCK)), TOLERANCE);
    }

    @Test
    void aTickOfHungerICosts0Point005() {
        assertEquals(0.005F, cost(hunger -> hunger.hungerEffectTick(0)), TOLERANCE);
    }

    @Test
    void aTickOfHungerIIICosts0Point015() {
        assertEquals(0.015F, cost(hunger -> hunger.hungerEffectTick(2)), TOLERANCE);
    }

    @Test
    void exertingAddsToExhaustionAlreadyBuiltUp() {
        Hunger hunger = new Hunger();
        hunger.exhaust(1.0F);
        hunger.exert(HungerExertion.JUMP);
        assertEquals(1.05F, hunger.exhaustion(), TOLERANCE);
    }

    // ---- healing ----

    @Test
    void fullFoodAndFiveSaturationHealFiveSixthsPlusFourSixthsPlusThreeSixthsIn30Ticks() {
        assertEquals(2.0F, run(new Hunger(), HungerDifficulty.NORMAL, 10.0F, 30), TOLERANCE);
    }

    @Test
    void thoseThreeFastHealsLeaveThreeSaturation() {
        Hunger hunger = new Hunger();
        run(hunger, HungerDifficulty.NORMAL, 10.0F, 30);
        assertEquals(3.0F, hunger.saturation(), TOLERANCE);
    }

    @Test
    void thereIsNoHealingWithTheNaturalRegenerationRuleOff() {
        Hunger hunger = new Hunger();
        float healed = 0.0F;
        for (int i = 0; i < 100; i++) {
            healed += hunger.tick(HungerDifficulty.NORMAL, false, 10.0F, FULL_HEALTH).healed();
        }
        assertEquals(0.0F, healed, TOLERANCE);
    }

    @Test
    void fastHealingWaitsTenTicks() {
        assertEquals(0.0F, run(new Hunger(), HungerDifficulty.NORMAL, 10.0F, 9), TOLERANCE);
    }

    @Test
    void aFullSixSaturationHealsOneHealthPoint() {
        Hunger hunger = new Hunger();
        hunger.set(20, 10.0F);
        assertEquals(1.0F, run(hunger, HungerDifficulty.NORMAL, 10.0F, 10), TOLERANCE);
    }

    @Test
    void nothingHealsAtFullHealth() {
        assertEquals(0.0F, run(new Hunger(), HungerDifficulty.NORMAL, FULL_HEALTH, 100), TOLERANCE);
    }

    @Test
    void nothingHealsInThe79TicksBeforeASlowHealAt18Food() {
        Hunger hunger = new Hunger();
        hunger.set(18, 0.0F);
        assertEquals(0.0F, run(hunger, HungerDifficulty.NORMAL, 10.0F, 79), TOLERANCE);
    }

    @Test
    void oneHealthPointIsHealedOnThe80thTickAt18Food() {
        Hunger hunger = new Hunger();
        hunger.set(18, 0.0F);
        assertEquals(1.0F, run(hunger, HungerDifficulty.NORMAL, 10.0F, 80), TOLERANCE);
    }

    @Test
    void aSlowHealCostsSixExhaustionSoFoodDropsTo17() {
        Hunger hunger = new Hunger();
        hunger.set(18, 0.0F);
        run(hunger, HungerDifficulty.NORMAL, 10.0F, 80);
        run(hunger, HungerDifficulty.NORMAL, 11.0F, 1);
        assertEquals(17, hunger.foodLevel());
    }

    @Test
    void atFoodLevel17NothingHeals() {
        Hunger hunger = new Hunger();
        hunger.set(17, 0.0F);
        assertEquals(0.0F, run(hunger, HungerDifficulty.NORMAL, 11.0F, 200), TOLERANCE);
    }

    // ---- the branch state() picks ----

    @Test
    void hurtWithFullFoodAndSaturationHealsFast() {
        assertEquals(Hunger.State.FAST_HEALING, new Hunger().state(true, true));
    }

    @Test
    void hurtWithFullFoodAndNoSaturationHealsSlowly() {
        Hunger hunger = new Hunger();
        hunger.set(20, 0.0F);
        assertEquals(Hunger.State.HEALING, hunger.state(true, true));
    }

    @Test
    void hurtAtFoodLevel19WithSaturationHealsSlowly() {
        Hunger hunger = new Hunger();
        hunger.set(19, 5.0F);
        assertEquals(Hunger.State.HEALING, hunger.state(true, true));
    }

    @Test
    void hurtAtFoodLevel18HealsSlowly() {
        Hunger hunger = new Hunger();
        hunger.set(18, 0.0F);
        assertEquals(Hunger.State.HEALING, hunger.state(true, true));
    }

    @Test
    void hurtAtFoodLevel17IsSteady() {
        Hunger hunger = new Hunger();
        hunger.set(17, 0.0F);
        assertEquals(Hunger.State.STEADY, hunger.state(true, true));
    }

    @Test
    void notHurtIsSteady() {
        assertEquals(Hunger.State.STEADY, new Hunger().state(true, false));
    }

    @Test
    void withTheNaturalRegenerationRuleOffAFedPlayerIsSteady() {
        assertEquals(Hunger.State.STEADY, new Hunger().state(false, true));
    }

    @Test
    void atFoodLevelZeroItStarves() {
        Hunger hunger = new Hunger();
        hunger.set(0, 0.0F);
        assertEquals(Hunger.State.STARVING, hunger.state(true, true));
    }

    @Test
    void atFoodLevelOneItDoesNotStarve() {
        Hunger hunger = new Hunger();
        hunger.set(1, 0.0F);
        assertEquals(Hunger.State.STEADY, hunger.state(true, true));
    }

    // ---- starvation ----

    @Test
    void easyStarvesAbove10Health() {
        assertEquals(1.0F, starved(HungerDifficulty.EASY, 11.0F, 80), TOLERANCE);
    }

    @Test
    void easyStopsAt10Health() {
        assertEquals(0.0F, starved(HungerDifficulty.EASY, 10.0F, 80), TOLERANCE);
    }

    @Test
    void normalStarvesAbove1Health() {
        assertEquals(1.0F, starved(HungerDifficulty.NORMAL, 2.0F, 80), TOLERANCE);
    }

    @Test
    void normalStopsAt1Health() {
        assertEquals(0.0F, starved(HungerDifficulty.NORMAL, 1.0F, 80), TOLERANCE);
    }

    @Test
    void hardStarvesAt1Health() {
        assertEquals(1.0F, starved(HungerDifficulty.HARD, 1.0F, 80), TOLERANCE);
    }

    @Test
    void starvationHitsWaitUntilThe80thTick() {
        assertEquals(0.0F, starved(HungerDifficulty.HARD, 10.0F, 79), TOLERANCE);
    }

    @Test
    void starvationHitsAgainEvery80Ticks() {
        assertEquals(2.0F, starved(HungerDifficulty.HARD, 10.0F, 160), TOLERANCE);
    }

    // ---- peaceful ----

    @Test
    void peacefulHealsOneHealthInTwentyTicks() {
        Hunger hunger = new Hunger();
        hunger.set(10, 0.0F);
        hunger.exhaust(4.5F);
        assertEquals(1.0F, run(hunger, HungerDifficulty.PEACEFUL, 10.0F, 20), TOLERANCE);
    }

    @Test
    void peacefulGivesAFoodPointEveryTenTicksAndTakesNone() {
        Hunger hunger = new Hunger();
        hunger.set(10, 0.0F);
        hunger.exhaust(4.5F);
        run(hunger, HungerDifficulty.PEACEFUL, 10.0F, 20);
        assertEquals(12, hunger.foodLevel());
    }

    @Test
    void peacefulGivesASaturationPointEveryTwentyTicks() {
        Hunger hunger = new Hunger();
        hunger.set(10, 0.0F);
        hunger.exhaust(4.5F);
        run(hunger, HungerDifficulty.PEACEFUL, 10.0F, 20);
        assertEquals(1.0F, hunger.saturation(), TOLERANCE);
    }

    @Test
    void peacefulGivesNothingBackWithTheNaturalRegenerationRuleOff() {
        Hunger hunger = new Hunger();
        hunger.set(10, 0.0F);
        for (int i = 0; i < 20; i++) {
            hunger.tick(HungerDifficulty.PEACEFUL, false, FULL_HEALTH, FULL_HEALTH);
        }
        assertEquals(10, hunger.foodLevel());
    }

    @Test
    void peacefulFoodNeverGoesAboveFull() {
        Hunger hunger = new Hunger();
        run(hunger, HungerDifficulty.PEACEFUL, FULL_HEALTH, 100);
        assertEquals(20, hunger.foodLevel());
    }

    @Test
    void peacefulAddsNoSaturationAt20() {
        Hunger hunger = new Hunger();
        hunger.set(20, 20.0F);
        run(hunger, HungerDifficulty.PEACEFUL, FULL_HEALTH, 100);
        assertEquals(20.0F, hunger.saturation(), TOLERANCE);
    }

    @Test
    void takingOverCopiesFoodSaturationAndExhaustionAndLeavesTheOtherAsItWas() {
        Hunger old = new Hunger();
        old.set(17, 3.0F);
        old.exhaust(2.5F);
        Hunger next = new Hunger();
        next.takeOver(old);
        assertEquals(17, next.foodLevel(), "food level");
        assertEquals(3.0F, next.saturation(), TOLERANCE);
        assertEquals(2.5F, next.exhaustion(), TOLERANCE);
        assertEquals(17, old.foodLevel(), "the old one's food level");
        assertEquals(3.0F, old.saturation(), TOLERANCE);
        assertEquals(2.5F, old.exhaustion(), TOLERANCE);
    }

    @Test
    void takingOverCopiesTheHealthTimerSoTheNextHealComesWhenTheOldOnesWouldHave() {
        Hunger old = new Hunger();
        old.set(19, 0.0F);
        // Hurt, fed enough to heal slowly: the timer counts 30 of its 80 ticks.
        for (int i = 0; i < 30; i++) {
            old.tick(HungerDifficulty.NORMAL, true, 10.0F, FULL_HEALTH);
        }
        Hunger next = new Hunger();
        next.takeOver(old);
        for (int i = 0; i < 49; i++) {
            assertEquals(0.0F, next.tick(HungerDifficulty.NORMAL, true, 10.0F, FULL_HEALTH).healed(), TOLERANCE,
                    "healed at tick " + (i + 1));
        }
        assertEquals(1.0F, next.tick(HungerDifficulty.NORMAL, true, 10.0F, FULL_HEALTH).healed(), TOLERANCE,
                "healed at the 50th tick, the 80th in all");
    }

    @Test
    void takingOverCopiesThePeacefulClockSoFoodComesBackWhenTheOldOnesWouldHave() {
        Hunger old = new Hunger();
        old.set(10, 0.0F);
        run(old, HungerDifficulty.PEACEFUL, FULL_HEALTH, 15);
        assertEquals(11, old.foodLevel(), "one point back at the 10th tick");
        Hunger next = new Hunger();
        next.takeOver(old);
        run(next, HungerDifficulty.PEACEFUL, FULL_HEALTH, 4);
        assertEquals(11, next.foodLevel(), "food after the 19th tick in all");
        run(next, HungerDifficulty.PEACEFUL, FULL_HEALTH, 1);
        assertEquals(12, next.foodLevel(), "food at the 20th tick in all");
        assertEquals(1.0F, next.saturation(), TOLERANCE, "a point of saturation at the 20th tick");
    }
}
