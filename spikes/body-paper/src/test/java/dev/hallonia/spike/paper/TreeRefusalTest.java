package dev.hallonia.spike.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.hallonia.spike.paper.errand.BlockBreaker;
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

    /** "They left the oak standing" is untrue of one it has cut a log of. */
    @Test
    void onlyATreeWithNothingCutIsLeftWhole() {
        assertTrue(refused(true, 0).leavesTheTreeWhole());
        assertFalse(refused(true, 1).leavesTheTreeWhole());
    }

    /** Only a block that stands there changed can be told as left standing; one that went is left alone as well. */
    @Test
    void aBlockChangedAtItsSecondAskIsLeftAndOneThatWentIsNotSaidToStand() {
        assertEquals(BlockBreaker.Result.GONE, BlockBreaker.changedDuringTheAsk(true, false));
        assertEquals(BlockBreaker.Result.GONE, BlockBreaker.changedDuringTheAsk(false, false));
        assertEquals(BlockBreaker.Result.GONE_AGAIN, BlockBreaker.changedDuringTheAsk(false, true));
        assertEquals(BlockBreaker.Result.KEEPS_CHANGING, BlockBreaker.changedDuringTheAsk(true, true));
    }

    private static TreeHands.Refusal refused(boolean aLog, int cutBefore) {
        return new TreeHands.Refusal(BlockBreaker.Result.PROTECTED, aLog, cutBefore);
    }
}
