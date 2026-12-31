package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.function.BooleanSupplier;
import org.junit.jupiter.api.Test;

/**
 * Expected values: the owner's answer of 2026-12-31, "companions follow the same limits as players [...] in adventure
 * mode", and the game's own modes.
 */
class BuildModeTest {
    private static final BooleanSupplier NOT_TO_BE_ASKED = () -> {
        throw new AssertionError("the item was asked");
    };

    @Test
    void survivalAndCreativeMayDoAllAndNoItemIsAsked() {
        assertTrue(BuildMode.BUILDS.mayUse());
        assertTrue(BuildMode.BUILDS.mayChange(NOT_TO_BE_ASKED));
    }

    @Test
    void adventureUsesAndChangesOnlyWhatTheItemAllows() {
        assertTrue(BuildMode.ONLY_WITH_ITS_ITEM.mayUse());
        for (boolean allowed : new boolean[] {true, false}) {
            assertEquals(allowed, BuildMode.ONLY_WITH_ITS_ITEM.mayChange(() -> allowed));
        }
    }

    @Test
    void aSpectatorMayDoNothingWhateverTheItem() {
        assertFalse(BuildMode.LOOKS_ON.mayUse());
        assertFalse(BuildMode.LOOKS_ON.mayChange(() -> true));
    }
}
