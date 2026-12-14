package dev.hallonia.spike.paper;

import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * The walk round to a drop leaves no distance at which a standing body neither walks nor has the drop in its pickup's
 * reach (known issue HAL-DEF-10): it starts a walk while the drop is still within the reach less a margin, and stops
 * nearer than it starts, so it does not start and stop on the same distance.
 */
class TreeDropsTest {
    @Test
    void aStandingBodyStartsAWalkRoundBeforeTheDropIsOutOfReach() {
        assertTrue(TreeDrops.ROUND_START_DISTANCE <= TreeDrops.PICKUP_CERTAIN_REACH - TreeDrops.ROUND_START_MARGIN,
                "starts at " + TreeDrops.ROUND_START_DISTANCE + ", reach " + TreeDrops.PICKUP_CERTAIN_REACH + " less "
                        + TreeDrops.ROUND_START_MARGIN);
    }

    @Test
    void theStartsMarginIsMoreThanNothing() {
        assertTrue(TreeDrops.ROUND_START_MARGIN > 0.0, "the start's margin is " + TreeDrops.ROUND_START_MARGIN);
    }

    @Test
    void aWalkRoundStartsFurtherOffThanItStops() {
        assertTrue(TreeDrops.ROUND_START_DISTANCE > TreeDrops.ROUND_STOP_DISTANCE,
                "starts at " + TreeDrops.ROUND_START_DISTANCE + ", stops at " + TreeDrops.ROUND_STOP_DISTANCE);
    }
}
