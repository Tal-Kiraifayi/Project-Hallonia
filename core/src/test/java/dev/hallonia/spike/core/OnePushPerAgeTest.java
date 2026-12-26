package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class OnePushPerAgeTest {
    @Test
    void theFirstPushIsDueEvenAtAgeZero() {
        assertTrue(new OnePushPerAge().due(0));
    }

    @Test
    void aBodyThatIsNotTickedIsPushedOnceHoweverOftenAsked() {
        OnePushPerAge rule = new OnePushPerAge();
        assertTrue(rule.due(0));
        for (int call = 0; call < 23; call++) {
            assertFalse(rule.due(0), "age 0 again, call " + call);
        }
    }

    @Test
    void aBodyTickedAgainIsPushedAgain() {
        OnePushPerAge rule = new OnePushPerAge();
        assertTrue(rule.due(0));
        assertFalse(rule.due(0));
        assertTrue(rule.due(1));
        assertFalse(rule.due(1), "two steering calls in one tick");
        assertTrue(rule.due(2));
    }

    @Test
    void aReplacedBodyStartingAtAgeZeroIsPushedAtOnce() {
        OnePushPerAge rule = new OnePushPerAge();
        assertTrue(rule.due(57));
        assertTrue(rule.due(0), "the new body's age is not the old one's");
        assertFalse(rule.due(0));
    }
}
