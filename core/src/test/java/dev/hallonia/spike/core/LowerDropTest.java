package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class LowerDropTest {
    @Test
    void aDropOneBlockBelowTheFeetIsLower() {
        assertTrue(LowerDrop.isLowerThan(100.0, 101.0, 0.5));
    }

    @Test
    void aDropLevelOrHalfABlockBelowIsNot() {
        assertFalse(LowerDrop.isLowerThan(101.0, 101.0, 0.5));
        assertFalse(LowerDrop.isLowerThan(100.5, 101.0, 0.5));
    }

    @Test
    void aDropNearACornerOfItsColumnIsWalkedToTheColumnsMiddle() {
        assertEquals(2.5, LowerDrop.middleOfColumn(2.97), 1e-9);
        assertEquals(2.5, LowerDrop.middleOfColumn(2.03), 1e-9);
        assertEquals(-0.5, LowerDrop.middleOfColumn(-0.05), 1e-9);
    }

    @Test
    void theStopIsUnderTheWayRoundsSearchRadiusAndTheStartOverTheStop() {
        assertTrue(LowerDrop.STOP_DISTANCE < 0.5 && LowerDrop.START_DISTANCE > LowerDrop.STOP_DISTANCE);
    }
}
