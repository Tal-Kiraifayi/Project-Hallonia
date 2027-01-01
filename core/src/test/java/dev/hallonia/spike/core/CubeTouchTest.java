package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** Which cubes hurt by touch, as in the game: "the smallest slime is harmless, and a magma cube of any size burns". */
class CubeTouchTest {
    @Test
    void everySlimeButTheSmallestHurts() {
        assertFalse(CubeTouch.hurts(false, 1));
        assertTrue(CubeTouch.hurts(false, 2));
        assertTrue(CubeTouch.hurts(false, 4));
    }

    @Test
    void aMagmaCubeOfAnySizeHurts() {
        assertTrue(CubeTouch.hurts(true, 1));
        assertTrue(CubeTouch.hurts(true, 4));
    }
}
