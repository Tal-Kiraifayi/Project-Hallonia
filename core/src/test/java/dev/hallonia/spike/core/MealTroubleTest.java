package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** Expectations: MealTrouble Javadoc. */
class MealTroubleTest {
    private static final int TRIES = 4;
    private static final int REST = 6;
    private final MealTrouble trouble = new MealTrouble(TRIES, REST);

    private void throwTimes(int times) {
        for (int i = 0; i < times; i++) {
            assertEquals(MealTrouble.Answer.GO_ON, trouble.threw(), "throw " + (i + 1) + " is under the limit");
        }
    }

    private void restFully() {
        for (int ask = 0; ask < REST; ask++) {
            assertFalse(trouble.mayTry(), "ask " + (ask + 1) + " of the rest");
        }
    }

    @Test
    void theThrowThatReachesTheLimitAnswersRestNowAndTellOnce() {
        throwTimes(TRIES - 1);
        assertEquals(MealTrouble.Answer.REST_AND_TELL, trouble.threw());
    }

    @Test
    void theDefaultsAreAHundredTriesAndAMinute() {
        MealTrouble standard = new MealTrouble();
        for (int i = 1; i < MealTrouble.MEAL_TRIES; i++) {
            assertEquals(MealTrouble.Answer.GO_ON, standard.threw());
        }
        assertEquals(MealTrouble.Answer.REST_AND_TELL, standard.threw());
        for (int ask = 0; ask < MealTrouble.MEAL_REST_TICKS; ask++) {
            assertFalse(standard.mayTry());
        }
        assertTrue(standard.mayTry());
        assertEquals(100, MealTrouble.MEAL_TRIES);
        assertEquals(1200, MealTrouble.MEAL_REST_TICKS);
    }

    @Test
    void anAskWithNothingToEatOrAPieceGivenBackChangesNothing() {
        throwTimes(TRIES - 1);
        // Ticks that found nothing to eat, or put a piece back, call nothing on the rule; only asks are made.
        assertTrue(trouble.mayTry());
        assertTrue(trouble.mayTry());
        assertEquals(MealTrouble.Answer.REST_AND_TELL, trouble.threw());
    }

    @Test
    void aMealEatenToItsEndStartsTheCountAgain() {
        throwTimes(TRIES - 1);
        trouble.eaten();
        throwTimes(TRIES - 1);
        assertEquals(MealTrouble.Answer.REST_AND_TELL, trouble.threw());
    }

    @Test
    void theRestLastsExactlyTheAsksItIsGiven() {
        throwTimes(TRIES - 1);
        trouble.threw();
        restFully();
        assertTrue(trouble.mayTry(), "the ask after the rest is tried");
        assertTrue(trouble.mayTry());
    }

    @Test
    void theOwnerIsToldOncePerTrouble() {
        throwTimes(TRIES - 1);
        assertEquals(MealTrouble.Answer.REST_AND_TELL, trouble.threw());
        restFully();
        throwTimes(TRIES - 1);
        assertEquals(MealTrouble.Answer.REST, trouble.threw());
        restFully();
        throwTimes(TRIES - 1);
        assertEquals(MealTrouble.Answer.REST, trouble.threw());
    }

    @Test
    void theOwnerIsToldAgainAfterAMealEatenAndANewTrouble() {
        throwTimes(TRIES - 1);
        assertEquals(MealTrouble.Answer.REST_AND_TELL, trouble.threw());
        restFully();
        trouble.eaten();
        throwTimes(TRIES - 1);
        assertEquals(MealTrouble.Answer.REST_AND_TELL, trouble.threw());
    }

    @Test
    void aRestUnderOneTickIsRefused() {
        assertThrows(IllegalArgumentException.class, () -> new MealTrouble(TRIES, 0));
    }
}
