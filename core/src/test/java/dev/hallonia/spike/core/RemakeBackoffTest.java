package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Expectations from decision 10's numbers: 16 suspect losses in a row remade at once, then waits of 20 ticks doubling
 * to at most 400, and a run that ends when a body stays 100 ticks.
 */
class RemakeBackoffTest {
    @Test
    void theNumbers() {
        assertEquals(16, RemakeBackoff.REMADE_AT_ONCE);
        assertEquals(20, RemakeBackoff.FIRST_WAIT_TICKS);
        assertEquals(400, RemakeBackoff.LONGEST_WAIT_TICKS);
        assertEquals(100, RemakeBackoff.STAYED_TICKS);
        assertEquals(Arrival.RETRY_TICKS, RemakeBackoff.FIRST_WAIT_TICKS, "the arrival's own retry");
        assertEquals(SearchBackoff.LONGEST_WAIT_TICKS, RemakeBackoff.LONGEST_WAIT_TICKS, "the way search's longest");
    }

    @Test
    void beforeAnyLossNothingWaitsAndNoRunIsOn() {
        RemakeBackoff backoff = new RemakeBackoff();
        assertFalse(backoff.inARun());
        assertEquals(0, backoff.waitTicks());
        assertTrue(backoff.mayTry());
    }

    @Test
    void theFirst16SuspectLossesWaitForNothing() {
        RemakeBackoff backoff = new RemakeBackoff();
        for (int i = 0; i < 16; i++) {
            assertFalse(backoff.suspectLoss(), "nothing to say at loss " + (i + 1));
            assertEquals(0, backoff.waitTicks());
            assertTrue(backoff.mayTry());
        }
        assertTrue(backoff.inARun());
    }

    @Test
    void fromThe17thEachSuspectLossDoublesTheWaitUpToTheLongest() {
        RemakeBackoff backoff = new RemakeBackoff();
        List<Integer> waits = new ArrayList<>();
        for (int i = 0; i < 23; i++) {
            backoff.suspectLoss();
            waits.add(backoff.waitTicks());
        }
        assertEquals(List.of(0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 20, 40, 80, 160, 320, 400, 400), waits);
    }

    @Test
    void theSlowingIsSaidOnTheOneLossThatFirstSlowsTheRun() {
        RemakeBackoff backoff = new RemakeBackoff();
        List<Integer> said = new ArrayList<>();
        for (int loss = 1; loss <= 23; loss++) {
            if (backoff.suspectLoss()) {
                said.add(loss);
            }
        }
        assertEquals(List.of(17), said);
    }

    /** A loss found on tick T with a wait of 20 lets the next body be tried on tick T + 20. */
    @Test
    void aWaitOf20TicksLetsTheNextBodyBeTriedOnThe20thTickAfter() {
        RemakeBackoff backoff = new RemakeBackoff();
        for (int i = 0; i < 17; i++) {
            backoff.suspectLoss();
        }
        for (int tick = 0; tick < 20; tick++) {
            assertFalse(backoff.mayTry(), "tick T + " + tick);
        }
        assertTrue(backoff.mayTry(), "tick T + 20");
        assertTrue(backoff.mayTry(), "and on, until the next loss");
    }

    @Test
    void aBodyThatStays100TicksEndsASlowedRunAndThatIsSaid() {
        RemakeBackoff backoff = new RemakeBackoff();
        for (int i = 0; i < 17; i++) {
            backoff.suspectLoss();
        }
        for (int tick = 1; tick < 100; tick++) {
            assertFalse(backoff.stayedATick(), "stayed " + tick + " ticks");
        }
        assertTrue(backoff.stayedATick(), "stayed 100 ticks");
        assertFalse(backoff.inARun());
        assertEquals(0, backoff.waitTicks());
        assertTrue(backoff.mayTry());
        assertFalse(backoff.stayedATick(), "said once");
    }

    @Test
    void aRunThatWasNotSlowedEndsWithNothingSaid() {
        RemakeBackoff backoff = new RemakeBackoff();
        for (int i = 0; i < 15; i++) {
            backoff.suspectLoss();
        }
        for (int tick = 0; tick < 200; tick++) {
            assertFalse(backoff.stayedATick());
        }
        assertFalse(backoff.inARun());
    }

