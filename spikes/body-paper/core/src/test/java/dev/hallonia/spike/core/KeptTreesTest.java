package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** Expectations: the owner's rule of 2026-12-05, "Wood logs for trunk height 6 ok to take 7 you leave." */
class KeptTreesTest {
    @Test
    void aTrunkOfSixIsTaken() {
        assertFalse(KeptTrees.isKept(6));
    }

    @Test
    void aTrunkOfSevenIsKept() {
        assertTrue(KeptTrees.isKept(7));
    }

    @Test
    void aTrunkOfOneIsTaken() {
        assertFalse(KeptTrees.isKept(1));
    }

    @Test
    void aGiantIsKept() {
        assertTrue(KeptTrees.isKept(30));
    }
}
