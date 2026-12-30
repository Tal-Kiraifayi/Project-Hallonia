package dev.hallonia.spike.paper;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** Issue 511: "a refused leaf after a felled tree is not a refused tree". */
class TreeRefusalTest {
    @Test
    void aRefusedLogLeavesTheTreeStanding() {
        assertTrue(refused(true, 0).leavesTheTree());
        assertTrue(refused(true, 3).leavesTheTree());
    }

    /** The leaf hangs in its way to a trunk it has not touched, so the tree stays because of it. */
    @Test
    void aRefusedLeafBeforeTheFirstLogLeavesTheTreeStanding() {
        assertTrue(refused(false, 0).leavesTheTree());
    }

    @Test
    void aRefusedLeafAtATreeItHasCutIsNoRefusedTree() {
        assertFalse(refused(false, 1).leavesTheTree());
    }

    private static TreeHands.Refusal refused(boolean aLog, int cutBefore) {
        return new TreeHands.Refusal(BlockBreaker.Result.PROTECTED, aLog, cutBefore);
    }
}