    @Test
    void aSuspectLossCountsTheStayOver() {
        RemakeBackoff backoff = new RemakeBackoff();
        for (int i = 0; i < 17; i++) {
            backoff.suspectLoss();
        }
        for (int tick = 0; tick < 99; tick++) {
            backoff.stayedATick();
        }
        backoff.suspectLoss();
        for (int tick = 0; tick < 99; tick++) {
            assertFalse(backoff.stayedATick());
        }
        assertTrue(backoff.inARun());
        assertEquals(40, backoff.waitTicks());
    }

    @Test
    void outsideARunAStayCountsNothing() {
        RemakeBackoff backoff = new RemakeBackoff();
        for (int tick = 0; tick < 150; tick++) {
            assertFalse(backoff.stayedATick());
        }
        for (int i = 0; i < 17; i++) {
            backoff.suspectLoss();
        }
        for (int tick = 1; tick < 100; tick++) {
            assertFalse(backoff.stayedATick(), "the ticks before the run do not count");
        }
        assertTrue(backoff.stayedATick());
    }

    /** After a run ends, by a stay or by starting over, the next 16 are at once again and the slowing is said again. */
    @Test
    void anEndedRunStartsOverWithTheNext16AtOnce() {
        RemakeBackoff byStaying = new RemakeBackoff();
        RemakeBackoff byStartingOver = new RemakeBackoff();
        for (int i = 0; i < 20; i++) {
            byStaying.suspectLoss();
            byStartingOver.suspectLoss();
        }
        for (int tick = 0; tick < 100; tick++) {
            byStaying.stayedATick();
        }
        byStartingOver.startOver();
        for (RemakeBackoff backoff : List.of(byStaying, byStartingOver)) {
            assertFalse(backoff.inARun());
            assertEquals(0, backoff.waitTicks());
            assertTrue(backoff.mayTry());
            for (int i = 0; i < 16; i++) {
                assertFalse(backoff.suspectLoss());
                assertTrue(backoff.mayTry());
            }
            assertTrue(backoff.suspectLoss(), "said again");
            assertEquals(20, backoff.waitTicks());
        }
    }

    @Test
    void startingOverDuringAWaitEndsTheWait() {
        RemakeBackoff backoff = new RemakeBackoff();
        for (int i = 0; i < 18; i++) {
            backoff.suspectLoss();
        }
        assertFalse(backoff.mayTry());
        backoff.startOver();
        assertTrue(backoff.mayTry());
    }

    /** Refused on tick T with a wait of W: asked on T + 1 to T + W - 1 in vain, and tried on T + W (HAL-DEF-34). */
    @Test
    void aRefusedBodyWaitsFromTheFirstOnDoublingUpToTheLongest() {
        RemakeBackoff backoff = new RemakeBackoff();
        List<Integer> triedAfter = new ArrayList<>();
        for (int i = 0; i < 7; i++) {
            backoff.refused();
            int ticks = 1;
            while (!backoff.mayTry()) {
                ticks++;
            }
            triedAfter.add(ticks);
        }
        assertEquals(List.of(20, 40, 80, 160, 320, 400, 400), triedAfter);
    }

    @Test
    void aRunOfRefusalsEndsWithNothingToSayWhenABodyHasStayed100Ticks() {
        RemakeBackoff backoff = new RemakeBackoff();
        backoff.refused();
        backoff.refused();
        for (int stayed = 1; stayed <= 100; stayed++) {
            assertTrue(backoff.inARun(), "before tick " + stayed);
            assertFalse(backoff.stayedATick(), "nothing was logged as slowed, so nothing as back");
        }
        assertFalse(backoff.inARun());
        assertEquals(0, backoff.waitTicks());
    }

    @Test
    void aRefusalIsNoSuspectLoss() {
        RemakeBackoff backoff = new RemakeBackoff();
        backoff.refused();
        for (int loss = 1; loss <= 16; loss++) {
            assertFalse(backoff.suspectLoss(), "loss " + loss);
        }
        assertTrue(backoff.suspectLoss(), "the 17th loss is the one that slows, as with no refusal before it");
    }

    @Test
    void tooFarAwayIsToldOnceInARunAndAlwaysOutsideOne() {
        RemakeBackoff backoff = new RemakeBackoff();
        assertTrue(backoff.mayTellTooFarAway());
        assertTrue(backoff.mayTellTooFarAway(), "outside a run it is the time away's to count");
        backoff.suspectLoss();
        assertTrue(backoff.mayTellTooFarAway());
        for (int i = 0; i < 30; i++) {
            backoff.suspectLoss();
            assertFalse(backoff.mayTellTooFarAway());
        }
        backoff.startOver();
        assertTrue(backoff.mayTellTooFarAway());
    }
}
