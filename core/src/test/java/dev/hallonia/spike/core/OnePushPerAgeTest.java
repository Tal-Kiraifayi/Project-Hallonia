package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class OnePushPerAgeTest {
    @Test
    void noPushIsMadeBeforeTheFirstOneIsRecordedEvenAtAgeZero() {
        assertFalse(new OnePushPerAge().pushedAt(0));
    }

    @Test
    void aBodyNotTickedIsPushedOnceHoweverOftenAsked() {
        OnePushPerAge rule = new OnePushPerAge();
        rule.record(0);
        for (int call = 0; call < 23; call++) {
            assertTrue(rule.pushedAt(0), "age 0 again, call " + call);
        }
    }

    @Test
    void aBodyTickedAgainMayBePushedAgain() {
        OnePushPerAge rule = new OnePushPerAge();
        rule.record(0);
        assertFalse(rule.pushedAt(1));
        rule.record(1);
        assertTrue(rule.pushedAt(1), "two steering calls in one tick");
        assertFalse(rule.pushedAt(2));
    }

    @Test
    void anUnreachableFirstGoalUsesUpNoAgeSoAReachableSecondOneInTheSameTickIsPushed() {
        OnePushPerAge rule = new OnePushPerAge();
        assertFalse(rule.pushedAt(5), "first goal: asked, stride stands, nothing recorded");
        assertFalse(rule.pushedAt(5), "second goal in the same tick: still allowed to push");
        rule.record(5);
        assertTrue(rule.pushedAt(5));
    }
}
