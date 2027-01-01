package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

/** The order of a job's blocks and the clock test, with expected values from the design (section 5 of step 1). */
class ServerTimeRulesTest {
    @Test
    void oddJobsStartWithTheRuleAndEvenJobsWithout() {
        assertTrue(ServerTimeRules.withFirst(1));
        assertFalse(ServerTimeRules.withFirst(2));
        assertTrue(ServerTimeRules.withFirst(3));
        assertFalse(ServerTimeRules.withFirst(4));
    }

    @Test
    void jobsFiveToEightAreTheOtherWayRound() {
        assertFalse(ServerTimeRules.withFirst(5));
        assertTrue(ServerTimeRules.withFirst(6));
        assertFalse(ServerTimeRules.withFirst(7));
        assertTrue(ServerTimeRules.withFirst(8));
        assertTrue(ServerTimeRules.withFirst(9));
        assertFalse(ServerTimeRules.withFirst(10));
    }

    @Test
    void theFloorsCornersAreBeyondTheLeashAndItsMiddleIsNot() {
        assertFalse(ServerTimeRules.beyondTheLeash(0, 0));
        assertFalse(ServerTimeRules.beyondTheLeash(15, 0));
        assertFalse(ServerTimeRules.beyondTheLeash(14, 6));
        assertTrue(ServerTimeRules.beyondTheLeash(15, 4));
        assertTrue(ServerTimeRules.beyondTheLeash(-15, -6));
    }

    @Test
    void theMedianOfAnOddCountIsTheMiddleValue() {
        assertEquals(2.0, ServerTimeRules.median(List.of(3.0, 1.0, 2.0)));
    }

    @Test
    void theMedianOfAnEvenCountIsTheMeanOfTheMiddleTwo() {
        assertEquals(2.5, ServerTimeRules.median(List.of(4.0, 1.0, 3.0, 2.0)));
    }

    @Test
    void theMedianOfNothingIsNotANumber() {
        assertTrue(Double.isNaN(ServerTimeRules.median(List.of())));
    }

    @Test
    void aTickThatGrewByTheWaitPasses() {
        assertTrue(ServerTimeRules.clockTestPasses(5.02, 5.0));
    }

    @Test
    void aTickThatGrewHalfAMillisecondTooLittleOrMoreFails() {
        assertFalse(ServerTimeRules.clockTestPasses(4.3, 5.0));
        assertFalse(ServerTimeRules.clockTestPasses(5.6, 5.0));
    }

    @Test
    void aWaitOutsideFourPointNineToFivePointFiveFails() {
        assertFalse(ServerTimeRules.clockTestPasses(4.7, 4.8));
        assertFalse(ServerTimeRules.clockTestPasses(5.7, 5.6));
    }

    @Test
    void aMissingFigureFails() {
        assertFalse(ServerTimeRules.clockTestPasses(Double.NaN, 5.0));
        assertFalse(ServerTimeRules.clockTestPasses(5.0, Double.NaN));
    }
}
