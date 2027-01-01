package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

/** Expectations: BodyTrouble Javadoc. */
class BodyTroubleTest {
    private static final int TRIES = 4;
    private static final int CLEAN = 6;
    private final BodyTrouble trouble = new BodyTrouble(TRIES, CLEAN);

    private void throwTimes(int times, BodyTrouble.Answer expected) {
        for (int i = 0; i < times; i++) {
            assertEquals(expected, trouble.threw(), "throw " + (i + 1));
        }
    }

    private void cleanTimes(int times) {
        for (int i = 0; i < times; i++) {
            trouble.ranClean();
        }
    }

    /** The throw that reaches the limit, in a trouble that has not been reset yet. */
    private void reachReset() {
        throwTimes(TRIES - 1, BodyTrouble.Answer.NOTHING);
        assertEquals(BodyTrouble.Answer.RESET, trouble.threw());
    }

    @Test
    void throwsUnderTheLimitAnswerNothing() {
        throwTimes(TRIES - 1, BodyTrouble.Answer.NOTHING);
    }

    /** The throw that reaches the limit for the second time in a trouble. */
    private void reachReplace() {
        reachReset();
        throwTimes(TRIES - 1, BodyTrouble.Answer.NOTHING);
        assertEquals(BodyTrouble.Answer.REPLACE, trouble.threw());
    }

    /** The throw that reaches the limit for the third time in a trouble. */
    private void reachStillThrowing() {
        reachReplace();
        throwTimes(TRIES - 1, BodyTrouble.Answer.NOTHING);
        assertEquals(BodyTrouble.Answer.STILL_THROWING, trouble.threw());
    }

    @Test
    void theThrowThatReachesTheLimitFirstAnswersReset() {
        reachReset();
    }

    @Test
    void aCleanTickStartsTheCountAgain() {
        throwTimes(TRIES - 1, BodyTrouble.Answer.NOTHING);
        trouble.ranClean();
        reachReset();
    }

    @Test
    void afterAResetTheCountStartsFromZeroAndTheNextLimitAnswersReplace() {
        reachReplace();
    }

    @Test
    void afterAReplaceTheCountStartsFromZeroAndTheNextLimitAnswersStillThrowing() {
        reachStillThrowing();
    }

    private void reachStillThrowingAfterReplace() {
        throwTimes(TRIES - 1, BodyTrouble.Answer.NOTHING);
        assertEquals(BodyTrouble.Answer.STILL_THROWING, trouble.threw());
    }

    @Test
    void stillThrowingIsAnsweredOnceInATroubleAndThenNothingMore() {
        reachStillThrowing();
        throwTimes(5 * TRIES, BodyTrouble.Answer.NOTHING);
    }

    @Test
    void aCleanTickAfterAResetStartsTheCountAgainAndDoesNotEndTheTrouble() {
        reachReset();
        throwTimes(TRIES - 1, BodyTrouble.Answer.NOTHING);
        trouble.ranClean();
        throwTimes(TRIES - 1, BodyTrouble.Answer.NOTHING);
        assertEquals(BodyTrouble.Answer.REPLACE, trouble.threw(), "the same trouble, not a new one");
    }

    @Test
    void cleanTicksInARowToTheLimitEndTheTroubleSoTheNextOneResetsAgain() {
        reachReset();
        cleanTimes(CLEAN);
        reachReset();
    }

    @Test
    void cleanTicksInARowToTheLimitEndTheTroubleAtEachStageOfTheLadder() {
        reachReplace();
        cleanTimes(CLEAN);
        reachReplace();
        cleanTimes(CLEAN);
        reachStillThrowing();
        cleanTimes(CLEAN);
        reachReset();
    }

    @Test
    void oneCleanTickFewerEndsNothingAtTheLaterStages() {
        reachReplace();
        cleanTimes(CLEAN - 1);
        throwTimes(TRIES - 1, BodyTrouble.Answer.NOTHING);
        assertEquals(BodyTrouble.Answer.STILL_THROWING, trouble.threw());
        cleanTimes(CLEAN - 1);
        throwTimes(TRIES - 1, BodyTrouble.Answer.NOTHING);
        assertEquals(BodyTrouble.Answer.NOTHING, trouble.threw(), "the ladder is done");
    }

    @Test
    void startOverAtEachStageStartsTheLadderAgain() {
        reachReset();
        trouble.startOver();
        reachReset();
        reachReplaceAfterReset();
        trouble.startOver();
        reachReset();
        reachReplaceAfterReset();
        reachStillThrowingAfterReplace();
        trouble.startOver();
        reachReset();
    }

    private void reachReplaceAfterReset() {
        throwTimes(TRIES - 1, BodyTrouble.Answer.NOTHING);
        assertEquals(BodyTrouble.Answer.REPLACE, trouble.threw());
    }

    @Test
    void oneCleanTickFewerDoesNotEndTheTrouble() {
        reachReset();
        cleanTimes(CLEAN - 1);
        throwTimes(TRIES - 1, BodyTrouble.Answer.NOTHING);
        assertEquals(BodyTrouble.Answer.REPLACE, trouble.threw());
    }

    @Test
    void aThrowBreaksTheRunOfCleanTicks() {
        reachReset();
        cleanTimes(CLEAN - 1);
        assertEquals(BodyTrouble.Answer.NOTHING, trouble.threw());
        cleanTimes(CLEAN - 1);
        throwTimes(TRIES - 1, BodyTrouble.Answer.NOTHING);
        assertEquals(BodyTrouble.Answer.REPLACE, trouble.threw(), "two short runs of clean ticks end nothing");
    }

    @Test
    void startOverForgetsTheCountAndTheTrouble() {
        throwTimes(TRIES - 1, BodyTrouble.Answer.NOTHING);
        trouble.startOver();
        reachReset();
        trouble.startOver();
        reachReset();
    }

    @Test
    void theDefaultsAreAHundredThrowsAndTwelveHundredCleanTicks() {
        BodyTrouble standard = new BodyTrouble();
        for (int i = 1; i < BodyTrouble.BODY_TRIES; i++) {
            assertEquals(BodyTrouble.Answer.NOTHING, standard.threw());
        }
        assertEquals(BodyTrouble.Answer.RESET, standard.threw());
        for (int i = 0; i < BodyTrouble.CLEAN_TICKS - 1; i++) {
            standard.ranClean();
        }
        for (int i = 1; i < BodyTrouble.BODY_TRIES; i++) {
            assertEquals(BodyTrouble.Answer.NOTHING, standard.threw());
        }
        assertEquals(BodyTrouble.Answer.REPLACE, standard.threw(), "1199 clean ticks end nothing");
        for (int i = 1; i < BodyTrouble.BODY_TRIES; i++) {
            assertEquals(BodyTrouble.Answer.NOTHING, standard.threw());
        }
        assertEquals(BodyTrouble.Answer.STILL_THROWING, standard.threw());
        for (int i = 0; i < 3 * BodyTrouble.BODY_TRIES; i++) {
            assertEquals(BodyTrouble.Answer.NOTHING, standard.threw());
        }
        assertEquals(100, BodyTrouble.BODY_TRIES);
        assertEquals(1200, BodyTrouble.CLEAN_TICKS);
    }

    @Test
    void aLimitUnderOneIsRefused() {
        assertThrows(IllegalArgumentException.class, () -> new BodyTrouble(0, CLEAN));
        assertThrows(IllegalArgumentException.class, () -> new BodyTrouble(TRIES, 0));
    }
}
